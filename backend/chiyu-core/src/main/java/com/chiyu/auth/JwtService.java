package com.chiyu.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

/**
 * HS256 JWT 签发与校验。
 * <p>
 * 为什么自己写而不是引 jjwt：本项目只需要"签发 + 校验过期 + 验签"三件事，
 * 代码不到 100 行且全部可审计；少一个第三方依赖，就少一处供应链与版本升级风险。
 * 算法只支持 HS256，header 里的 alg 会被强制校验，杜绝 alg=none 之类的降级攻击。
 * <p>
 * 密钥从 {@code chiyu.auth.jwt-secret} 读取，长度不足 32 字节直接启动失败——
 * 宁可起不来，也不要带着弱密钥上线。
 */
@Component
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final String HEADER_JSON = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    /**
     * 滑动续期时下发的响应头。前端（管理端 console.js、小程序 api.ts）读到它就替换本地令牌。
     * <p>
     * 用响应头而不是改响应体：不动任何既有返回结构，老客户端忽略该头也不会异常。
     */
    public static final String REFRESH_HEADER = "X-Refresh-Token";

    private final byte[] secret;
    private final long ttlSeconds;
    private final boolean slidingRefresh;
    private final long refreshThresholdSeconds;
    private final ObjectMapper mapper = new ObjectMapper();

    @Autowired
    public JwtService(@Value("${chiyu.auth.jwt-secret}") String secret,
                      @Value("${chiyu.auth.token-ttl-seconds:28800}") long ttlSeconds,
                      @Value("${chiyu.auth.sliding-refresh:true}") boolean slidingRefresh,
                      @Value("${chiyu.auth.refresh-threshold-seconds:0}") long refreshThresholdSeconds) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "chiyu.auth.jwt-secret 长度不足 32 字节，拒绝启动。请通过环境变量 CHIYU_JWT_SECRET 配置强随机密钥");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = ttlSeconds;
        this.slidingRefresh = slidingRefresh;
        this.refreshThresholdSeconds = refreshThresholdSeconds > 0
                ? refreshThresholdSeconds
                : ttlSeconds / 2;
    }

    /** 单元测试用简写：开启滑动续期，续期阈值取有效期的一半 */
    public JwtService(String secret, long ttlSeconds) {
        this(secret, ttlSeconds, true, 0);
    }

    public long ttlSeconds() {
        return ttlSeconds;
    }

    public boolean slidingRefreshEnabled() {
        return slidingRefresh;
    }

    /**
     * 滑动会话：剩余有效期不足阈值时，用同一会话号重新签发一张满期令牌。
     * <p>
     * 返回 null 表示无需续期（令牌还新，或关掉了滑动续期）。续期沿用原 sid，
     * 因此不会触发单点登录把用户自己踢下线；患者令牌本身没有 sid，续出来同样没有。
     */
    public String refreshIfNeeded(Claims claims) {
        if (!slidingRefresh || claims == null) {
            return null;
        }
        long remaining = claims.expiresAt() - Instant.now().getEpochSecond();
        if (remaining > refreshThresholdSeconds) {
            return null;
        }
        String sid = claims.sessionId() == null ? "" : claims.sessionId().trim();
        log.debug("会话续期：账号 {} 剩余 {} 秒，重新签发", claims.username(), remaining);
        return issue(claims.userId(), claims.username(), claims.userType(),
                sid.isEmpty() ? null : sid);
    }

    /** 签发令牌，载荷只放身份标识，不放权限——权限每次请求从库里取，改权限即时生效 */
    public String issue(Long userId, String username, String userType) {
        return issue(userId, username, userType, null);
    }

    /** 带会话号签发。sid 用于单点登录：账号当前会话号变化后，旧令牌立即失效 */
    public String issue(Long userId, String username, String userType, String sessionId) {
        long now = Instant.now().getEpochSecond();
        ObjectNode payload = mapper.createObjectNode();
        payload.put("sub", String.valueOf(userId));
        payload.put("uname", username);
        payload.put("utype", userType);
        if (sessionId != null && !sessionId.isBlank()) {
            payload.put("sid", sessionId);
        }
        payload.put("iat", now);
        payload.put("exp", now + ttlSeconds);

        String head = URL_ENCODER.encodeToString(HEADER_JSON.getBytes(StandardCharsets.UTF_8));
        String body;
        try {
            body = URL_ENCODER.encodeToString(mapper.writeValueAsBytes(payload));
        } catch (Exception e) {
            throw new IllegalStateException("令牌签发失败", e);
        }
        String signingInput = head + "." + body;
        return signingInput + "." + URL_ENCODER.encodeToString(hmac(signingInput));
    }

    /**
     * 校验令牌。任何异常都返回 null，由调用方统一按"未登录/登录过期"处理，
     * 不把内部错误细节暴露给客户端。
     */
    public Claims parse(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return null;
        }
        try {
            String head = parts[0];
            JsonNode header = mapper.readTree(URL_DECODER.decode(head));
            if (!"HS256".equals(header.path("alg").asText())) {
                log.warn("拒绝非 HS256 令牌，alg={}", header.path("alg").asText());
                return null;
            }
            String signingInput = parts[0] + "." + parts[1];
            byte[] expected = hmac(signingInput);
            byte[] actual = URL_DECODER.decode(parts[2]);
            if (!MessageDigest.isEqual(expected, actual)) {
                log.warn("令牌签名不匹配，可能被篡改");
                return null;
            }
            JsonNode payload = mapper.readTree(URL_DECODER.decode(parts[1]));
            long exp = payload.path("exp").asLong(0);
            if (exp <= Instant.now().getEpochSecond()) {
                return null;
            }
            return new Claims(Long.parseLong(payload.path("sub").asText()),
                    payload.path("uname").asText(""),
                    payload.path("utype").asText(""),
                    exp,
                    payload.path("sid").asText(""));
        } catch (Exception e) {
            return null;
        }
    }

    private byte[] hmac(String signingInput) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("令牌签名计算失败", e);
        }
    }

    /** 令牌载荷。不含任何业务权限，权限实时查库。 */
    public record Claims(long userId, String username, String userType, long expiresAt, String sessionId) {
    }
}
