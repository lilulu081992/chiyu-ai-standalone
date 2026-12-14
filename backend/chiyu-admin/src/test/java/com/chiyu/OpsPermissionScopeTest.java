package com.chiyu;

import com.chiyu.auth.PermissionRegistry;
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
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 平台级运维接口的作用域边界。
 * <p>
 * 守的是这样一条线：{@code recover}、{@code simulate-trip}、{@code transfer/reconcile}、
 * {@code health} 内部都是 {@code tenantMapper.selectList(null)} 遍历<b>全部门店</b>，
 * 必须只有平台管理员能调；商户管理员只保留 {@code ops:control}（本门店转移开关）。
 * <p>
 * 这组用例失败意味着"任意门店店长可以关掉全平台诊所的电话"，属于业务中断级缺陷。
 */
@SpringBootTest(properties = {"chiyu.auth.dev-header-fallback=false"})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class OpsPermissionScopeTest {

    /** 全部属于"遍历全部门店"的接口，一个都不能落到商户手里 */
    private static final List<String> PLATFORM_ONLY_OPS = List.of(
            "/api/v1/ops/recover",
            "/api/v1/ops/simulate-trip",
            "/api/v1/ops/transfer/reconcile",
            "/api/v1/ops/health"
    );

    @Autowired
    private MockMvc mvc;

    @Autowired
    private PermissionRegistry permissionRegistry;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("商户管理员调用平台级运维接口一律 403（不能关掉别人家的电话）")
    void merchantCannotRunPlatformOps() throws Exception {
        String token = tokenOf("13900001111", "Store@123");

        for (String path : PLATFORM_ONLY_OPS) {
            int status = callOps(path, token, "1001");
            assertThat(status)
                    .as("商户管理员调用 %s 应被拒绝", path)
                    .isEqualTo(403);
        }
    }

    @Test
    @DisplayName("门店员工调用平台级运维接口同样 403")
    void staffCannotRunPlatformOps() throws Exception {
        String token = tokenOf("staff01", "Staff@123");

        for (String path : PLATFORM_ONLY_OPS) {
            int status = callOps(path, token, "1001");
            assertThat(status)
                    .as("门店员工调用 %s 应被拒绝", path)
                    .isEqualTo(403);
        }
    }

    @Test
    @DisplayName("商户管理员仍保留本门店的转移开关权限，但不能跨到平台级")
    void merchantKeepsOwnStoreTransferControl() throws Exception {
        String token = tokenOf("13900001111", "Store@123");
        String perms = getJson("/api/v1/auth/me", token, "1001").path("data").path("permissions").toString();

        assertThat(perms).contains("ops:control");
        assertThat(perms).doesNotContain("ops:platform");
    }

    @Test
    @DisplayName("平台管理员持有平台级运维权限")
    void platformAdminHoldsOpsPlatform() throws Exception {
        String token = tokenOf("admin", "Admin@123");
        String perms = getJson("/api/v1/auth/me", token, null).path("data").path("permissions").toString();

        assertThat(perms).contains("ops:platform");
    }

    @Test
    @DisplayName("授权表里 ops:platform 只挂在 PLATFORM_ADMIN 上")
    void registryGrantsOpsPlatformOnlyToPlatformAdmin() {
        assertThat(permissionRegistry.permsOf("PLATFORM_ADMIN")).contains("ops:platform", "ops:control");
        assertThat(permissionRegistry.permsOf("TENANT_ADMIN")).contains("ops:control")
                .doesNotContain("ops:platform");
        assertThat(permissionRegistry.permsOf("STAFF")).doesNotContain("ops:platform");
    }

    // ==================== 工具 ====================

    /** GET 类走 get，其余走 post；返回响应码 */
    private int callOps(String path, String token, String tenantId) throws Exception {
        var builder = "/api/v1/ops/health".equals(path)
                ? get(path).header("Authorization", "Bearer " + token)
                : post(path).header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON);
        builder.header("X-Tenant-Id", tenantId);
        MvcResult result = mvc.perform(builder).andReturn();
        return result.getResponse().getStatus();
    }

    private String tokenOf(String username, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("username", username, "password", password))))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return read(result).path("data").path("token").asText();
    }

    private JsonNode getJson(String path, String token, String tenantId) throws Exception {
        var builder = get(path).header("Authorization", "Bearer " + token);
        if (tenantId != null) {
            builder.header("X-Tenant-Id", tenantId);
        }
        MvcResult result = mvc.perform(builder).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return read(result);
    }

    private JsonNode read(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        if (body == null || body.isBlank()) {
            return mapper.createObjectNode();
        }
        return mapper.readTree(body);
    }
}
