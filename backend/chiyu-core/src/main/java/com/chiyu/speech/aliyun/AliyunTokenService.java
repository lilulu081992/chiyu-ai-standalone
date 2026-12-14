package com.chiyu.speech.aliyun;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * 阿里云 NLS token 换取与缓存。
 * <p>
 * NLS 的实时识别与合成都要带 token，token 有效期约 24 小时。这里用 AccessKey 调
 * CreateToken 获取，并在到期前 5 分钟自动刷新；也支持直接配置静态 token。
 * <p>
 * 签名是 POP RPC 风格（HMAC-SHA1），与 {@code com.chiyu.callcontrol.HttpCallControlProvider}
 * 里网关的签名是两套东西，不要混用。
 */
@Service
public class AliyunTokenService {

    private static final Logger log = LoggerFactory.getLogger(AliyunTokenService.class);
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);
    private static final String CREATE_TOKEN_VERSION = "2019-02-28";

    private final AliyunSpeechProperties props;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    private volatile String cachedToken;
    private volatile long expireAtEpochSecond;

    public AliyunTokenService(AliyunSpeechProperties props) {
        this.props = props;
    }

    /**
     * 取可用 token。静态 token 优先；否则取缓存或重新换取。
     */
    public synchronized String token() {
        if (props.hasStaticToken()) {
            return props.getToken();
        }
        if (!props.hasAccessKey()) {
            throw new IllegalStateException(
                    "阿里云语音未配置凭证：请设置 chiyu.speech.aliyun.access-key-id/access-key-secret，或直接配置 token");
        }
        long now = Instant.now().getEpochSecond();
        if (cachedToken != null && expireAtEpochSecond - now > 300) {
            return cachedToken;
        }
        refresh();
        return cachedToken;
    }

    /** 主动失效缓存，供测试或凭证轮换时调用 */
    public synchronized void invalidate() {
        cachedToken = null;
        expireAtEpochSecond = 0;
    }

    private void refresh() {
        String region = props.getRegionId();
        Map<String, String> params = new TreeMap<>();
        params.put("AccessKeyId", props.getAccessKeyId());
        params.put("Action", "CreateToken");
        params.put("Format", "JSON");
        params.put("RegionId", region);
        params.put("SignatureMethod", "HMAC-SHA1");
        params.put("SignatureNonce", UUID.randomUUID().toString());
        params.put("SignatureVersion", "1.0");
        params.put("Timestamp", TIMESTAMP.format(Instant.now()));
        params.put("Version", CREATE_TOKEN_VERSION);

        String signature = sign("POST", params, props.getAccessKeySecret());
        StringBuilder url = new StringBuilder("https://nls-meta.")
                .append(region).append(".aliyuncs.com/?");
        boolean first = true;
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (!first) {
                url.append('&');
            }
            first = false;
            url.append(percentEncode(e.getKey())).append('=').append(percentEncode(e.getValue()));
        }
        url.append("&Signature=").append(percentEncode(signature));

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url.toString()))
                    .timeout(Duration.ofSeconds(5))
                    .POST(HttpRequest.BodyPublishers.noBody())
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new IllegalStateException("换取阿里云 token 失败，HTTP " + response.statusCode());
            }
            JsonNode root = mapper.readTree(response.body());
            JsonNode tokenNode = root.path("Token");
            String id = tokenNode.path("Id").asText("");
            long expire = tokenNode.path("ExpireTime").asLong(0);
            if (id.isBlank() || expire <= 0) {
                throw new IllegalStateException("换取阿里云 token 返回内容异常："
                        + root.path("Message").asText(""));
            }
            cachedToken = id;
            expireAtEpochSecond = expire;
            log.info("阿里云语音 token 已刷新，有效期至 {}", Instant.ofEpochSecond(expire));
        } catch (Exception e) {
            throw new IllegalStateException("换取阿里云 token 失败：" + e.getMessage(), e);
        }
    }

    /**
     * POP RPC 签名。参数按字典序拼接后两次编码，再以 AccessKeySecret 做 HMAC-SHA1。
     */
    static String sign(String httpMethod, Map<String, String> params, String accessKeySecret) {
        return com.chiyu.aliyun.AliyunRpcSignature.sign(httpMethod, params, accessKeySecret);
    }

    /** 参数按 key 字典序拼接，key 与 value 都要做 RFC3986 编码 */
    static String canonicalQuery(Map<String, String> params) {
        return com.chiyu.aliyun.AliyunRpcSignature.canonicalQuery(params);
    }

    /** 阿里云要求的 RFC3986 编码：空格 %20、星号 %2A、波浪线保留 */
    static String percentEncode(String value) {
        return com.chiyu.aliyun.AliyunRpcSignature.percentEncode(value);
    }

    /** 便于日志与调试：返回当前 token 的剩余有效期（秒），未缓存时返回 -1 */
    public long remainingSeconds() {
        if (cachedToken == null) {
            return -1;
        }
        return expireAtEpochSecond - Instant.now().getEpochSecond();
    }
}
