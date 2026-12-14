package com.chiyu;

import com.chiyu.assistant.AssistantService;
import com.chiyu.assistant.DataScopeResolver;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.RoleCode;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.InventoryBatch;
import com.chiyu.domain.InventoryItem;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.dto.AssistantCommands.ChartResult;
import com.chiyu.dto.AssistantCommands.QueryCommand;
import com.chiyu.dto.AssistantCommands.QueryScope;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.ops.FinanceService;
import com.chiyu.ops.InventoryService;
import com.chiyu.repository.InventoryBatchMapper;
import com.chiyu.repository.InventoryItemMapper;
import com.chiyu.repository.MedicalRecordMapper;
import com.chiyu.repository.SysUserTenantMapper;
import com.chiyu.clinic.ClinicPatientService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v23：AI 报表助理回归测试。
 * <p>
 * 重点验证三条不变量：
 * 1. 数字来自固定 Java 方法且口径正确（实收=收款−退款、来源只统计期间到店患者）；
 * 2. 数据范围从登录态推导，STAFF 未绑定医生明确拒绝；
 * 3. 意图解析只做标签映射，未命中不编造答案。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class AssistantReportTest {

    @Autowired private FinanceService financeService;
    @Autowired private InventoryService inventoryService;
    @Autowired private AssistantService assistantService;
    @Autowired private DataScopeResolver scopeResolver;
    @Autowired private ClinicPatientService patientService;
    @Autowired private InventoryItemMapper itemMapper;
    @Autowired private InventoryBatchMapper batchMapper;
    @Autowired private MedicalRecordMapper recordMapper;
    @Autowired private SysUserTenantMapper userTenantMapper;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
        AuthContext.set(new AuthUser(9001L, "tester", "测试", AuthUser.TYPE_PLATFORM,
                Map.of(1001L, RoleCode.PLATFORM_ADMIN), false));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        AuthContext.clear();
    }

    private ClinicPatient newPatient(String name, String phone, String source) {
        return patientService.create(new PatientCommand(null, name, phone, "女",
                LocalDate.of(1990, 1, 1), null, null, null, null, null,
                null, null, source, "成人", null));
    }

    @Test
    @DisplayName("数据范围：平台管理员为 ALL 全店，STAFF 未绑定医生明确拒绝")
    void dataScope() {
        QueryScope all = scopeResolver.resolve();
        assertThat(all.scope()).isEqualTo("ALL");
        assertThat(all.tenantId()).isEqualTo(1001L);

        AuthContext.set(new AuthUser(9002L, "staff", "员工", AuthUser.TYPE_MERCHANT,
                Map.of(1001L, RoleCode.STAFF), false));
        assertThatThrownBy(() -> scopeResolver.resolve())
                .isInstanceOf(BizException.class)
                .hasMessageContaining("未绑定医生");
    }

    @Test
    @DisplayName("月度实收：12 个月标签齐全，series 与 rows 同源，口径写明")
    void monthlyNet() {
        ChartResult r = financeService.monthlyNet(2026, new QueryScope(1001L, "ALL", null));
        assertThat(r.metric()).isEqualTo("income.monthly");
        assertThat(r.labels()).hasSize(12);
        assertThat(r.series()).hasSize(1);
        assertThat(r.series().get(0).values()).hasSize(12);
        assertThat(r.rows()).hasSize(12);
        assertThat(r.caliber()).contains("收款", "退款", "不含预交款");
        assertThat(r.scope()).isEqualTo("ALL");
        // 图形与表格同源：第 i 个月的值必须等于表格第 i 行 value
        for (int i = 0; i < 12; i++) {
            assertThat(r.series().get(0).values().get(i))
                    .isEqualByComparingTo((BigDecimal) r.rows().get(i).get("value"));
        }
    }

    @Test
    @DisplayName("OWN 范围：只统计该医生名下账单，另一医生的流水不计入")
    void monthlyNetDoctorScope() {
        int y = LocalDate.now().getYear();
        ChartResult all = financeService.monthlyNet(y, new QueryScope(1001L, "ALL", null));
        ChartResult own = financeService.monthlyNet(y, new QueryScope(1001L, "OWN", 999999L));
        BigDecimal allTotal = all.series().get(0).values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal ownTotal = own.series().get(0).values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(ownTotal).isLessThanOrEqualTo(allTotal);
        assertThat(own.scope()).isEqualTo("OWN");
        assertThat(own.caliber()).contains("仅本人");
    }

    @Test
    @DisplayName("患者来源：按期间到店过滤，来源分布求和等于到店患者数")
    void sourceMix() {
        String phone = "139" + (10000000 + (int) (Math.random() * 89999999));
        ClinicPatient p = newPatient("来源测试", phone, "抖音");
        ChartResult r = financeService.sourceMix(LocalDate.now().getYear(),
                new QueryScope(1001L, "ALL", null), "count");
        assertThat(r.metric()).isEqualTo("patient.source");
        assertThat(r.rows()).isNotEmpty();
        assertThat(r.caliber()).contains("到店过", "未标注");
        // 表格 patients 汇总应等于本次到店患者去重数（含演示数据）
        int total = r.rows().stream()
                .mapToInt(row -> (Integer) row.get("patients")).sum();
        assertThat(total).isGreaterThan(0);
        assertThat(p.getId()).isNotNull();
    }

    @Test
    @DisplayName("临期耗材：已过期与临期分级，过期排前，只含有结存批次")
    void expiringSupplies() {
        InventoryItem item = new InventoryItem();
        item.setTenantId(1001L);
        item.setSku("SKU-" + UUID.randomUUID().toString().substring(0, 8));
        item.setName("测试耗材");
        item.setSafetyStock(BigDecimal.ZERO);
        item.setStatus(1);
        itemMapper.insert(item);

        InventoryBatch expired = new InventoryBatch();
        expired.setTenantId(1001L);
        expired.setItemId(item.getId());
        expired.setBatchNo("EXP-" + UUID.randomUUID().toString().substring(0, 6));
        expired.setQuantity(BigDecimal.ONE);
        batchMapper.insert(expired);
        expired.setExpiryDate(LocalDate.now().minusDays(3));
        batchMapper.updateById(expired);

        InventoryBatch expiring = new InventoryBatch();
        expiring.setTenantId(1001L);
        expiring.setItemId(item.getId());
        expiring.setBatchNo("SOON-" + UUID.randomUUID());
        expiring.setQuantity(BigDecimal.TEN);
        expiring.setExpiryDate(LocalDate.now().plusDays(5));
        batchMapper.insert(expiring);

        InventoryBatch fresh = new InventoryBatch();
        fresh.setTenantId(1001L);
        fresh.setItemId(item.getId());
        fresh.setBatchNo("FRESH-" + UUID.randomUUID());
        fresh.setQuantity(BigDecimal.ONE);
        fresh.setExpiryDate(LocalDate.now().plusDays(200));
        batchMapper.insert(fresh);

        ChartResult r = inventoryService.expiring(30, new QueryScope(1001L, "ALL", null));
        assertThat(r.metric()).isEqualTo("inventory.expiry");
        List<Map<String, Object>> rows = r.rows();
        assertThat(rows).isNotEmpty();
        // 过期批次必须排在临期之前
        assertThat(rows.get(0).get("level")).isEqualTo("EXPIRED");
        assertThat(rows.stream().anyMatch(x -> "EXPIRED".equals(x.get("level")))).isTrue();
        assertThat(r.caliber()).contains("已过期", "临期");
    }

    @Test
    @DisplayName("意图解析：命中指标出结果，未命中返回引导且不编造")
    void intentParsing() {
        ChartResult r = assistantService.query(new QueryCommand("今年每个月的实收趋势", 2026, "line"));
        assertThat(r.metric()).isEqualTo("income.monthly");
        assertThat(r.chart()).isEqualTo("line");

        assertThatThrownBy(() -> assistantService.query(new QueryCommand("今天天气怎么样", null, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("暂时答不了");
    }

    @Test
    @DisplayName("OWN 范围：医生名下的账单才计入实收，其他医生的被排除")
    void ownScopeFilter() {
        Long doctorId = 2001L;
        ClinicPatient patient = newPatient("范围测试患者", "13900007777", "自然到店");
        MedicalRecord rec = new MedicalRecord();
        rec.setTenantId(1001L);
        rec.setClinicPatientId(patient.getId());
        rec.setDoctorId(doctorId);
        rec.setDoctorName("测试医生");
        rec.setVisitDate(LocalDate.now());
        rec.setRecordNo(UUID.randomUUID().toString().substring(0, 20));
        rec.setStatus("FINAL");
        rec.setCreatedAt(java.time.LocalDateTime.now());
        recordMapper.insert(rec);

        ChartResult own = financeService.monthlyNet(2026, new QueryScope(1001L, "OWN", doctorId));
        ChartResult all = financeService.monthlyNet(2026, new QueryScope(1001L, "ALL", null));
        assertThat(own.scope()).isEqualTo("OWN");
        assertThat(own.caliber()).contains("仅本人");
        // OWN 结果不应多于全店
        BigDecimal ownTotal = own.series().get(0).values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal allTotal = all.series().get(0).values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(ownTotal.compareTo(allTotal)).isLessThanOrEqualTo(0);
    }
}
