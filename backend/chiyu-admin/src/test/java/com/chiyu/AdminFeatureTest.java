package com.chiyu;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.appointment.AppointmentService;
import com.chiyu.auth.JwtService;
import com.chiyu.callcontrol.CallControlProvider;
import com.chiyu.callcontrol.TransferReconciler;
import com.chiyu.catalog.CatalogService;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.BookCommand;
import com.chiyu.merchant.ServiceGuard;
import com.chiyu.repository.TenantMapper;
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

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * v4 新增能力的集成验证：审计留痕、角色授权边界、菜单下发、转移对账。
 * <p>
 * 这几条都是"出错就会被客户发现"的地方：授权放开了等于提权漏洞，
 * 审计没写等于出了事查不到，菜单下发错等于客户看不到功能。
 */
@SpringBootTest(properties = {"chiyu.auth.dev-header-fallback=false"})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class AdminFeatureTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantMapper tenantMapper;

    @Autowired
    private ServiceGuard serviceGuard;

    @Autowired
    private CallControlProvider callControl;

    @Autowired
    private TransferReconciler transferReconciler;

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private CatalogService catalogService;

    @Autowired
    private JwtService jwtService;

    private final ObjectMapper mapper = new ObjectMapper();

    @AfterEach
    void restoreTenantState() {
        tenantMapper.update(null, new LambdaUpdateWrapper<Tenant>()
                .eq(Tenant::getId, 1001L)
                .set(Tenant::getTransferEnabled, 0));
    }

    // ==================== 审计 ====================

    @Test
    @DisplayName("写操作会留下审计日志，且不含任何密码字段")
    void writeOperationIsAudited() throws Exception {
        String token = adminToken();

        postJson("/api/v1/kb", token, 1001L, Map.of(
                "question", "审计测试问题" + System.nanoTime(),
                "answer", "审计测试答案",
                "keywords", "审计,测试",
                "category", "其他"));

        JsonNode logs = getJson("/api/v1/admin/audit-logs?action=KB_CREATE", token, 200)
                .path("data").path("items");
        assertThat(logs.size()).isGreaterThan(0);
        JsonNode latest = logs.get(0);
        assertThat(latest.path("action").asText()).isEqualTo("KB_CREATE");
        assertThat(latest.path("result").asText()).isEqualTo("SUCCESS");
        assertThat(latest.path("operatorName").asText()).isEqualTo("admin");
        assertThat(latest.toString()).doesNotContainIgnoringCase("password");
    }

    @Test
    @DisplayName("失败的业务操作也会留下 FAIL 记录（业务异常，不是参数校验）")
    void failedOperationIsAudited() throws Exception {
        String token = adminToken();
        String question = "重复创建测试" + System.nanoTime();
        Map<String, Object> payload = Map.of(
                "question", question,
                "answer", "第一次创建",
                "keywords", "重复")

        ;
        postJson("/api/v1/kb", token, 1001L, payload);

        // 第二次创建同一个问题：业务校验拒绝（BizException），这次方法已进入，必须留痕
        MvcResult result = mvc.perform(post("/api/v1/kb")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", "1001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(payload)))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(result).path("message").asText()).contains("已存在");

        JsonNode logs = getJson("/api/v1/admin/audit-logs?action=KB_CREATE", token, 200)
                .path("data").path("items");
        boolean hasFail = false;
        for (JsonNode log : logs) {
            if ("FAIL".equals(log.path("result").asText())
                    && log.path("errorMsg").asText().contains("已存在")) {
                hasFail = true;
            }
        }
        assertThat(hasFail).as("业务异常应留下 FAIL 审计记录").isTrue();
    }

    @Test
    @DisplayName("操作日志分页：总数、翻页不重复、越界页码回落到最后一页")
    void auditLogsArePaged() throws Exception {
        String token = adminToken();
        // 先造 3 条 KB_CREATE 日志，保证总量足够翻页（其他用例也会留痕，总量只会更多）
        for (int i = 0; i < 3; i++) {
            postJson("/api/v1/kb", token, 1001L, Map.of(
                    "question", "分页用例" + i + "-" + System.nanoTime(),
                    "answer", "分页答案",
                    "category", "其他"));
        }

        JsonNode page1 = getJson("/api/v1/admin/audit-logs?action=KB_CREATE&page=1&size=2", token, 200)
                .path("data");
        assertThat(page1.path("total").asLong()).isGreaterThanOrEqualTo(3L);
        assertThat(page1.path("size").asInt()).isEqualTo(2);
        assertThat(page1.path("page").asInt()).isEqualTo(1);
        assertThat(page1.path("pages").asInt())
                .isEqualTo((int) Math.ceil(page1.path("total").asLong() / 2.0));
        assertThat(page1.path("items").size()).isEqualTo(2);

        JsonNode page2 = getJson("/api/v1/admin/audit-logs?action=KB_CREATE&page=2&size=2", token, 200)
                .path("data");
        assertThat(page2.path("page").asInt()).isEqualTo(2);
        // 两页的第一条不能是同一条，否则翻页重复
        assertThat(page2.path("items").get(0).path("id").asLong())
                .isNotEqualTo(page1.path("items").get(0).path("id").asLong());

        // 页码越界：不能返回空列表，要回落到最后一页
        JsonNode beyond = getJson("/api/v1/admin/audit-logs?action=KB_CREATE&page=999&size=2", token, 200)
                .path("data");
        assertThat(beyond.path("page").asInt()).isEqualTo(beyond.path("pages").asInt());
        assertThat(beyond.path("items").size()).isGreaterThan(0);
    }

    @Test
    @DisplayName("批量导入知识库会拒绝不在白名单内的分类")
    void kbImportRejectsUnknownCategory() throws Exception {
        String token = adminToken();
        var items = List.of(Map.of(
                "question", "导入分类校验" + System.nanoTime(),
                "answer", "答案内容",
                "category", "随便写的分类"));
        MvcResult result = mvc.perform(post("/api/v1/kb/import")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", "1001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(items)))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode data = body(result).path("data");
        assertThat(data.path("created").asInt()).isZero();
        assertThat(data.path("skipped").asInt()).isEqualTo(1);
        assertThat(data.path("errors").toString()).contains("分类只能是");
    }

    // ==================== 角色授权边界 ====================

    @Test
    @DisplayName("平台管理员权限为内置，禁止修改（防止把唯一入口锁死）")
    void cannotModifyPlatformAdmin() throws Exception {
        String token = adminToken();
        MvcResult result = mvc.perform(put("/api/v1/admin/roles/permissions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of(
                                "roleCode", "PLATFORM_ADMIN",
                                "permCodes", List.of("merchant:view")))))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(result).path("message").asText()).contains("内置");
    }

    @Test
    @DisplayName("商户侧角色不能被授予平台专属权限（否则成了提权入口）")
    void tenantRoleCannotGetPlatformPerms() throws Exception {
        String token = adminToken();
        MvcResult result = mvc.perform(put("/api/v1/admin/roles/permissions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of(
                                "roleCode", "TENANT_ADMIN",
                                "permCodes", List.of("account:view", "merchant:manage")))))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(result).path("message").asText()).contains("平台专属权限");
    }

    @Test
    @DisplayName("商户管理员不能给自己或别人改成平台角色")
    void merchantCannotGrantRoles() throws Exception {
        String token = merchantToken();
        mvc.perform(put("/api/v1/admin/roles/permissions")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of(
                                "roleCode", "STAFF",
                                "permCodes", List.of("account:manage")))))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(403));
    }

    @Test
    @DisplayName("角色列表返回使用人数，便于判断改动影响面")
    void roleListShowsUsage() throws Exception {
        String token = adminToken();
        JsonNode roles = getJson("/api/v1/admin/roles", token, 200).path("data");
        assertThat(roles.size()).isEqualTo(3);
        JsonNode tenantAdmin = null;
        for (JsonNode role : roles) {
            if ("TENANT_ADMIN".equals(role.path("code").asText())) {
                tenantAdmin = role;
            }
        }
        assertThat(tenantAdmin).isNotNull();
        assertThat(tenantAdmin.path("userCount").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(tenantAdmin.path("builtin").asBoolean()).isFalse();
        assertThat(tenantAdmin.path("perms").toString()).contains("account:manage");
    }

    // ==================== 菜单 ====================

    @Test
    @DisplayName("登录态下发菜单：平台看到商户管理，门店员工只看到自己能用的")
    void menusFollowPermissions() throws Exception {
        JsonNode platform = getJson("/api/v1/auth/me", adminToken(), 200).path("data");
        String platformMenus = platform.path("menus").toString();
        assertThat(platformMenus).contains("merchants").contains("roles").contains("audit");

        String staffToken = login("staff01", "Staff@123");
        JsonNode staff = getJson("/api/v1/auth/me", staffToken, 200, 1001L).path("data");
        String staffMenus = staff.path("menus").toString();
        assertThat(staffMenus).contains("calls").contains("kb");
        assertThat(staffMenus).doesNotContain("merchants").doesNotContain("audit");
    }

    @Test
    @DisplayName("商户管理员看不到菜单管理（平台专属）")
    void merchantCannotSeeMenuAdmin() throws Exception {
        mvc.perform(get("/api/v1/admin/menus")
                        .header("Authorization", "Bearer " + merchantToken()))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(403));
    }

    @Test
    @DisplayName("菜单排序：调整 sort 后登录态菜单按新顺序下发")
    void menusFollowSortOrder() throws Exception {
        String token = adminToken();
        JsonNode before = getJson("/api/v1/auth/me", token, 200).path("data").path("menus");
        assertThat(before.size()).isGreaterThan(1);
        String first = before.get(0).path("code").asText();
        String second = before.get(1).path("code").asText();
        int firstSort = before.get(0).path("sort").asInt();
        int secondSort = before.get(1).path("sort").asInt();
        try {
            sortMenus(token, Map.of(first, secondSort, second, firstSort));
            JsonNode after = getJson("/api/v1/auth/me", token, 200).path("data").path("menus");
            assertThat(after.get(0).path("code").asText()).isEqualTo(second);
        } finally {
            sortMenus(token, Map.of(first, firstSort, second, secondSort));
        }
    }

    @Test
    @DisplayName("隐藏按钮：权限点不再随登录态下发，但菜单管理里仍可见并能恢复")
    void hiddenActionPermissionIsRecoverable() throws Exception {
        String token = adminToken();
        String code = "clinic:record:manage";
        try {
            setPermissionStatus(token, code, 0);
            JsonNode me = getJson("/api/v1/auth/me", token, 200).path("data");
            assertThat(me.path("permissions").toString()).doesNotContain(code);
            // 隐藏后仍出现在菜单管理列表，否则无法点"显示"恢复
            assertThat(getJson("/api/v1/admin/menus", token, 200).path("data").toString()).contains(code);
        } finally {
            setPermissionStatus(token, code, 1);
        }
        assertThat(getJson("/api/v1/auth/me", token, 200).path("data")
                .path("permissions").toString()).contains(code);
    }

    @Test
    @DisplayName("隐藏菜单：侧边栏菜单不再下发，菜单管理中仍可见并能恢复")
    void hiddenMenuIsRecoverable() throws Exception {
        String token = adminToken();
        String code = "ops:inventory:view";
        try {
            setPermissionStatus(token, code, 0);
            JsonNode me = getJson("/api/v1/auth/me", token, 200).path("data");
            assertThat(me.path("menus").toString()).doesNotContain("inventory");
        } finally {
            setPermissionStatus(token, code, 1);
        }
        assertThat(getJson("/api/v1/auth/me", token, 200).path("data")
                .path("menus").toString()).contains("inventory");
    }

    // ==================== 使用反馈 ====================

    @Test
    @DisplayName("商户提交反馈，平台回复后商户能看到回复")
    void feedbackSubmitAndReply() throws Exception {
        String merchant = merchantToken();
        String admin = adminToken();
        String content = "反馈测试：" + System.currentTimeMillis() + " 希望支持批量导出";
        postJson("/api/v1/admin/feedback", merchant, 1001L, Map.of(
                "category", "功能建议", "content", content, "contact", "13900001234"));

        JsonNode platformList = getJson("/api/v1/admin/feedback?limit=500", admin, 200).path("data");
        JsonNode target = null;
        for (JsonNode f : platformList) {
            if (content.equals(f.path("content").asText())) {
                target = f;
            }
        }
        assertThat(target).isNotNull();
        assertThat(target.path("tenantName").asText()).isEqualTo("齿语口腔（国贸店）");
        assertThat(target.path("status").asText()).isEqualTo("PENDING");
        long id = target.path("id").asLong();

        putJson("/api/v1/admin/feedback/" + id + "/reply", admin, null,
                Map.of("reply", "已记录，下个版本支持导出"), 200);

        JsonNode merchantList = getJson("/api/v1/admin/feedback?limit=500", merchant, 200, 1001L).path("data");
        JsonNode mine = null;
        for (JsonNode f : merchantList) {
            if (id == f.path("id").asLong()) {
                mine = f;
            }
        }
        assertThat(mine).isNotNull();
        assertThat(mine.path("status").asText()).isEqualTo("REPLIED");
        assertThat(mine.path("reply").asText()).contains("下个版本支持导出");
        assertThat(mine.path("repliedBy").asText()).isNotBlank();
    }

    @Test
    @DisplayName("反馈按门店隔离：切换门店看不到别家的反馈")
    void feedbackIsTenantIsolated() throws Exception {
        String merchant = merchantToken();
        String content = "隔离测试：" + System.currentTimeMillis();
        postJson("/api/v1/admin/feedback", merchant, 1001L,
                Map.of("category", "其他", "content", content));

        JsonNode otherStore = getJson("/api/v1/admin/feedback?limit=500", merchant, 200, 1002L).path("data");
        assertThat(otherStore.toString()).doesNotContain(content);
    }

    @Test
    @DisplayName("反馈回复是平台专属：商户调用被拒绝")
    void merchantCannotReplyFeedback() throws Exception {
        putJson("/api/v1/admin/feedback/1/reply", merchantToken(), 1001L,
                Map.of("reply", "越权回复"), 403);
    }

    // ==================== 呼叫转移对账 ====================

    @Test
    @DisplayName("数据库说已关闭、网关仍在转移 → 对账强制关闭，把电话还给门店")
    void reconcileForceDisablesWhenDbSaysOff() {
        // 让网关侧处于"已开启"
        callControl.enableTransfer(1001L, "010-88880001", "400-100-0001");
        tenantMapper.update(null, new LambdaUpdateWrapper<Tenant>()
                .eq(Tenant::getId, 1001L)
                .set(Tenant::getTransferEnabled, 0));

        TransferReconciler.ReconcileResult result = transferReconciler.reconcile(1001L);

        assertThat(result.action()).isEqualTo("FORCE_DISABLE");
        assertThat(result.message()).isNotBlank();
        assertThat(callControl.queryState(1001L))
                .isEqualTo(CallControlProvider.TransferState.DISABLED);
    }

    @Test
    @DisplayName("两边一致时对账不做任何改动")
    void reconcileNoopWhenConsistent() {
        callControl.disableTransfer(1001L);
        tenantMapper.update(null, new LambdaUpdateWrapper<Tenant>()
                .eq(Tenant::getId, 1001L)
                .set(Tenant::getTransferEnabled, 0));

        TransferReconciler.ReconcileResult result = transferReconciler.reconcile(1001L);

        assertThat(result.action()).isEqualTo("NONE");
        assertThat(result.fixed()).isFalse();
    }

    // ==================== 认证边界与工作台看板 ====================

    @Test
    @DisplayName("患者令牌不能访问员工侧接口")
    void patientTokenCannotAccessStaffApi() throws Exception {
        // 分开部署后患者令牌由 chiyu-patient 签发；即便被带到管理端，也必须被拒绝
        String patientToken = jwtService.issue(8888L, "wx-patient", "PATIENT");
        mvc.perform(get("/api/v1/appointments")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(401));
    }

    @Test
    @DisplayName("员工看板返回医生与项目名称")
    @org.springframework.transaction.annotation.Transactional
    void staffBoardCarriesNames() throws Exception {
        Slot slot = firstFreeSlot();
        TenantContext.set(1001L);
        try {
            appointmentService.book(new BookCommand(System.nanoTime(), 3001L, 2001L,
                    slot.date(), slot.time(), "看板患者", "13600004444"));
        } finally {
            TenantContext.clear();
        }

        String staffToken = login("staff01", "Staff@123");
        MvcResult result = mvc.perform(get("/api/v1/appointments/board?date=" + slot.date())
                        .header("Authorization", "Bearer " + staffToken)
                        .header("X-Tenant-Id", "1001"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);

        JsonNode rows = body(result).path("data");
        JsonNode target = null;
        for (JsonNode row : rows) {
            if ("看板患者".equals(row.path("patientName").asText())) {
                target = row;
                break;
            }
        }
        assertThat(target).isNotNull();
        assertThat(target.path("doctorName").asText()).isEqualTo("李主任");
        assertThat(target.path("serviceName").asText()).isNotBlank();
        assertThat(target.path("appointDate").asText()).isEqualTo(slot.date().toString());
        assertThat(target.path("appointTime").asText()).isEqualTo(slot.time());
    }

    // ==================== 工具 ====================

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

    private record Slot(LocalDate date, String time) {
    }

    private String adminToken() throws Exception {
        return login("admin", "Admin@123");
    }

    /** 批量排序：把编码 → 新排序值提交给菜单管理接口 */
    private void sortMenus(String token, Map<String, Integer> sorts) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        sorts.forEach((code, sort) -> items.add(Map.of("code", code, "sort", sort)));
        mvc.perform(put("/api/v1/admin/menus/sort")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(items)))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(200));
    }

    /** 切换某个权限点的显示 / 隐藏，测试结束后由调用方恢复 */
    private void setPermissionStatus(String token, String code, int status) throws Exception {
        JsonNode list = getJson("/api/v1/admin/menus", token, 200).path("data");
        JsonNode target = null;
        for (JsonNode p : list) {
            if (code.equals(p.path("code").asText())) {
                target = p;
                break;
            }
        }
        assertThat(target).isNotNull();
        Map<String, Object> payload = new java.util.HashMap<>();
        payload.put("code", code);
        payload.put("name", target.path("name").asText());
        payload.put("type", target.path("type").asText());
        payload.put("path", target.path("path").asText(null));
        payload.put("sort", target.path("sort").asInt());
        payload.put("status", status);
        mvc.perform(post("/api/v1/admin/menus")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(payload)))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(200));
    }

    @Test
    @DisplayName("门店管理：平台可跨商户查看、更新，号码缺失时拒绝")
    void storeAdminCanListAndUpdate() throws Exception {
        String token = adminToken();
        JsonNode list = getJson("/api/v1/admin/stores", token, 200).path("data");
        assertThat(list.size()).isGreaterThanOrEqualTo(3);
        JsonNode target = null;
        for (JsonNode node : list) {
            if (node.path("id").asLong() == 1001L) {
                target = node;
                break;
            }
        }
        assertThat(target).isNotNull();
        assertThat(target.path("merchantName").asText()).contains("齿语");

        Tenant original = tenantMapper.selectById(1001L);
        try {
            Map<String, Object> payload = new java.util.HashMap<>();
            payload.put("name", original.getName());
            payload.put("publicPhone", original.getPublicPhone());
            payload.put("transferNumber", original.getTransferNumber());
            payload.put("contactName", original.getContactName());
            payload.put("contactPhone", original.getContactPhone());
            payload.put("businessHours", original.getBusinessHours());
            payload.put("address", original.getAddress());
            payload.put("parking", "测试停车说明");
            payload.put("monthlyFee", original.getMonthlyFee());

            MvcResult updated = mvc.perform(post("/api/v1/admin/stores/1001")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(mapper.writeValueAsBytes(payload)))
                    .andReturn();
            assertThat(updated.getResponse().getStatus()).isEqualTo(200);
            assertThat(tenantMapper.selectById(1001L).getParking()).isEqualTo("测试停车说明");

            // 公布号码必填：清空后应返回 400，且不写入
            payload.put("publicPhone", "");
            MvcResult invalid = mvc.perform(post("/api/v1/admin/stores/1001")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(mapper.writeValueAsBytes(payload)))
                    .andReturn();
            assertThat(invalid.getResponse().getStatus()).isEqualTo(400);

            // 停用门店时呼叫转移必须回落
            MvcResult disabled = mvc.perform(post("/api/v1/admin/stores/1001/status")
                            .header("Authorization", "Bearer " + token)
                            .param("status", "0"))
                    .andReturn();
            assertThat(disabled.getResponse().getStatus()).isEqualTo(200);
            Tenant stored = tenantMapper.selectById(1001L);
            assertThat(stored.getStatus()).isEqualTo(0);
            assertThat(stored.getTransferEnabled()).isEqualTo(0);
        } finally {
            tenantMapper.update(null, new LambdaUpdateWrapper<Tenant>()
                    .eq(Tenant::getId, 1001L)
                    .set(Tenant::getParking, original.getParking())
                    .set(Tenant::getStatus, original.getStatus())
                    .set(Tenant::getTransferEnabled, 0));
        }
    }

    @Test
    @DisplayName("门店管理为平台专属：商户账号不可访问，菜单不下发")
    void storeAdminIsPlatformOnly() throws Exception {
        String merchant = merchantToken();
        mvc.perform(get("/api/v1/admin/stores")
                        .header("Authorization", "Bearer " + merchant)
                        .header("X-Tenant-Id", "1001"))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(403));

        String adminMenus = getJson("/api/v1/auth/me", adminToken(), 200)
                .path("data").path("menus").toString();
        assertThat(adminMenus).contains("\"stores\"");

        String merchantMenus = getJson("/api/v1/auth/me", merchant, 200, 1001L)
                .path("data").path("menus").toString();
        assertThat(merchantMenus).doesNotContain("\"stores\"");
    }

    @Test
    @DisplayName("营销活动：租户可创建代金券/积分活动，并同步到患者端数据源")
    void marketingCampaignCreateAndStats() throws Exception {
        String token = merchantToken();
        String title = "测试营销活动" + System.nanoTime();
        JsonNode created = postJsonFor("/api/v1/admin/marketing/campaigns", token, 1001L,
                marketingPayload(title, "COUPON", 50), 200).path("data");

        long id = created.path("id").asLong();
        assertThat(id).isPositive();
        assertThat(created.path("rewardUnit").asText()).isEqualTo("元");
        assertThat(created.path("claimedCount").asInt()).isZero();
        assertThat(created.path("statusText").asText()).isEqualTo("进行中");

        JsonNode list = getJson("/api/v1/admin/marketing/campaigns", token, 200, 1001L).path("data");
        assertThat(list.toString()).contains(title);

        JsonNode stats = getJson("/api/v1/admin/marketing/campaigns/stats", token, 200, 1001L)
                .path("data");
        assertThat(stats.path("campaignCount").asInt()).isGreaterThanOrEqualTo(3);
        assertThat(stats.path("activeCount").asInt()).isGreaterThanOrEqualTo(2);
        assertThat(stats.path("claimedTotal").asInt()).isGreaterThanOrEqualTo(484);

        JsonNode updated = postJsonFor("/api/v1/admin/marketing/campaigns/" + id,
                token, 1001L, marketingPayload(title + "-改", "COUPON", 50), 200).path("data");
        assertThat(updated.path("title").asText()).endsWith("-改");

        JsonNode offline = postJsonFor("/api/v1/admin/marketing/campaigns/" + id + "/status?status=0",
                token, 1001L, Map.of(), 200).path("data");
        assertThat(offline.path("status").asInt()).isZero();
        assertThat(offline.path("statusText").asText()).isEqualTo("已下线");
    }

    @Test
    @DisplayName("营销活动按门店隔离：望京店看不到国贸店的活动")
    void marketingCampaignIsTenantScoped() throws Exception {
        String token = merchantToken();
        String title = "国贸专属活动" + System.nanoTime();
        JsonNode created = postJsonFor("/api/v1/admin/marketing/campaigns", token, 1001L,
                marketingPayload(title, "POINTS", 100), 200).path("data");
        long id = created.path("id").asLong();

        String otherStore = getJson("/api/v1/admin/marketing/campaigns", token, 200, 1002L)
                .path("data").toString();
        assertThat(otherStore).doesNotContain(title);

        JsonNode cross = postJsonFor("/api/v1/admin/marketing/campaigns/" + id, token, 1002L,
                marketingPayload(title, "POINTS", 100), 400);
        assertThat(cross.path("code").asInt()).isEqualTo(404);
        assertThat(cross.path("message").asText()).contains("活动不存在");
    }

    @Test
    @DisplayName("员工只能查看营销活动，不能新建或编辑")
    void staffCanViewMarketingButCannotManage() throws Exception {
        String staff = login("staff01", "Staff@123");
        assertThat(getJson("/api/v1/admin/marketing/campaigns", staff, 200, 1001L)
                .path("data").isArray()).isTrue();

        JsonNode denied = postJsonFor("/api/v1/admin/marketing/campaigns", staff, 1001L,
                marketingPayload("员工越权活动", "COUPON", 50), 403);
        assertThat(denied).isNotNull();
    }

    private Map<String, Object> marketingPayload(String title, String rewardType, int value) {
        String start = LocalDate.now().minusDays(1) + "T00:00:00";
        String end = LocalDate.now().plusDays(30) + "T23:59:59";
        return Map.ofEntries(
                Map.entry("title", title),
                Map.entry("subtitle", "测试副标题"),
                Map.entry("description", "测试活动说明"),
                Map.entry("rewardType", rewardType),
                Map.entry("rewardName", rewardType.equals("COUPON") ? value + " 元代金券" : value + " 积分"),
                Map.entry("rewardValue", value),
                Map.entry("rewardThreshold", "测试使用门槛"),
                Map.entry("totalStock", 20),
                Map.entry("startAt", start),
                Map.entry("endAt", end),
                Map.entry("status", 1));
    }



    @Test
    @DisplayName("平台按门店调整套餐：菜单、接口和 AI 接听同时生效，且不影响同商户其他门店")
    void subscriptionControlsStoreModules() throws Exception {
        String platform = adminToken();
        String merchant = merchantToken();
        try {
            JsonNode subs = getJson("/api/v1/admin/merchants/7001/subscriptions",
                    platform, 200, 1001L).path("data");
            assertThat(subs.path("stores").size()).isEqualTo(2);
            assertThat(subs.path("skus").toString()).contains("GROWTH_AI").contains("AI_PHONE");
            assertThat(subs.path("stores").toString()).contains("ai_inbound");

            // 只把国贸店降为基础版：营销、小程序与 AI 全部关闭
            JsonNode saved = postJsonFor("/api/v1/admin/merchants/7001/subscriptions",
                    platform, 1001L, storeSubscriptionPayload("FREE", 1001L), 200).path("data");
            assertThat(saved.path("stores").toString()).contains("FREE");

            JsonNode me = getJson("/api/v1/auth/me", merchant, 200, 1001L).path("data");
            String perms = me.path("permissions").toString();
            assertThat(perms).contains("kb:view").contains("clinic:patient:view");
            assertThat(perms).doesNotContain("marketing:view").doesNotContain("miniapp:view");
            assertThat(me.path("menus").toString()).doesNotContain("\"marketing\"");

            getJson("/api/v1/admin/marketing/campaigns", merchant, 403, 1001L);

            ServiceGuard.ServiceState state = serviceGuard.state(1001L);
            assertThat(state.status()).isEqualTo(ServiceGuard.Status.AI_DISABLED);
            assertThat(state.usable()).isFalse();

            // 同商户的望京店仍保留增长 + AI 电话
            ServiceGuard.ServiceState other = serviceGuard.state(1002L);
            assertThat(other.usable()).isTrue();
            assertThat(other.status()).isEqualTo(ServiceGuard.Status.VALID);
        } finally {
            postJsonFor("/api/v1/admin/merchants/7001/subscriptions", platform, 1001L,
                    storeSubscriptionPayload("GROWTH_AI", 1001L), 200);
        }
    }

    @Test
    @DisplayName("生成门店小程序码前必须配置微信小程序凭证")
    void miniAppCodeRequiresWechatConfig() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/admin/stores/1001/miniapp-code")
                        .header("Authorization", "Bearer " + adminToken()))
                .andReturn();
        assertThat(result.getResponse().getStatus())
                .as(result.getResponse().getContentAsString())
                .isEqualTo(400);
        assertThat(body(result).path("code").asInt()).isEqualTo(50001);
        assertThat(body(result).path("message").asText()).contains("CHIYU_MINIAPP_APP_ID");
    }

    @Test
    @DisplayName("小程序设置按门店订阅开放：增长包可见，降级为基础版后菜单与接口都关闭")
    void miniAppSettingsFollowsSubscription() throws Exception {
        String platform = adminToken();
        String merchant = merchantToken();
        try {
            JsonNode settings = getJson("/api/v1/admin/miniapp/settings", merchant, 200, 1001L).path("data");
            assertThat(settings.path("storeId").asLong()).isEqualTo(1001L);
            assertThat(settings.path("miniappEnabled").asBoolean()).isTrue();
            assertThat(settings.path("marketingEnabled").asBoolean()).isTrue();
            assertThat(settings.path("aiPhoneEnabled").asBoolean()).isTrue();
            assertThat(settings.path("entryPage").asText()).isEqualTo("pages/home/index");
            assertThat(settings.path("scene").asText()).isEqualTo("storeId=1001");

            postJsonFor("/api/v1/admin/merchants/7001/subscriptions", platform, 1001L,
                    storeSubscriptionPayload("FREE", 1001L), 200);
            getJson("/api/v1/admin/miniapp/settings", merchant, 403, 1001L);
            assertThat(getJson("/api/v1/auth/me", merchant, 200, 1001L).path("data")
                    .path("permissions").toString()).doesNotContain("miniapp:view");
        } finally {
            postJsonFor("/api/v1/admin/merchants/7001/subscriptions", platform, 1001L,
                    storeSubscriptionPayload("GROWTH_AI", 1001L), 200);
        }
    }

    private Map<String, Object> storeSubscriptionPayload(String sku, Long tenantId) {
        return Map.of("skuCode", sku,
                "tenantIds", List.of(tenantId),
                "serviceStart", "2026-01-01",
                "serviceEnd", "2027-06-30",
                "autoRenew", true);
    }

    private String merchantToken() throws Exception {
        return login("13900001111", "Store@123");
    }

    private JsonNode postJsonFor(String path, String token, Long tenantId,
                                 Map<String, Object> payload, int expectStatus) throws Exception {
        MvcResult result = mvc.perform(post(path)
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", String.valueOf(tenantId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(payload)))
                .andReturn();
        assertThat(result.getResponse().getStatus())
                .as(result.getResponse().getContentAsString())
                .isEqualTo(expectStatus);
        return body(result);
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("username", username, "password", password))))
                .andReturn();
        return body(result).path("data").path("token").asText();
    }

    private void postJson(String path, String token, Long tenantId, Map<String, Object> payload)
            throws Exception {
        mvc.perform(post(path)
                        .header("Authorization", "Bearer " + token)
                        .header("X-Tenant-Id", String.valueOf(tenantId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(payload)))
                .andExpect(r -> assertThat(r.getResponse().getStatus()).isEqualTo(200));
    }

    /** PUT JSON：tenantId 为空时不带门店头，模拟平台跨门店操作 */
    private JsonNode putJson(String path, String token, Long tenantId,
                             Map<String, Object> payload, int expectStatus) throws Exception {
        var request = put(path).header("Authorization", "Bearer " + token);
        if (tenantId != null) {
            request = request.header("X-Tenant-Id", String.valueOf(tenantId));
        }
        MvcResult result = mvc.perform(request
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(payload)))
                .andReturn();
        assertThat(result.getResponse().getStatus())
                .as(result.getResponse().getContentAsString())
                .isEqualTo(expectStatus);
        return body(result);
    }

    private JsonNode getJson(String path, String token, int expectStatus) throws Exception {
        MvcResult result = mvc.perform(get(path).header("Authorization", "Bearer " + token)).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectStatus);
        return body(result);
    }

    private JsonNode getJson(String path, String token, int expectStatus, Long tenantId) throws Exception {
        MvcResult result = mvc.perform(get(path)
                .header("Authorization", "Bearer " + token)
                .header("X-Tenant-Id", String.valueOf(tenantId))).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expectStatus);
        return body(result);
    }

    private JsonNode body(MvcResult result) throws Exception {
        String json = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.isBlank() ? mapper.createObjectNode() : mapper.readTree(json);
    }
}
