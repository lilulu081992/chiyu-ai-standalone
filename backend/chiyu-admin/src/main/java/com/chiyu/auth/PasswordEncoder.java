package com.chiyu.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.regex.Pattern;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * 密码摘要：PBKDF2-HMAC-SHA256，只用 JDK 自带实现，不引入额外依赖。
 * <p>
 * 存储格式：{@code pbkdf2$sha256$轮数$盐(base64)$摘要(base64)}。
 * 带轮数与盐的好处是以后提升强度时可以按记录逐条兼容升级，不用一次性重置所有人密码。
 * <p>
 * 比对使用 {@link MessageDigest#isEqual} 做定长比较，避免按字节短路泄露信息。
 */
public final class PasswordEncoder {

    private static final String PREFIX = "pbkdf2$sha256$";
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int ITERATIONS = 120_000;
    private static final int KEY_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** 初始密码字符集：去掉 0/O、1/l/I 等易混字符，方便电话或微信里口述给客户 */
    private static final char[] PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789".toCharArray();

    private static final Pattern HAS_LETTER = Pattern.compile("[A-Za-z]");
    private static final Pattern HAS_DIGIT = Pattern.compile("\\d");

    private PasswordEncoder() {
    }

    public static String encode(String rawPassword) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        byte[] hash = pbkdf2(rawPassword, salt, ITERATIONS);
        return PREFIX + ITERATIONS + "$"
                + Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(hash);
    }

    /**
     * 校验密码。存储格式非法或账号无密码时一律返回 false，不给调用方可利用的分支。
     */
    public static boolean matches(String rawPassword, String stored) {
        if (rawPassword == null || stored == null || !stored.startsWith(PREFIX)) {
            return false;
        }
        String[] parts = stored.substring(PREFIX.length()).split("\\$");
        if (parts.length != 3) {
            return false;
        }
        try {
            int iterations = Integer.parseInt(parts[0]);
            byte[] salt = Base64.getDecoder().decode(parts[1]);
            byte[] expected = Base64.getDecoder().decode(parts[2]);
            byte[] actual = pbkdf2(rawPassword, salt, iterations);
            return MessageDigest.isEqual(expected, actual);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** 生成一次性初始密码，交付给客户后强制其首次登录改密 */
    public static String randomInitialPassword() {
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(PASSWORD_CHARS[RANDOM.nextInt(PASSWORD_CHARS.length)]);
        }
        return sb.toString();
    }

    /**
     * 密码策略：至少 8 位、同时含字母与数字。
     * 不强制特殊字符——电话场景客户多用手机号后缀，过于严格会导致大量写在便签上的弱密码。
     */
    public static String validatePolicy(String password) {
        if (password == null || password.length() < 8) {
            return "密码至少 8 位";
        }
        if (password.length() > 64) {
            return "密码不超过 64 位";
        }
        if (!HAS_LETTER.matcher(password).find() || !HAS_DIGIT.matcher(password).find()) {
            return "密码需同时包含字母和数字";
        }
        return null;
    }

    private static byte[] pbkdf2(String password, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS);
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException("密码摘要计算失败", e);
        }
    }

    /** 仅测试与数据初始化用：复现给定盐的摘要，保证 SQL 种子数据可校验 */
    static String encodeWithSalt(String rawPassword, byte[] salt, int iterations) {
        return PREFIX + iterations + "$"
                + Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(pbkdf2(rawPassword, salt, iterations));
    }

    static String hashUtf8ForDebug(String s) {
        try {
            return Base64.getEncoder().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return "";
        }
    }
}
