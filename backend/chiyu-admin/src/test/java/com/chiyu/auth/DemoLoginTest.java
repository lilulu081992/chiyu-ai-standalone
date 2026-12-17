package com.chiyu.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 官网「在线体验」入口：体验账号免密进入、密码不能改、多人同时体验互不踢下线。
 */
@SpringBootTest(properties = {"chiyu.auth.demo-username=13900001111", "chiyu.auth.single-session=true"})
@AutoConfigureMockMvc
class DemoLoginTest {

    @Autowired private MockMvc mvc;
    private final ObjectMapper mapper = new ObjectMapper();

    private JsonNode postJson(String path, Map<String, Object> body, String token) throws Exception {
        var req = MockMvcRequestBuilders.post(path).contentType(MediaType.APPLICATION_JSON);
        if (body != null) {
            req.content(mapper.writeValueAsBytes(body));
        }
        if (token != null) {
            req.header("Authorization", "Bearer " + token);
        }
        var r = mvc.perform(req).andReturn();
        return mapper.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private int status(String path, String token) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.get(path).header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("体验入口不需要密码即可进入，拿到的是体验账号自己的权限")
    void demoLoginWithoutPassword() throws Exception {
        JsonNode res = postJson("/api/v1/auth/demo-login", null, null);
        assertThat(res.path("code").asInt()).isZero();
        JsonNode data = res.path("data");
        assertThat(data.path("user").path("username").asText()).isEqualTo("13900001111");
        assertThat(data.path("mustChangePassword").asBoolean()).isFalse();
        assertThat(status("/api/v1/auth/me", data.path("token").asText())).isEqualTo(200);
    }

    @Test
    @DisplayName("多人同时体验互不踢下线；体验登录也不会把账号主人踢下线")
    void concurrentDemoSessions() throws Exception {
        JsonNode first = postJson("/api/v1/auth/demo-login", null, null).path("data");
        JsonNode owner = postJson("/api/v1/auth/login",
                Map.of("username", "13900001111", "password", "Store@123"), null).path("data");
        JsonNode second = postJson("/api/v1/auth/demo-login", null, null).path("data");

        assertThat(status("/api/v1/auth/me", first.path("token").asText())).isEqualTo(200);
        assertThat(status("/api/v1/auth/me", second.path("token").asText())).isEqualTo(200);
        assertThat(status("/api/v1/auth/me", owner.path("token").asText())).isEqualTo(200);

        // 体验者退出不会影响其他正在体验的人
        postJson("/api/v1/auth/logout", null, second.path("token").asText());
        assertThat(status("/api/v1/auth/me", first.path("token").asText())).isEqualTo(200);
    }

    @Test
    @DisplayName("体验账号的密码不能修改")
    void demoPasswordCannotChange() throws Exception {
        String token = postJson("/api/v1/auth/demo-login", null, null).path("data").path("token").asText();
        JsonNode res = postJson("/api/v1/auth/password",
                Map.of("oldPassword", "Store@123", "newPassword", "Another@123"), token);
        assertThat(res.path("code").asInt()).isEqualTo(400);
        assertThat(res.path("message").asText()).contains("不能修改");
        // 原密码仍然可用
        assertThat(postJson("/api/v1/auth/login",
                Map.of("username", "13900001111", "password", "Store@123"), null).path("code").asInt()).isZero();
    }
}
