package com.chiyu.sms;

import com.chiyu.aliyun.AliyunRpcSignature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
 * 阿里云短信 SendSms 实现。
 * <p>
 * 只依赖 JDK HttpClient，不额外引入 SDK；签名与语音 CreateToken 共用
 * {@link AliyunRpcSignature}。调用失败会抛异常，由上层决定是否回滚密码重置。
 */
public class AliyunSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(AliyunSmsSender.class);
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);
    private static final String API_VERSION = "2017-05-25";

    private final SmsProperties props;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    public AliyunSmsSender(SmsProperties props) {
        this.props = props;
    }

    @Override
    public void send(String phone, String templateCode, Map<String, String> params) {
        if (phone == null || phone.isBlank()) {
            throw new IllegalArgumentException("接收手机号不能为空");
        }
        if (templateCode == null || templateCode.isBlank()) {
            throw new IllegalStateException("短信模板 CODE 未配置");
        }
        Map<String, String> query = new TreeMap<>();
        query.put("AccessKeyId", props.getAccessKeyId());
        query.put("Action", "SendSms");
        query.put("Format", "JSON");
        query.put("PhoneNumbers", phone);
        query.put("RegionId", props.getRegionId());
        query.put("SignName", props.getSignName());
        query.put("SignatureMethod", "HMAC-SHA1");
        query.put("SignatureNonce", UUID.randomUUID().toString());
        query.put("SignatureVersion", "1.0");
        query.put("TemplateCode", templateCode);
        query.put("TemplateParam", toJson(params));
        query.put("Timestamp", TIMESTAMP.format(Instant.now()));
        query.put("Version", API_VERSION);

        String signature = AliyunRpcSignature.sign("POST", query, props.getAccessKeySecret());
        String url = endpoint() + "/?" + AliyunRpcSignature.canonicalQuery(query)
                + "&Signature=" + AliyunRpcSignature.percentEncode(signature);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .POST(HttpRequest.BodyPublishers.noBody())
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode root = mapper.readTree(response.body());
            String code = root.path("Code").asText("");
            if (response.statusCode() / 100 != 2 || !"OK".equals(code)) {
                throw new IllegalStateException("阿里云短信发送失败：HTTP " + response.statusCode()
                        + "，Code=" + code + "，Message=" + root.path("Message").asText(""));
            }
            log.info("阿里云短信已发送，手机号={}，RequestId={}", mask(phone), root.path("RequestId").asText(""));
        } catch (Exception e) {
            throw new IllegalStateException("阿里云短信发送失败：" + e.getMessage(), e);
        }
    }

    private String endpoint() {
        String endpoint = props.getEndpoint() == null ? "" : props.getEndpoint().trim();
        if (endpoint.startsWith("http://") || endpoint.startsWith("https://")) {
            return endpoint.replaceAll("/+$", "");
        }
        return "https://" + endpoint;
    }

    private String toJson(Map<String, String> params) {
        try {
            return mapper.writeValueAsString(params == null ? Map.of() : params);
        } catch (Exception e) {
            throw new IllegalStateException("短信模板参数序列化失败", e);
        }
    }

    private String mask(String phone) {
        if (phone == null || phone.length() < 11) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }
}
