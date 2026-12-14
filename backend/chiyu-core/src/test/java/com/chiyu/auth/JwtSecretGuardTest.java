package com.chiyu.auth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 密钥强度守卫。
 * <p>
 * 这条用例守的是"宁可起不来，也不带弱密钥上线"：
 * 生产 profile 里 {@code chiyu.auth.jwt-secret: ${CHIYU_JWT_SECRET:}} 没有默认值，
 * 环境变量一漏配就会走到这里。此时必须明确报错并说明怎么配，
 * 而不是用空密钥把用户令牌签出来——那种情况下任何人都能伪造登录态。
 */
class JwtSecretGuardTest {

    @Test
    @DisplayName("空密钥拒绝启动")
    void blankSecretRejected() {
        assertThatThrownBy(() -> new JwtService("", 3600))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CHIYU_JWT_SECRET");
    }

    @Test
    @DisplayName("空值（未配置）也拒绝")
    void nullSecretRejected() {
        assertThatThrownBy(() -> new JwtService(null, 3600))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 字节");
    }

    @Test
    @DisplayName("短密钥拒绝，且提示具体长度要求")
    void shortSecretRejected() {
        assertThatThrownBy(() -> new JwtService("chiyu-dev-secret", 3600))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 字节");
    }

    @Test
    @DisplayName("恰好 32 字节可通过（边界值）")
    void exactly32BytesAccepted() {
        String secret = "01234567890123456789012345678901";
        assertThatCode(() -> new JwtService(secret, 3600)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("签发与校验闭环：换密钥后旧令牌失效")
    void issuedTokenRejectedByAnotherSecret() {
        String a = "01234567890123456789012345678901";
        String b = "10987654321098765432109876543210";
        JwtService issuer = new JwtService(a, 3600);
        String token = issuer.issue(8001L, "admin", "PLATFORM");

        JwtService other = new JwtService(b, 3600);
        org.assertj.core.api.Assertions.assertThat(other.parse(token)).isNull();
        org.assertj.core.api.Assertions.assertThat(issuer.parse(token)).isNotNull();
    }
}
