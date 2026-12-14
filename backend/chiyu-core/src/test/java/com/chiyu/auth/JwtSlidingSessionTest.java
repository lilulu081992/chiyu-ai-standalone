package com.chiyu.auth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 滑动会话续期规则。
 * <p>
 * 这组用例守的是"什么时候该续、续出来的令牌还算不算同一个人"：
 * 续期过早会让令牌无限延长，续期时丢掉 sid 会把人踢下线，两者都是线上事故。
 */
class JwtSlidingSessionTest {

    private static final String SECRET = "chiyu-test-secret-0123456789-abcdefghij";

    @Test
    @DisplayName("令牌还新的时候不续期，避免每次请求都换令牌")
    void freshTokenIsNotRefreshed() {
        JwtService jwt = new JwtService(SECRET, 28800);
        String token = jwt.issue(8001L, "admin", "PLATFORM", "sid-1");

        JwtService.Claims claims = jwt.parse(token);
        assertThat(jwt.refreshIfNeeded(claims)).isNull();
    }

    @Test
    @DisplayName("剩余有效期触及阈值时续签，且有效期重新拉满")
    void tokenNearExpiryIsRenewed() {
        // ttl=1 秒，阈值默认取一半（0 秒向下取整），任何令牌都落在续期窗口里
        JwtService jwt = new JwtService(SECRET, 2, true, 2);
        String token = jwt.issue(8001L, "admin", "PLATFORM", "sid-1");

        String renewed = jwt.refreshIfNeeded(jwt.parse(token));
        assertThat(renewed).isNotNull();

        JwtService.Claims fresh = jwt.parse(renewed);
        assertThat(fresh).isNotNull();
        assertThat(fresh.expiresAt()).isGreaterThanOrEqualTo(jwt.parse(token).expiresAt());
    }

    @Test
    @DisplayName("续期沿用原会话号，不会把自己踢下线")
    void renewalKeepsSessionId() {
        // 有效期与阈值都取 2 秒而不是 1 秒：1 秒的令牌经常在续签后、解析前就跨过整秒边界，
        // 用例会偶发拿到 null（本用例曾在同一天一次通过一次失败）；2 秒留出一整秒余量，
        // 判定仍然是「剩余 ≤ 阈值就续」，语义没变
        JwtService jwt = new JwtService(SECRET, 2, true, 2);
        String token = jwt.issue(8001L, "admin", "PLATFORM", "sid-abc");

        JwtService.Claims renewed = jwt.parse(jwt.refreshIfNeeded(jwt.parse(token)));
        assertThat(renewed.sessionId()).isEqualTo("sid-abc");
        assertThat(renewed.userId()).isEqualTo(8001L);
        assertThat(renewed.userType()).isEqualTo("PLATFORM");
    }

    @Test
    @DisplayName("患者令牌没有会话号，续期后依然没有，不会被当成员工令牌")
    void patientTokenStaysWithoutSessionId() {
        JwtService jwt = new JwtService(SECRET, 2, true, 2);
        String token = jwt.issue(9601L, "wx:9601", "PATIENT");

        JwtService.Claims renewed = jwt.parse(jwt.refreshIfNeeded(jwt.parse(token)));
        assertThat(renewed).isNotNull();
        assertThat(renewed.sessionId()).isEmpty();
        assertThat(renewed.userType()).isEqualTo("PATIENT");
    }

    @Test
    @DisplayName("关闭滑动续期后一律不签发新令牌")
    void slidingCanBeDisabled() {
        JwtService jwt = new JwtService(SECRET, 1, false, 0);
        String token = jwt.issue(8001L, "admin", "PLATFORM", "sid-1");

        assertThat(jwt.slidingRefreshEnabled()).isFalse();
        assertThat(jwt.refreshIfNeeded(jwt.parse(token))).isNull();
    }

    @Test
    @DisplayName("显式配置阈值时以配置为准")
    void explicitThresholdWins() {
        // 有效期 8 小时、阈值也是 8 小时 → 新令牌就落在窗口内
        JwtService aggressive = new JwtService(SECRET, 28800, true, 28800);
        String token = aggressive.issue(8001L, "admin", "PLATFORM", "sid-1");
        assertThat(aggressive.refreshIfNeeded(aggressive.parse(token))).isNotNull();

        // 阈值 1 秒 → 8 小时的令牌远未到期，不续
        JwtService relaxed = new JwtService(SECRET, 28800, true, 1);
        assertThat(relaxed.refreshIfNeeded(relaxed.parse(token))).isNull();
    }
}
