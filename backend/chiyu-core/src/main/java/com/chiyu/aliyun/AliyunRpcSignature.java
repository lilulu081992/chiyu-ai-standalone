package com.chiyu.aliyun;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;

/**
 * 阿里云 POP RPC 签名工具。
 * <p>
 * 语音 NLS 的 CreateToken 与短信 SendSms 都使用同一套 HMAC-SHA1 签名规则，
 * 统一放在这里，避免两处实现出现细微差异导致线上偶发签名失败。
 */
public final class AliyunRpcSignature {

    private AliyunRpcSignature() {
    }

    /** 参数按字典序拼接后两次编码，再以 AccessKeySecret 做 HMAC-SHA1。 */
    public static String sign(String httpMethod, Map<String, String> params, String accessKeySecret) {
        String canonical = canonicalQuery(params);
        String stringToSign = httpMethod + "&" + percentEncode("/") + "&" + percentEncode(canonical);
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec((accessKeySecret + "&").getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return Base64.getEncoder().encodeToString(mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("计算阿里云签名失败", e);
        }
    }

    /** 参数按 key 字典序拼接，key 与 value 都要做 RFC3986 编码。 */
    public static String canonicalQuery(Map<String, String> params) {
        Map<String, String> sorted = new TreeMap<>(params);
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append('&');
            }
            sb.append(percentEncode(e.getKey())).append('=').append(percentEncode(e.getValue()));
        }
        return sb.toString();
    }

    /** 阿里云要求的 RFC3986 编码：空格 %20、星号 %2A、波浪线保留。 */
    public static String percentEncode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8)
                .replace("+", "%20")
                .replace("*", "%2A")
                .replace("%7E", "~");
    }
}
