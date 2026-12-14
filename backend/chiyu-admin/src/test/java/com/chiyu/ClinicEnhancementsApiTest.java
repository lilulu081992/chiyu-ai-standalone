package com.chiyu;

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
 * 接口层回归：/phrases 字面量路径不能落到 /{id} 上，
 * 病历详情响应必须带 attachments（前端才不会显示「没有图片」）。
 */
@SpringBootTest
@ActiveProfiles("local")
@AutoConfigureMockMvc
class ClinicEnhancementsApiTest {

    @Autowired
    private MockMvc mvc;

    private final ObjectMapper mapper = new ObjectMapper();

    private String token() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(
                                Map.of("username", "admin", "password", "Admin@123"))))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return read(result).path("data").path("token").asText();
    }

    private JsonNode read(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("/records/phrases 不被 /records/{id} 吞掉，返回六类常用语")
    void phrasesEndpointIsReachable() throws Exception {
        String token = token();
        MvcResult result = mvc.perform(get("/api/v1/clinic/records/phrases")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", "1001"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode data = read(result).path("data");
        assertThat(data.has("chiefComplaint")).isTrue();
        assertThat(data.has("diagnosis")).isTrue();
        assertThat(data.path("diagnosis").size()).isGreaterThan(0);
    }

    @Test
    @DisplayName("病历详情响应带 attachments 字段（前端一次请求即可渲染影像）")
    void recordDetailExposesAttachments() throws Exception {
        String token = token();
        MvcResult list = mvc.perform(get("/api/v1/clinic/records")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", "1001"))
                .andReturn();
        assertThat(list.getResponse().getStatus()).isEqualTo(200);
        JsonNode arr = read(list).path("data");
        if (arr.isEmpty()) {
            return; // 该环境没有种子病历时跳过，字段契约由 Service 层用例覆盖
        }
        String id = arr.get(0).path("id").asText();
        MvcResult detail = mvc.perform(get("/api/v1/clinic/records/" + id)
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", "1001"))
                .andReturn();
        assertThat(detail.getResponse().getStatus()).isEqualTo(200);
        JsonNode data = read(detail).path("data");
        assertThat(data.has("attachments")).isTrue();
        assertThat(data.has("teeth")).isTrue();
    }
}
