package com.chiyu;

import com.chiyu.assistant.LlmKeyCipher;
import com.chiyu.audit.AuditAspect;
import com.chiyu.common.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v25：API Key 明文不泄漏的单元测试。
 */
class AssistantKeySecurityTest {

    @Test
    @DisplayName("AES-GCM 往返正确，且同一明文两次加密结果不同")
    void encryptRoundTrip() {
        LlmKeyCipher cipher = new LlmKeyCipher("unit-test-master-secret");
        String plain = "sk-1234567890abcdefghijklmnop";
        String c1 = cipher.encrypt(plain);
        String c2 = cipher.encrypt(plain);
        assertThat(c1).isNotEqualTo(c2);
        assertThat(c1).doesNotContain(plain);
        assertThat(cipher.decrypt(c1)).isEqualTo(plain);
        assertThat(cipher.decrypt(c2)).isEqualTo(plain);
    }

    @Test
    @DisplayName("未配置加密主密钥时拒绝加密，绝不降级为明文存储")
    void refuseWithoutMasterSecret() {
        LlmKeyCipher cipher = new LlmKeyCipher("");
        assertThat(cipher.enabled()).isFalse();
        assertThatThrownBy(() -> cipher.encrypt("sk-1234567890abcdefghij"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("未配置");
    }

    @Test
    @DisplayName("掩码只保留前3后4，中间段不泄露")
    void maskHidesMiddle() {
        String plain = "sk-abcdefghijklmnopqrstuvwxyz";
        String mask = LlmKeyCipher.mask(plain);
        assertThat(mask).startsWith("sk-").endsWith("wxyz");
        assertThat(mask).doesNotContain("abcdefghijklmnopqrst");
        assertThat(mask).contains("****");
    }

    @Test
    @DisplayName("审计切面把 apiKey / api_key / keyCipher 全部列入脱敏黑名单")
    void auditRedactsApiKeyFields() throws Exception {
        Method m = AuditAspect.class.getDeclaredMethod("isSensitive", String.class);
        m.setAccessible(true);
        AuditAspect aspect = new AuditAspect(null, new com.fasterxml.jackson.databind.ObjectMapper());
        for (String field : new String[]{"apiKey", "api_key", "apikey", "keyCipher", "key_cipher"}) {
            assertThat((Boolean) m.invoke(aspect, field)).as(field).isTrue();
        }
        assertThat((Boolean) m.invoke(aspect, "question")).isFalse();
    }
}
