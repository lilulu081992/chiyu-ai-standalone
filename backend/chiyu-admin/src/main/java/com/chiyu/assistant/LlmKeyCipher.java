package com.chiyu.assistant;

import com.chiyu.common.BizException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 门店 API Key 的 AES-256-GCM 加解密（v25）。
 * <p>
 * 主密钥只从环境变量 {@code CHIYU_LLM_KEY_SECRET} 读取，经 SHA-256 派生 32 字节，
 * <b>不落库、不写死在代码或配置文件</b>。未配置主密钥时 {@link #enabled()} 为 false，
 * 保存接口直接拒绝，绝不允许降级成明文存储。
 * <p>
 * 密文格式：Base64( 12字节随机IV || GCM密文+tag )。同一明文每次加密结果不同。
 */
@Component
public class LlmKeyCipher {

    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;
    private static final String ALGO = "AES/GCM/NoPadding";

    private final byte[] key;

    public LlmKeyCipher(@Value("${chiyu.assistant.llm.key-secret:}") String secret) {
        if (secret == null || secret.isBlank()) {
            this.key = null;
            return;
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            this.key = md.digest(secret.trim().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("初始化大模型密钥加密器失败", e);
        }
    }

    public boolean enabled() {
        return key != null;
    }

    /**
     * 加密明文 Key。未配置主密钥时直接拒绝，不允许任何形式的明文落库。
     */
    public String encrypt(String plain) {
        requireEnabled();
        if (plain == null || plain.isBlank()) {
            throw new BizException(400, "API Key 不能为空");
        }
        try {
            byte[] iv = new byte[IV_LEN];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGO);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            // 异常信息绝不外泄，避免任何密文/明文片段进入错误提示
            throw new BizException(500, "API Key 加密失败，请稍后重试");
        }
    }

    /**
     * 解密。仅用于发起大模型请求时内存中使用，调用方用完即弃，不得写入日志或响应。
     */
    public String decrypt(String cipherText) {
        requireEnabled();
        if (cipherText == null || cipherText.isBlank()) {
            return null;
        }
        try {
            byte[] raw = Base64.getDecoder().decode(cipherText);
            if (raw.length <= IV_LEN) {
                return null;
            }
            byte[] iv = new byte[IV_LEN];
            byte[] ct = new byte[raw.length - IV_LEN];
            System.arraycopy(raw, 0, iv, 0, IV_LEN);
            System.arraycopy(raw, IV_LEN, ct, 0, ct.length);
            Cipher cipher = Cipher.getInstance(ALGO);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            // 密文损坏或主密钥不匹配：返回 null，由上层标记 INVALID_KEY
            return null;
        }
    }

    /** 生成展示用掩码：只保留前缀与末 4 位，中间全部打码 */
    public static String mask(String plain) {
        if (plain == null || plain.isBlank()) {
            return "";
        }
        String t = plain.trim();
        String head = t.length() >= 3 ? t.substring(0, 3) : t;
        String tail = t.length() >= 4 ? t.substring(t.length() - 4) : "";
        return head + "****************" + tail;
    }

    private void requireEnabled() {
        if (!enabled()) {
            throw new BizException(503, "服务端未配置大模型凭证加密主密钥，无法保存 API Key，请联系平台管理员");
        }
    }
}
