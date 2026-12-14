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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 2026.12 测试执行报告里两个缺陷的回归用例。
 * <p>
 * D-01：知情同意书作废接口漏传请求体时返回 500「服务内部错误」，调用方无从判断是自己写错了；
 * D-02：手工建档不校验手机号，同一号码能建出第二份档案，与批量导入「重复跳过」的口径不一致。
 * <p>
 * 两个用例都按接口层真实调用断言，避免以后改 Controller 签名时悄悄退化。
 */
@SpringBootTest
@ActiveProfiles("local")
@AutoConfigureMockMvc
class ReportDefectFixTest {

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

    private MockHttpServletRequestBuilder withAuth(MockHttpServletRequestBuilder builder, String token) {
        return builder.header("Authorization", "Bearer " + token).header("X-Tenant-Id", "1001");
    }

    /** 建一份可随意作废的患者档案，手机号随机，避免撞上种子数据或手机号唯一校验。 */
    private String newPatient(String token, String name) throws Exception {
        Map<String, Object> cmd = new HashMap<>();
        cmd.put("name", name);
        cmd.put("phone", "137" + ThreadLocalRandom.current().nextInt(10000000, 99999999));
        cmd.put("sex", "MALE");
        MvcResult result = mvc.perform(withAuth(post("/api/v1/clinic/patients"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(cmd)))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return read(result).path("data").path("id").asText();
    }

    private String firstTemplateId(String token) throws Exception {
        MvcResult result = mvc.perform(withAuth(get("/api/v1/clinic/consents/templates"), token))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode arr = read(result).path("data");
        assertThat(arr).isNotEmpty();
        return arr.get(0).path("id").asText();
    }

    private String signedDocument(String token) throws Exception {
        String patientId = newPatient(token, "作废用例患者");
        Map<String, Object> cmd = new HashMap<>();
        cmd.put("clinicPatientId", patientId);
        cmd.put("templateId", firstTemplateId(token));
        cmd.put("signMethod", "ELECTRONIC");
        MvcResult result = mvc.perform(withAuth(post("/api/v1/clinic/consents/documents/sign"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(cmd)))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return read(result).path("data").path("id").asText();
    }

    @Test
    @DisplayName("D-01：作废同意书漏传原因返回 4xx，不再是 500「服务内部错误」")
    void voidWithoutReasonIsClientError() throws Exception {
        String token = token();
        String docId = signedDocument(token);

        // 1) 完全没有请求体：不能是 500，必须让调用方看出是请求缺东西
        MvcResult noBody = mvc.perform(withAuth(
                post("/api/v1/clinic/consents/documents/" + docId + "/void"), token)).andReturn();
        assertThat(noBody.getResponse().getStatus())
                .as("缺请求体不应触发服务端错误")
                .isBetween(400, 499);

        // 2) 请求头写成表单（PowerShell、Postman 未指定 Content-Type 时的默认值）：
        //    Spring 抛 415，兜底分支若不接住就会变成 500
        MvcResult wrongType = mvc.perform(withAuth(
                        post("/api/v1/clinic/consents/documents/" + docId + "/void"), token)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)).andReturn();
        assertThat(wrongType.getResponse().getStatus()).isEqualTo(415);
        assertThat(read(wrongType).path("message").asText()).contains("application/json");

        // 3) 正文是空对象：走业务校验，明确告知缺的是作废原因
        MvcResult emptyJson = mvc.perform(withAuth(
                        post("/api/v1/clinic/consents/documents/" + docId + "/void"), token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn();
        assertThat(emptyJson.getResponse().getStatus()).isEqualTo(400);
        assertThat(read(emptyJson).path("message").asText()).contains("作废原因");

        // 4) 带原因才真正作废
        MvcResult ok = mvc.perform(withAuth(
                        post("/api/v1/clinic/consents/documents/" + docId + "/void"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("reason", "患者改约，重新签署"))))
                .andReturn();
        assertThat(ok.getResponse().getStatus()).isEqualTo(200);
        assertThat(read(ok).path("data").path("status").asText()).isEqualTo("VOID");
    }

    @Test
    @DisplayName("D-02：同手机号重复建档被拒，家属共用号码经确认后可强制新建")
    void duplicatePhoneIsRejectedUnlessForced() throws Exception {
        String token = token();
        String phone = "136" + ThreadLocalRandom.current().nextInt(10000000, 99999999);
        Map<String, Object> first = new HashMap<>();
        first.put("name", "唯一号码患者");
        first.put("phone", phone);

        MvcResult created = mvc.perform(withAuth(post("/api/v1/clinic/patients"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(first)))
                .andReturn();
        assertThat(created.getResponse().getStatus()).isEqualTo(200);
        String chartNo = read(created).path("data").path("chartNo").asText();

        // 换个名字、同一个号码：仍然拒绝，并回带已有档案信息，方便前台直接跳转
        Map<String, Object> second = new HashMap<>();
        second.put("name", "同号码另一人");
        second.put("phone", phone);
        MvcResult dup = mvc.perform(withAuth(post("/api/v1/clinic/patients"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(second)))
                .andReturn();
        assertThat(dup.getResponse().getStatus()).isEqualTo(400);
        JsonNode dupBody = read(dup);
        assertThat(dupBody.path("code").asInt()).isEqualTo(40942);
        assertThat(dupBody.path("message").asText()).contains(chartNo).contains(phone);

        // 家属共用手机号：前端二次确认后带 forceNew 重发，允许建第二份档案
        MvcResult forced = mvc.perform(withAuth(post("/api/v1/clinic/patients"), token)
                        .param("forceNew", "true")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(second)))
                .andReturn();
        assertThat(forced.getResponse().getStatus()).isEqualTo(200);
        assertThat(read(forced).path("data").path("chartNo").asText()).isNotEqualTo(chartNo);
    }
}
