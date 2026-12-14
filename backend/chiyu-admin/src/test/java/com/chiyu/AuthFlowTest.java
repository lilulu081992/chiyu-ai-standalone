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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 认证与授权链路验证。
 * <p>
 * 这组用例守的是本项目最重要的一条边界：<b>门店号不再被信任</b>。
 * 关掉了开发直通（dev-header-fallback=false），完全按生产规则走。
 */
// local profile 默认关掉单点登录（避免 H2 重启导致本地掉线），
// 但用例守的是生产规则，所以这里显式打开，两条单点用例才真正有意义
@SpringBootTest(properties = {
        "chiyu.auth.dev-header-fallback=false",
        "chiyu.auth.single-session=true"
})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class AuthFlowTest {

    @Autowired
    private MockMvc mvc;

    private final ObjectMapper mapper = new ObjectMapper();

    // ==================== 登录 ====================

    @Test
    @DisplayName("商户管理员登录成功，返回令牌与两家授权门店")
    void merchantLogin() throws Exception {
        JsonNode data = postJson("/api/v1/auth/login",
                Map.of("username", "13900001111", "password", "Store@123"), null, 200).path("data");

        assertThat(data.path("token").asText()).isNotBlank();
        assertThat(data.path("expiresIn").asLong()).isGreaterThan(0);
        assertThat(data.path("user").path("userType").asText()).isEqualTo("MERCHANT");
        assertThat(data.path("tenants")).hasSize(2);
        assertThat(data.path("tenants").get(0).path("roleCode").asText()).isEqualTo("TENANT_ADMIN");
    }

    @Test
    @DisplayName("密码错误与账号不存在返回同一句话，不泄露账号是否存在")
    void wrongPasswordDoesNotLeakAccountExistence() throws Exception {
        JsonNode wrongPwd = postJson("/api/v1/auth/login",
                Map.of("username", "13900001111", "password", "wrong-pass"), null, 400);
        JsonNode noUser = postJson("/api/v1/auth/login",
                Map.of("username", "no-such-user", "password", "whatever1"), null, 400);

        assertThat(wrongPwd.path("code").asInt()).isEqualTo(40101);
        assertThat(noUser.path("code").asInt()).isEqualTo(40101);
        assertThat(wrongPwd.path("message").asText())
                .isEqualTo(noUser.path("message").asText());
    }

    @Test
    @DisplayName("未登录访问业务接口返回 401")
    void noTokenRejected() throws Exception {
        mvc.perform(get("/api/v1/ops/usage"))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(401));
    }

    @Test
    @DisplayName("伪造令牌签名被拒绝")
    void forgedTokenRejected() throws Exception {
        String fake = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiI4MDAxIn0.invalidsignature";
        mvc.perform(get("/api/v1/ops/usage").header("Authorization", "Bearer " + fake))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(401));
    }

    // ==================== 授权 ====================

    @Test
    @DisplayName("商户账号访问平台后台被拒绝（缺 merchant:view）")
    void merchantCannotReachAdminArea() throws Exception {
        String token = tokenOf("13900001111", "Store@123");
        mvc.perform(get("/api/v1/admin/merchants").header("Authorization", "Bearer " + token))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(403));
    }

    @Test
    @DisplayName("多门店账号未指定门店时 /auth/me 仍可调用，但业务接口要求先选门店")
    void meWorksWithoutTenantButBusinessDoesNot() throws Exception {
        String token = tokenOf("13900001111", "Store@123");

        // /auth/me 是前端"发现有哪些门店"的入口，必须先能调通
        JsonNode me = getJson("/api/v1/auth/me", token, null, 200).path("data");
        assertThat(me.path("tenants")).hasSize(2);
        assertThat(me.path("permissions")).isEmpty();

        // 业务接口拿不到门店时必须明确拒绝，不能猜一家去查数据
        mvc.perform(get("/api/v1/ops/usage").header("Authorization", "Bearer " + token))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(403));
    }

    @Test
    @DisplayName("商户账号访问未授权门店被拒绝，即使自己改请求头")
    void merchantCannotAccessOtherStore() throws Exception {
        String token = tokenOf("13900001111", "Store@123");
        // 1003 属于另一家商户「康乐齿科」
        mvc.perform(get("/api/v1/ops/usage")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", "1003"))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(403));

        // 授权门店 1001 正常
        mvc.perform(get("/api/v1/ops/usage")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", "1001"))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(200));
    }

    @Test
    @DisplayName("门店员工可进入门店概览并查看/推送日报")
    void staffCanViewStoreOverview() throws Exception {
        String token = tokenOf("staff01", "Staff@123");
        JsonNode me = getJson("/api/v1/auth/me", token, "1001", 200).path("data");
        String perms = me.path("permissions").toString();
        assertThat(perms).contains("store:view").contains("report:view").contains("usage:view");
        assertThat(me.path("menus").toString()).contains("overview");

        // 日报接口与推送接口都应当可用
        getJson("/api/v1/ops/report/daily", token, "1001", 200);
        mvc.perform(post("/api/v1/ops/report/daily/push")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", "1001"))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(200));
    }

    @Test
    @DisplayName("门店员工只有只读权限，开通账号被拒绝")
    void staffCannotManageAccounts() throws Exception {
        String token = tokenOf("staff01", "Staff@123");
        MvcResult result = mvc.perform(post("/api/v1/accounts")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", "1001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of(
                                "username", "13900009999",
                                "roleCode", "STAFF"))))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("平台管理员可查询商户列表，me 接口返回其权限点")
    void platformAdminAllowed() throws Exception {
        String token = tokenOf("admin", "Admin@123");

        JsonNode merchants = getJson("/api/v1/admin/merchants", token, null, 200).path("data");
        assertThat(merchants.size()).isGreaterThanOrEqualTo(2);

        JsonNode me = getJson("/api/v1/auth/me", token, null, 200).path("data");
        assertThat(me.path("user").path("userType").asText()).isEqualTo("PLATFORM");
        assertThat(me.path("permissions").toString()).contains("merchant:manage");
    }

    @Test
    @DisplayName("商户管理员的 me 只包含本门店能用的权限点，不含商户开通权限")
    void merchantMePermissions() throws Exception {
        String token = tokenOf("13900001111", "Store@123");
        JsonNode me = getJson("/api/v1/auth/me", token, "1001", 200).path("data");
        String perms = me.path("permissions").toString();
        assertThat(perms).contains("account:manage").contains("report:view");
        assertThat(perms).doesNotContain("merchant:manage");
    }

    // ==================== 单点登录 ====================

    @Test
    @DisplayName("同一账号再次登录后，旧电脑上的令牌立即失效")
    void secondLoginKicksOldToken() throws Exception {
        String oldToken = tokenOf("13900001111", "Store@123");
        String newToken = tokenOf("13900001111", "Store@123");

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + oldToken))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(401));

        getJson("/api/v1/auth/me", newToken, null, 200);
    }

    @Test
    @DisplayName("退出登录后令牌立即失效")
    void logoutInvalidatesToken() throws Exception {
        String token = tokenOf("13900001111", "Store@123");

        mvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(200));

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(401));
    }

    // ==================== 工具 ====================

    private String tokenOf(String username, String password) throws Exception {
        return postJson("/api/v1/auth/login",
                Map.of("username", username, "password", password), null, 200)
                .path("data").path("token").asText();
    }

    private JsonNode postJson(String path, Map<String, Object> body, String tenantId, int expectStatus)
            throws Exception {
        var builder = post(path).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(body));
        if (tenantId != null) {
            builder.header("X-Tenant-Id", tenantId);
        }
        MvcResult result = mvc.perform(builder).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectStatus);
        return read(result);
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

    private JsonNode read(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        if (body == null || body.isBlank()) {
            return mapper.createObjectNode();
        }
        return mapper.readTree(body);
    }

    private Map<String, Object> body(String k1, Object v1) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put(k1, v1);
        return m;
    }
}
