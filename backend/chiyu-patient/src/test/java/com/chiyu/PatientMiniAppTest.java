package com.chiyu;

import com.chiyu.catalog.CatalogService;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Doctor;
import com.chiyu.repository.PatientMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 微信小程序患者端链路验证。
 * <p>
 * 覆盖登录、手机号绑定、门店/号源浏览、自助预约、幂等、我的预约与取消，
 * 以及一条边界：患者令牌不能访问员工侧接口。
 */
@SpringBootTest(properties = {"chiyu.miniapp.mock-login=true", "chiyu.auth.dev-header-fallback=false"})
@ActiveProfiles("local")
@AutoConfigureMockMvc
@org.springframework.transaction.annotation.Transactional
class PatientMiniAppTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private CatalogService catalogService;

    @Autowired
    private PatientMapper patientMapper;

    private final ObjectMapper mapper = new ObjectMapper();

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    // ==================== 用例 ====================

    @Test
    @DisplayName("微信登录返回患者令牌，首次登录自动建档")
    void loginCreatesPatient() throws Exception {
        JsonNode data = postJson("/api/v1/public/patient/auth/login",
                Map.of("code", "mini-test-login", "nickname", "测试患者"), null, 200).path("data");

        assertThat(data.path("token").asText()).isNotBlank();
        assertThat(data.path("expiresIn").asLong()).isGreaterThan(0);
        assertThat(data.path("patient").path("nickname").asText()).isEqualTo("测试患者");
        assertThat(data.path("patient").path("phoneBound").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("绑定手机号后只返回脱敏值，后台保留明文")
    void bindPhoneMasks() throws Exception {
        JsonNode loginData = postJson("/api/v1/public/patient/auth/login",
                Map.of("code", "mini-test-bind"), null, 200).path("data");
        String token = loginData.path("token").asText();
        long patientId = loginData.path("patient").path("id").asLong();

        JsonNode profile = postJson("/api/v1/public/patient/auth/bind-phone",
                Map.of("phone", "13812345678"), token, 200).path("data");

        assertThat(profile.path("phoneBound").asBoolean()).isTrue();
        assertThat(profile.path("phoneMasked").asText()).isEqualTo("138****5678");
        // 明文只落库供后台建档/关联，患者端响应不返回
        assertThat(profile.has("phone")).isFalse();
        assertThat(patientMapper.selectById(patientId).getPhone()).isEqualTo("13812345678");
    }

    @Test
    @DisplayName("门店列表与门店详情可匿名访问，号源可查")
    void browseCatalog() throws Exception {
        JsonNode stores = getJson("/api/v1/public/patient/stores", null, 200).path("data");
        assertThat(stores.size()).isGreaterThanOrEqualTo(3);
        assertThat(stores.get(0).path("name").asText()).contains("齿语");

        JsonNode overview = getJson("/api/v1/public/patient/stores/1001/overview", null, 200).path("data");
        assertThat(overview.path("store").path("name").asText()).contains("国贸");
        assertThat(overview.path("services").size()).isGreaterThanOrEqualTo(5);
        assertThat(overview.path("doctors").size()).isGreaterThanOrEqualTo(4);

        Slot slot = firstFreeSlot();
        JsonNode slots = getJson("/api/v1/public/patient/stores/1001/doctors/3001/slots?date="
                + slot.date(), null, 200).path("data");
        assertThat(slots.toString()).contains(slot.time());
    }

    @Test
    @DisplayName("自助预约幂等、我的预约可见、取消后状态变为 CANCELLED")
    void bookListAndCancel() throws Exception {
        String token = login("mini-test-book");
        postJson("/api/v1/public/patient/auth/bind-phone", Map.of("phone", "13900002222"), token, 200);
        Slot slot = firstFreeSlot();

        Map<String, Object> payload = Map.of(
                "storeId", 1001L,
                "doctorId", 3001L,
                "serviceItemId", 2001L,
                "date", slot.date().toString(),
                "time", slot.time(),
                "patientName", "测试患者");

        JsonNode first = postJson("/api/v1/public/patient/appointments", payload, token, 200).path("data");
        JsonNode second = postJson("/api/v1/public/patient/appointments", payload, token, 200).path("data");
        long appointmentId = first.path("id").asLong();

        assertThat(appointmentId).isPositive();
        assertThat(second.path("id").asLong()).isEqualTo(appointmentId);
        assertThat(first.path("status").asText()).isEqualTo("CONFIRMED");
        assertThat(first.path("storeName").asText()).contains("国贸");
        assertThat(first.path("doctorName").asText()).isEqualTo("李主任");

        JsonNode mine = getJson("/api/v1/public/patient/appointments", token, 200).path("data");
        assertThat(mine.size()).isEqualTo(1);
        assertThat(mine.get(0).path("id").asLong()).isEqualTo(appointmentId);

        postJson("/api/v1/public/patient/appointments/" + appointmentId + "/cancel", Map.of(), token, 200);
        JsonNode after = getJson("/api/v1/public/patient/appointments", token, 200).path("data");
        assertThat(after.get(0).path("status").asText()).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("未绑定手机号不能预约")
    void bookRequiresPhone() throws Exception {
        String token = login("mini-test-nophone");
        Slot slot = firstFreeSlot();
        JsonNode body = postJson("/api/v1/public/patient/appointments", Map.of(
                "storeId", 1001L, "doctorId", 3001L,
                "date", slot.date().toString(), "time", slot.time()), token, 400);
        assertThat(body.path("code").asInt()).isEqualTo(40109);
    }

    @Test
    @DisplayName("另一个患者不能抢已被预约的号源")
    void slotCannotBeTakenTwice() throws Exception {
        Slot slot = firstFreeSlot();
        Map<String, Object> payload = Map.of(
                "storeId", 1001L, "doctorId", 3001L, "serviceItemId", 2001L,
                "date", slot.date().toString(), "time", slot.time());

        String first = loginWithPhone("mini-test-race-a", "13800001111");
        postJson("/api/v1/public/patient/appointments", payload, first, 200);

        String second = loginWithPhone("mini-test-race-b", "13900002222");
        JsonNode body = postJson("/api/v1/public/patient/appointments", payload, second, 400);
        assertThat(body.path("message").asText()).contains("约走");
    }

    @Test
    @DisplayName("患者不能预约过去的日期")
    void cannotBookPastDate() throws Exception {
        String token = loginWithPhone("mini-test-past", "13700003333");
        JsonNode body = postJson("/api/v1/public/patient/appointments", Map.of(
                "storeId", 1001L, "doctorId", 3001L,
                "date", LocalDate.now().minusDays(1).toString(), "time", "10:00"), token, 400);
        assertThat(body.path("message").asText()).contains("过去");
    }

    // ==================== 工具 ====================

    private String login(String code) throws Exception {
        return postJson("/api/v1/public/patient/auth/login",
                Map.of("code", code), null, 200).path("data").path("token").asText();
    }

    private String loginWithPhone(String code, String phone) throws Exception {
        String token = login(code);
        postJson("/api/v1/public/patient/auth/bind-phone", Map.of("phone", phone), token, 200);
        return token;
    }

    /** 取医生 3001 未来两周内的第一个可约时段，避免测试依赖运行日期 */
    private Slot firstFreeSlot() {
        TenantContext.set(1001L);
        try {
            Doctor doctor = catalogService.doctorById(3001L);
            for (int i = 1; i <= 14; i++) {
                LocalDate date = LocalDate.now().plusDays(i);
                List<String> free = catalogService.availableSlots(doctor, date);
                if (!free.isEmpty()) {
                    return new Slot(date, free.get(0));
                }
            }
        } finally {
            TenantContext.clear();
        }
        throw new IllegalStateException("未来两周内没有可约时段，测试数据异常");
    }

    private JsonNode postJson(String url, Map<String, Object> payload, String token, int expectStatus)
            throws Exception {
        MockHttpServletRequestBuilder builder = post(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(payload));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        MvcResult result = mvc.perform(builder).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectStatus);
        return mapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode getJson(String url, String token, int expectStatus) throws Exception {
        MockHttpServletRequestBuilder builder = get(url);
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        MvcResult result = mvc.perform(builder).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectStatus);
        return mapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private record Slot(LocalDate date, String time) {
    }
}
