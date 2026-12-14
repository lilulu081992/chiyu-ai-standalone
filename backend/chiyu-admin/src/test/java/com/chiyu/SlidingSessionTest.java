package com.chiyu;

import com.chiyu.auth.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 滑动会话的端到端行为。
 * <p>
 * 把续期阈值调到一年，等价于"任何令牌都落在续期窗口内"，
 * 这样不用等 8 小时也能验证：响应头是否下发、新令牌是否可继续用、会话号是否保持不变。
 * 阈值本身的边界在 {@code JwtSlidingSessionTest} 里单测。
 */
@SpringBootTest(properties = {
        "chiyu.auth.dev-header-fallback=false",
        "chiyu.auth.refresh-threshold-seconds=31536000"
})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class SlidingSessionTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtService jwtService;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("令牌落在续期窗口内时，响应头下发新令牌，且新令牌能继续访问")
    void renewsAndNewTokenWorks() throws Exception {
        Login login = login();

        MvcResult first = mvc.perform(get("/api/v1/auth/me")
                .header("Authorization", "Bearer " + login.token())
                .header("X-Tenant-Id", login.tenantId())).andReturn();

        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        String renewed = first.getResponse().getHeader(JwtService.REFRESH_HEADER);
        assertThat(renewed).as("续期窗口内应在响应头返回新令牌").isNotBlank();

        JwtService.Claims oldClaims = jwtService.parse(login.token());
        JwtService.Claims newClaims = jwtService.parse(renewed);
        assertThat(newClaims).isNotNull();
        assertThat(newClaims.expiresAt()).isGreaterThanOrEqualTo(oldClaims.expiresAt());
        // 会话号必须沿用，否则续期本身就是一次"把自己踢下线"
        assertThat(newClaims.sessionId()).isEqualTo(oldClaims.sessionId());
        assertThat(newClaims.userId()).isEqualTo(oldClaims.userId());

        MvcResult second = mvc.perform(get("/api/v1/auth/me")
                .header("Authorization", "Bearer " + renewed)
                .header("X-Tenant-Id", login.tenantId())).andReturn();
        assertThat(second.getResponse().getStatus()).isEqualTo(200);

        // 老令牌在过期前依然有效：续期是"多发一张"，不是"作废旧张"
        MvcResult legacy = mvc.perform(get("/api/v1/auth/me")
                .header("Authorization", "Bearer " + login.token())
                .header("X-Tenant-Id", login.tenantId())).andReturn();
        assertThat(legacy.getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("未登录请求不会拿到续期令牌")
    void noRenewalHeaderWithoutToken() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/auth/me")).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(401);
        assertThat(result.getResponse().getHeader(JwtService.REFRESH_HEADER)).isNull();
    }

    private Login login() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(
                        Map.of("username", "13900001111", "password", "Store@123")))).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode data = mapper.readTree(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        return new Login(data.path("token").asText(), data.path("tenants").get(0).path("id").asText());
    }

    private record Login(String token, String tenantId) {
    }
}
