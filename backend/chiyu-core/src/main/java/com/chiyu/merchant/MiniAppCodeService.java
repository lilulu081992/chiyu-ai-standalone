package com.chiyu.merchant;

import com.chiyu.common.BizException;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.StoreMiniAppCodeView;
import com.chiyu.repository.TenantMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 通过微信 getwxacodeunlimit 生成门店小程序码。
 * scene 只携带门店 ID，用户扫码后由首页解析并加载该门店资料。
 */
@Service
public class MiniAppCodeService {

    private static final Logger log = LoggerFactory.getLogger(MiniAppCodeService.class);
    private static final String TOKEN_URL = "https://api.weixin.qq.com/cgi-bin/token";
    private static final String CODE_URL = "https://api.weixin.qq.com/wxa/getwxacodeunlimit";
    private static final String HOME_PAGE = "pages/home/index";

    private final TenantMapper tenantMapper;
    private final ObjectMapper mapper;
    private final String appId;
    private final String appSecret;
    /** release / trial / develop：只有已在微信后台发布的版本才能用 release 生成码 */
    private final String qrEnvVersion;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final AtomicReference<CachedToken> tokenCache = new AtomicReference<>();

    public MiniAppCodeService(TenantMapper tenantMapper,
                              ObjectMapper mapper,
                              @Value("${chiyu.miniapp.app-id:}") String appId,
                              @Value("${chiyu.miniapp.app-secret:}") String appSecret,
                              @Value("${chiyu.miniapp.qr-env-version:release}") String qrEnvVersion) {
        this.tenantMapper = tenantMapper;
        this.mapper = mapper;
        this.appId = appId;
        this.appSecret = appSecret;
        this.qrEnvVersion = normalizeEnv(qrEnvVersion);
    }

    public StoreMiniAppCodeView generate(Long storeId) {
        return generate(storeId, null);
    }

    /**
     * 生成门店码。带 refCode（分享短码）时 scene 只放 {@code r=短码}：
     * 微信 scene 上限 32 字符，雪花门店 ID 本身就有 19 位，再拼推荐人必然超限；
     * 短码由服务端反查门店与推荐人，既省长度又便于后续调整归属。
     * 不带 ref 时保持 {@code storeId=xxx}，兼容后台已发出的旧码。
     */
    public StoreMiniAppCodeView generate(Long storeId, String refCode) {
        Tenant store = tenantMapper.selectById(storeId);
        if (store == null) {
            throw new BizException(40441, "门店不存在");
        }
        requireConfigured();
        String ref = refCode == null ? "" : refCode.trim();
        if (!ref.isEmpty() && !ref.matches("[A-Za-z0-9]{4,16}")) {
            throw new BizException(400, "分享参数不合法");
        }
        String scene = ref.isEmpty() ? "storeId=" + store.getId() : "r=" + ref;
        String token = accessToken();
        Map<String, Object> payload = Map.of(
                "scene", scene,
                "page", HOME_PAGE,
                "check_path", false,
                "env_version", qrEnvVersion);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(CODE_URL + "?access_token=" + encode(token)))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(payload)))
                    .build();
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() / 100 != 2) {
                log.warn("生成门店小程序码失败，HTTP {}", response.statusCode());
                throw new BizException(50002, "微信生成小程序码失败，请稍后重试");
            }
            JsonNode error = jsonBody(response.body());
            if (error != null) {
                int errcode = error.path("errcode").asInt(0);
                if (errcode == 40001 || errcode == 42001) {
                    tokenCache.set(null);
                }
                log.warn("生成门店小程序码失败，errcode={} errmsg={}", errcode, error.path("errmsg").asText(""));
                throw new BizException(50002, "微信生成小程序码失败（错误码 " + errcode + "）");
            }
            byte[] image = response.body();
            if (image.length == 0) {
                throw new BizException(50002, "微信未返回小程序码图片");
            }
            // 微信实际返回 JPEG（FFD8），不能按文档写死 png，否则下载扩展名与真实格式不符
            return new StoreMiniAppCodeView(store.getId(), store.getName(), HOME_PAGE, scene,
                    sniffMime(image), Base64.getEncoder().encodeToString(image));
        } catch (BizException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(50002, "微信服务请求被中断");
        } catch (Exception e) {
            log.warn("生成门店小程序码异常：{}", e.getClass().getSimpleName());
            throw new BizException(50002, "微信生成小程序码失败，请稍后重试");
        }
    }

    private static String sniffMime(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8) {
            return "image/jpeg";
        }
        if (bytes.length >= 4 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N') {
            return "image/png";
        }
        return "image/png";
    }

    /** 微信只认这三个值，配错会直接报 40097，这里统一兜底成 release */
    private static String normalizeEnv(String raw) {
        String v = raw == null ? "" : raw.trim().toLowerCase();
        if ("trial".equals(v) || "develop".equals(v)) {
            return v;
        }
        return "release";
    }

    private String accessToken() {
        CachedToken cached = tokenCache.get();
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) {
            return cached.value();
        }
        String url = TOKEN_URL + "?grant_type=client_credential"
                + "&appid=" + encode(appId)
                + "&secret=" + encode(appSecret);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode body = mapper.readTree(response.body());
            String token = body.path("access_token").asText("");
            if (response.statusCode() / 100 != 2 || token.isBlank()) {
                log.warn("获取小程序 access_token 失败，HTTP {} errcode={}",
                        response.statusCode(), body.path("errcode").asInt(0));
                throw new BizException(50002, "微信服务暂不可用，请稍后重试");
            }
            long expiresIn = body.path("expires_in").asLong(7200);
            tokenCache.set(new CachedToken(token,
                    Instant.now().plusSeconds(Math.max(60, expiresIn - 60))));
            return token;
        } catch (BizException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(50002, "微信服务请求被中断");
        } catch (Exception e) {
            log.warn("获取小程序 access_token 异常：{}", e.getClass().getSimpleName());
            throw new BizException(50002, "微信服务暂不可用，请稍后重试");
        }
    }

    private JsonNode jsonBody(byte[] body) {
        try {
            int offset = 0;
            while (offset < body.length && Character.isWhitespace(body[offset])) {
                offset++;
            }
            if (offset >= body.length || body[offset] != '{') {
                return null;
            }
            return mapper.readTree(body);
        } catch (Exception e) {
            return null;
        }
    }

    private void requireConfigured() {
        if (appId == null || appId.isBlank() || appSecret == null || appSecret.isBlank()) {
            throw new BizException(50001,
                    "生成小程序码前请配置 CHIYU_MINIAPP_APP_ID / CHIYU_MINIAPP_APP_SECRET");
        }
    }

    private String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private record CachedToken(String value, Instant expiresAt) {
    }
}
