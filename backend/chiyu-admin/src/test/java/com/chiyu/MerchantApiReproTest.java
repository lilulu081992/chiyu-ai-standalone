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
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 复现清单 #34（商户详情内部错误）与 #36（新增门店报错）。
 */
@SpringBootTest
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class MerchantApiReproTest {

    @Autowired private MockMvc mvc;
    private final ObjectMapper mapper = new ObjectMapper();

    private String token() throws Exception {
        MvcResult r = mvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("username", "admin", "password", "Admin@123"))))
                .andReturn();
        return read(r).path("data").path("token").asText();
    }

    private JsonNode read(MvcResult r) throws Exception {
        return mapper.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("商户详情：种子商户应正常返回，不带 500")
    void merchantDetailOk() throws Exception {
        MvcResult r = mvc.perform(get("/api/v1/admin/merchants/7001")
                .header("Authorization", "Bearer " + token()))
                .andReturn();
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(read(r).path("data").has("merchant")).isTrue();
    }

    @Test
    @DisplayName("新增门店：转移号码留空也能创建成功")
    void createStoreWithoutTransferNumber() throws Exception {
        Map<String, Object> body = Map.of(
                "name", "测试新店",
                "publicPhone", "01088888888",
                "transferNumber", "",
                "businessHours", "09:00-18:00");
        MvcResult r = mvc.perform(post("/api/v1/admin/stores?merchantId=7002")
                .header("Authorization", "Bearer " + token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(body)))
                .andReturn();
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(read(r).path("data").path("name").asText()).isEqualTo("测试新店");
    }
}
