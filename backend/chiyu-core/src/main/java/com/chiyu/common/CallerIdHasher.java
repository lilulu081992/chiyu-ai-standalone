package com.chiyu.common;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * 来电号码脱敏与哈希。
 * <p>
 * 明文号码不出现在任何查询路径上：展示用 {@link #mask(String)}，
 * 老客识别用 {@link #hmac(String)}。用 HMAC 而不是裸 SHA-256，
 * 因为手机号空间只有百亿级，裸哈希可被彩虹表还原。
 * <p>
 * 生产环境必须把 {@code secret} 换成配置项并纳入密钥管理，不要保存这个默认值。
 */
public final class CallerIdHasher {

    /** 演示用密钥。上线前必须改为外部配置 */
    private static final String DEFAULT_SECRET = "chiyu-demo-secret-change-me";

    private CallerIdHasher() {
    }

    public static String mask(String phone) {
        if (phone == null) {
            return null;
        }
        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.length() < 7) {
            return "****";
        }
        return digits.substring(0, 3) + "****" + digits.substring(digits.length() - 4);
    }

    public static String hmac(String phone) {
        if (phone == null) {
            return null;
        }
        String digits = phone.replaceAll("[^0-9]", "");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(DEFAULT_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(digits.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("号码哈希失败", e);
        }
    }
}
