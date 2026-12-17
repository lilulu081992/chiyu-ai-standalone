package com.chiyu;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;

/**
 * R4-04：CORS 白名单必须生效——合法域名回显 Allow-Origin，恶意域名不回显。
 * 线上曾出现合法 Origin 预检 403、普通 GET 无 CORS 头的问题，这里用 MockMvc 锁定行为。
 */
@SpringBootTest
@ActiveProfiles("local")
@AutoConfigureMockMvc
class CorsWhitelistTest {

    @Autowired
    private MockMvc mvc;

    @Test
    @DisplayName("合法 Origin 的普通 GET 回显 Allow-Origin")
    void legalOriginGetEchoes() throws Exception {
        MvcResult r = mvc.perform(get("/api/v1/public/health")
                        .header("Origin", "https://chiyuai.online"))
                .andReturn();
        assertThat(r.getResponse().getHeader("Access-Control-Allow-Origin"))
                .isEqualTo("https://chiyuai.online");
    }

    @Test
    @DisplayName("恶意 Origin 的普通 GET 不回显 Allow-Origin")
    void evilOriginGetBlocked() throws Exception {
        MvcResult r = mvc.perform(get("/api/v1/public/health")
                        .header("Origin", "https://evil.example.com"))
                .andReturn();
        assertThat(r.getResponse().getHeader("Access-Control-Allow-Origin")).isNull();
    }

    @Test
    @DisplayName("合法 Origin 的预检返回 Allow-Origin 而非 403")
    void legalOriginPreflightOk() throws Exception {
        MvcResult r = mvc.perform(options("/api/v1/public/health")
                        .header("Origin", "https://chiyuai.online")
                        .header("Access-Control-Request-Method", "GET"))
                .andReturn();
        assertThat(r.getResponse().getStatus()).isNotEqualTo(403);
        assertThat(r.getResponse().getHeader("Access-Control-Allow-Origin"))
                .isEqualTo("https://chiyuai.online");
    }

    @Test
    @DisplayName("恶意 Origin 的预检被拒（无 Allow-Origin）")
    void evilOriginPreflightBlocked() throws Exception {
        MvcResult r = mvc.perform(options("/api/v1/public/health")
                        .header("Origin", "https://evil.example.com")
                        .header("Access-Control-Request-Method", "GET"))
                .andReturn();
        assertThat(r.getResponse().getHeader("Access-Control-Allow-Origin")).isNull();
    }
}
