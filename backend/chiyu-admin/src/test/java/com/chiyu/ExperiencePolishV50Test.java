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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * v50 好用性整改：统一指标口径（含上下月对比/更新时间）、日报真实送达回执、
 * 账号级界面偏好持久化。
 */
@SpringBootTest(properties = "chiyu.auth.dev-header-fallback=false")
@ActiveProfiles("local")
@AutoConfigureMockMvc
class ExperiencePolishV50Test {

    @Autowired
    private MockMvc mvc;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("统一指标接口：一次返回本月/上月/去年同月 + 更新时间 + 口径说明")
    void overviewMetricsUnifiesCurrentAndComparison() throws Exception {
        String token = tokenOf("staff01", "Staff@123");

        // 未登录不能读
        mvc.perform(get("/api/v1/ops/overview-metrics?month=2026-12"))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(401));

        JsonNode data = getJson("/api/v1/ops/overview-metrics?month=2026-12", token, "1001", 200).path("data");
        assertThat(data.path("month").asText()).isEqualTo("2026-12");
        assertThat(data.path("storeName").asText()).isNotBlank();
        assertThat(data.path("updatedAt").asText()).isNotBlank();
        assertThat(data.path("current").path("month").asText()).isEqualTo("2026-12");
        assertThat(data.path("previousMonth").path("month").asText()).isEqualTo("2026-11");
        assertThat(data.path("lastYearSameMonth").path("month").asText()).isEqualTo("2025-12");
        // 口径必须能解释三个核心数，老板才能对上账
        JsonNode caliber = data.path("caliber");
        assertThat(caliber.path("revisitRate").asText()).contains("复诊人数 ÷ 就诊人数");
        assertThat(caliber.path("received").asText()).contains("实收").contains("作废");
        assertThat(caliber.path("updatedAt").asText()).contains("实时");

        // 非法月份给出可修正的提示，而不是 500
        JsonNode bad = getJson("/api/v1/ops/overview-metrics?month=2026-13-99", token, "1001", 400);
        assertThat(bad.path("message").asText()).contains("YYYY-MM");

        // 缺省月份 = 本月
        JsonNode now = getJson("/api/v1/ops/overview-metrics", token, "1001", 200).path("data");
        assertThat(now.path("month").asText()).matches("\\d{4}-\\d{2}");
        assertThat(now.path("current").path("month").asText()).isEqualTo(now.path("month").asText());
    }

    @Test
    @DisplayName("日报推送返回真实回执：未接入公众号时 delivered=false，绝不谎称已推送")
    void dailyPushReturnsHonestReceipt() throws Exception {
        String token = tokenOf("staff01", "Staff@123");
        JsonNode res = postJson("/api/v1/ops/report/daily/push", Map.of(), token, "1001", 200).path("data");

        // local 测试环境未接入公众号 → NO_CHANNEL，回执必须明确未送达
        assertThat(res.path("delivered").asBoolean()).isFalse();
        assertThat(res.path("status").asText()).isEqualTo("NO_CHANNEL");
        assertThat(res.path("title").asText()).contains("未接入").doesNotContain("已推送").doesNotContain("已送达");
        assertThat(res.path("title").asText()).doesNotContain("已推送");
        assertThat(res.path("reportText").asText()).isNotBlank();
        assertThat(res.path("pushedAt").asText()).isNotBlank();
    }

    @Test
    @DisplayName("账号级界面偏好：新账号读出空、可整包保存、换会话再读仍一致，且不同账号互不影响")
    void uiPrefsPersistPerAccount() throws Exception {
        String staff = tokenOf("staff01", "Staff@123");
        String owner = tokenOf("13900001111", "Store@123");

        // 1. 首次读取返回空对象而不是报错（新账号没有行）
        JsonNode first = getJson("/api/v1/ui-prefs", staff, null, 200).path("data");
        assertThat(first.path("prefs").isObject()).isTrue();
        assertThat(first.path("prefs").size()).isZero();

        // 2. 保存整包偏好（教程进度/收藏/主题/密度/列设置）
        Map<String, Object> prefs = new LinkedHashMap<>();
        prefs.put("tutorialDone", List.of("step-welcome", "step-patient"));
        prefs.put("tutorialCurrent", "step-bill");
        prefs.put("favorites", List.of("overview", "patients"));
        prefs.put("recent", List.of("finances"));
        prefs.put("theme", "dark");
        prefs.put("density", "compact");
        prefs.put("tablePageSize", 50);
        prefs.put("tableCols", Map.of("patients:0:2", true));
        putJson("/api/v1/ui-prefs", prefs, staff, null, 200);

        // 3. 重新登录（新会话）读取：进度和偏好不随设备/缓存丢失
        String again = tokenOf("staff01", "Staff@123");
        JsonNode saved = getJson("/api/v1/ui-prefs", again, null, 200).path("data").path("prefs");
        assertThat(saved.path("theme").asText()).isEqualTo("dark");
        assertThat(saved.path("density").asText()).isEqualTo("compact");
        assertThat(saved.path("tutorialCurrent").asText()).isEqualTo("step-bill");
        assertThat(saved.path("tutorialDone").toString()).contains("step-welcome");
        assertThat(saved.path("favorites").toString()).contains("overview");
        assertThat(saved.path("tableCols").path("patients:0:2").asBoolean()).isTrue();

        // 4. 另一个账号（多门店店长、不带门店头）也能读自己的偏好，且读不到 staff 的
        JsonNode other = getJson("/api/v1/ui-prefs", owner, null, 200).path("data").path("prefs");
        assertThat(other.path("theme").isMissingNode() || !"dark".equals(other.path("theme").asText())).isTrue();

        // 5. 整包覆盖：新保存内容替换旧内容
        putJson("/api/v1/ui-prefs", Map.of("theme", "light"), staff, null, 200);
        JsonNode replaced = getJson("/api/v1/ui-prefs", staff, null, 200).path("data").path("prefs");
        assertThat(replaced.path("theme").asText()).isEqualTo("light");
        assertThat(replaced.path("tutorialCurrent").isMissingNode()).isTrue();
    }

    @Test
    @DisplayName("官方推荐问句「今年客单价趋势」经 /assistant/ask 返回 200 且带口径，不再 500")
    void recommendedAvgTicketQuestionReturnsChart() throws Exception {
        String owner = tokenOf("13900001111", "Store@123");
        JsonNode data = postJson("/api/v1/assistant/ask",
                Map.of("question", "今年客单价趋势"), owner, "1001", 200).path("data");
        assertThat(data.path("metric").asText()).isEqualTo("customer.price");
        assertThat(data.path("labels").size()).isEqualTo(12);
        assertThat(data.path("caliber").asText()).contains("客单价");
        assertThat(data.path("scope").asText()).isNotBlank();
    }

    // ==================== helpers ====================

    private String tokenOf(String username, String password) throws Exception {
        JsonNode res = postJson("/api/v1/auth/login",
                Map.of("username", username, "password", password), null, null, 200);
        return res.path("data").path("token").asText();
    }

    private JsonNode getJson(String path, String token, String tenantId, int expectStatus) throws Exception {
        var builder = get(path).header("Authorization", "Bearer " + token);
        if (tenantId != null) {
            builder.header("X-Tenant-Id", tenantId);
        }
        MvcResult result = mvc.perform(builder).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectStatus);
        return read(result);
    }

    private JsonNode postJson(String path, Map<String, Object> body, String token, String tenantId,
                              int expectStatus) throws Exception {
        var builder = post(path).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(body));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (tenantId != null) {
            builder.header("X-Tenant-Id", tenantId);
        }
        MvcResult result = mvc.perform(builder).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectStatus);
        return read(result);
    }

    private void putJson(String path, Map<String, Object> body, String token, String tenantId,
                         int expectStatus) throws Exception {
        var builder = put(path).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(body));
        if (tenantId != null) {
            builder.header("X-Tenant-Id", tenantId);
        }
        MvcResult result = mvc.perform(builder).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectStatus);
        read(result);
    }

    private JsonNode read(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        if (body == null || body.isBlank()) {
            return mapper.createObjectNode();
        }
        return mapper.readTree(body);
    }
}
