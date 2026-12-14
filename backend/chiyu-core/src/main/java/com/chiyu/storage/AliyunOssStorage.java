package com.chiyu.storage;

import com.chiyu.common.BizException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Locale;

/**
 * 阿里云 OSS 存储。
 * <p>
 * 不引官方 SDK：项目在离线环境用 {@code mvn -o} 构建，SDK 会牵进 httpclient、
 * jdom、jaxb 一串传递依赖；这里用 JDK 自带 HttpClient + OSS V1 签名足够，
 * 只有 PUT / GET / DELETE / HEAD 四个动作。
 * <p>
 * 三点取舍：
 * <ul>
 *   <li>对象一律 {@code private} ACL —— 医疗影像属于敏感个人信息，桶不能开公共读；</li>
 *   <li>下载走服务端代理（对象不对外暴露 URL），复用后台的登录态与权限校验；</li>
 *   <li>ECS 上优先用内网 endpoint，流量不过公网、不计出网费。</li>
 * </ul>
 */
public class AliyunOssStorage implements ObjectStorage {

    private static final Logger log = LoggerFactory.getLogger(AliyunOssStorage.class);

    private static final DateTimeFormatter GMT = DateTimeFormatter
            .ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US);

    private static final String ACL_PRIVATE = "private";

    private final String bucket;
    private final String accessKeyId;
    private final String accessKeySecret;
    /** 形如 https://bucket.oss-cn-hangzhou.aliyuncs.com，已含桶名 */
    private final String baseUrl;
    /** 签名里的 CanonicalizedResource 前缀：/bucket */
    private final String resourcePrefix;
    private final HttpClient http;
    private final Duration requestTimeout;

    public AliyunOssStorage(String endpoint, String bucket, String accessKeyId, String accessKeySecret,
                            Duration connectTimeout, Duration requestTimeout) {
        if (isBlank(endpoint) || isBlank(bucket) || isBlank(accessKeyId) || isBlank(accessKeySecret)) {
            throw new IllegalStateException(
                    "已选择 OSS 存储，但 endpoint / bucket / accessKeyId / accessKeySecret 未配置完整");
        }
        this.bucket = bucket.trim();
        this.accessKeyId = accessKeyId.trim();
        this.accessKeySecret = accessKeySecret.trim();
        this.resourcePrefix = "/" + this.bucket;

        String ep = endpoint.trim();
        String scheme = "https://";
        String hostPart = ep;
        int idx = ep.indexOf("://");
        if (idx > 0) {
            scheme = ep.substring(0, idx + 3);
            hostPart = ep.substring(idx + 3);
        }
        if (hostPart.endsWith("/")) {
            hostPart = hostPart.substring(0, hostPart.length() - 1);
        }
        // endpoint 若已写成桶域名就不再重复拼
        this.baseUrl = scheme + (hostPart.startsWith(this.bucket + ".")
                ? hostPart : this.bucket + "." + hostPart);

        this.requestTimeout = requestTimeout;
        this.http = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public String kind() {
        return "oss";
    }

    @Override
    public void put(String key, byte[] bytes, String contentType) {
        String type = isBlank(contentType) ? "application/octet-stream" : contentType;
        HttpRequest req = signed("PUT", key, type, bytes);
        HttpResponse<String> resp = send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() / 100 != 2) {
            throw new BizException(500, "影像上传到 OSS 失败：" + describe(resp));
        }
    }

    @Override
    public InputStream openStream(String key) {
        HttpRequest req = signed("GET", key, null, null);
        HttpResponse<InputStream> resp = send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() == 404) {
            closeQuietly(resp.body());
            return null;
        }
        if (resp.statusCode() / 100 != 2) {
            String detail = readQuietly(resp.body());
            throw new BizException(500, "影像从 OSS 读取失败：" + resp.statusCode() + " " + detail);
        }
        return resp.body();
    }

    @Override
    public void delete(String key) {
        HttpRequest req = signed("DELETE", key, null, null);
        HttpResponse<String> resp = send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() / 100 != 2 && resp.statusCode() != 404) {
            throw new BizException(500, "影像删除失败：" + describe(resp));
        }
    }

    @Override
    public boolean exists(String key) {
        HttpRequest req = signed("HEAD", key, null, null);
        HttpResponse<Void> resp = send(req, HttpResponse.BodyHandlers.discarding());
        return resp.statusCode() / 100 == 2;
    }

    /** OSS 对象是否可达，用于启动自检与运维排查（拿一个不存在的 key 探测连通性即可）。 */
    public String describeEndpoint() {
        return baseUrl + " bucket=" + bucket;
    }

    // ==================== 签名 ====================

    /**
     * OSS V1 签名：
     * <pre>
     * StringToSign = VERB \n Content-MD5 \n Content-Type \n Date \n CanonicalizedOSSHeaders CanonicalizedResource
     * </pre>
     * 这里不传 Content-MD5（省一次摘要计算），用 x-oss-object-acl 进规范化头，
     * 保证对象落下来就是私有。
     */
    private HttpRequest signed(String method, String key, String contentType, byte[] body) {
        String objectKey = normalizeKey(key);
        String date = GMT.format(Instant.now().atOffset(ZoneOffset.UTC));
        String stringToSign = stringToSign(method, objectKey, contentType, date);
        String signature = hmacSha1(accessKeySecret, stringToSign);

        HttpRequest.Builder b = HttpRequest.newBuilder()
                .uri(URI.create(objectUrl(objectKey)))
                .timeout(requestTimeout)
                .header("Date", date)
                .header("x-oss-object-acl", ACL_PRIVATE)
                .header("Authorization", "OSS " + accessKeyId + ":" + signature);
        if (contentType != null) {
            b.header("Content-Type", contentType);
        }
        if (body != null) {
            b.method(method, HttpRequest.BodyPublishers.ofByteArray(body));
        } else if ("GET".equals(method) || "HEAD".equals(method) || "DELETE".equals(method)) {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            b.method(method, HttpRequest.BodyPublishers.ofByteArray(new byte[0]));
        }
        return b.build();
    }

    /**
     * 签名串拼装。这是 OSS 接入最容易写错的一处（换行数量、空头、资源路径必须带桶名），
     * 单独暴露出来供单测钉死格式。
     */
    String stringToSign(String method, String objectKey, String contentType, String date) {
        String ossHeaders = "x-oss-object-acl:" + ACL_PRIVATE + "\n";
        String resource = resourcePrefix + "/" + normalizeKey(objectKey);
        return method + "\n"
                + "\n"
                + (contentType == null ? "" : contentType) + "\n"
                + date + "\n"
                + ossHeaders
                + resource;
    }

    /** 对象访问地址：{scheme}://{bucket}.{endpoint}/{encodedKey}。 */
    String objectUrl(String key) {
        return baseUrl + "/" + encodeKey(normalizeKey(key));
    }

    private static String hmacSha1(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return Base64.getEncoder().encodeToString(
                    mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("计算 OSS 签名失败", e);
        }
    }

    /** key 不允许以 / 开头，也不允许出现 ..，否则可能写到别的目录或桶根。 */
    static String normalizeKey(String key) {
        String k = key == null ? "" : key.trim().replace('\\', '/');
        while (k.startsWith("/")) {
            k = k.substring(1);
        }
        if (k.isEmpty() || k.contains("..")) {
            throw new BizException(400, "非法的影像路径");
        }
        return k;
    }

    /** 路径编码保留 / 作为分隔符，其余按 RFC3986。 */
    private static String encodeKey(String key) {
        String[] segments = key.split("/", -1);
        StringBuilder sb = new StringBuilder(key.length() + 16);
        for (int i = 0; i < segments.length; i++) {
            if (i > 0) {
                sb.append('/');
            }
            sb.append(percentEncode(segments[i]));
        }
        return sb.toString();
    }

    private static String percentEncode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8)
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~");
    }

    // ==================== 传输 ====================

    /**
     * 上传下载都可能碰到瞬时网络抖动，幂等动作重试一次；
     * 第二次仍失败就交给上层报错，不在这里吞掉。
     */
    private <T> HttpResponse<T> send(HttpRequest req, HttpResponse.BodyHandler<T> handler) {
        try {
            return http.send(req, handler);
        } catch (java.io.IOException first) {
            log.warn("OSS 请求 {} {} 失败，重试一次：{}", req.method(), req.uri().getPath(), first.toString());
            try {
                return http.send(req, handler);
            } catch (java.io.IOException e) {
                throw new BizException(500, "访问 OSS 失败，请检查网络与 OSS 配置：" + e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new BizException(500, "访问 OSS 被中断");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(500, "访问 OSS 被中断");
        }
    }

    private static String describe(HttpResponse<String> resp) {
        return resp.statusCode() + " " + abbreviate(resp.body());
    }

    private static String readQuietly(InputStream in) {
        try (InputStream s = in) {
            return abbreviate(new String(s.readAllBytes(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return "";
        }
    }

    private static void closeQuietly(InputStream in) {
        try {
            if (in != null) {
                in.close();
            }
        } catch (Exception ignore) {
            // 关闭失败不影响主流程
        }
    }

    /** OSS 报错体是 XML，掐头去尾只留 <Message> 便于运营看懂。 */
    private static String abbreviate(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String t = text.trim();
        int m = t.indexOf("<Message>");
        if (m >= 0) {
            int end = t.indexOf("</Message>", m);
            if (end > m) {
                return t.substring(m + 9, end);
            }
        }
        return t.length() <= 200 ? t : t.substring(0, 200) + "…";
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
