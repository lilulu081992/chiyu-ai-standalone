package com.chiyu;

import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.denture.DentureService;
import com.chiyu.denture.DentureService.DentureStats;
import com.chiyu.denture.DentureService.OrderView;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.DenturePreset;
import com.chiyu.domain.LabVendor;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.DentureCommands.OrderCommand;
import com.chiyu.dto.DentureCommands.OrderStatusCommand;
import com.chiyu.dto.DentureCommands.PresetCommand;
import com.chiyu.dto.DentureCommands.VendorCommand;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v31 技工加工回归测试。
 * <p>
 * 关注的是链路自洽：下单自动带出交付日、金额由服务端重算、
 * 状态只能按状态机推进、到货/试戴/完成各落各的日期、预设按门店自动初始化。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class DentureWorkflowTest {

    @Autowired private ClinicPatientService patientService;
    @Autowired private DentureService dentureService;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ClinicPatient newPatient(String name, String phone) {
        return patientService.create(new PatientCommand(null, name, phone, "男",
                LocalDate.of(1985, 7, 9), null, null, null, null, null,
                "老患者介绍", null, null, "成人", null));
    }

    private LabVendor newVendor(String name, int cycleDays) {
        return dentureService.saveVendor(null,
                new VendorCommand(name, "张经理", "13800001111", "亦庄工业区", cycleDays, null));
    }

    private OrderView order(ClinicPatient p, LabVendor v, LocalDate orderDate, LocalDate expected) {
        return dentureService.create(new OrderCommand(p.getId(), null, v.getId(), null,
                "全瓷冠", "36,37", "A2", "二氧化锆", 2, new BigDecimal("800"),
                orderDate, expected, "咬合记录已寄出"));
    }

    @Test
    @DisplayName("下单自动算金额与预计交付，单号唯一且状态从已下单开始")
    void createOrder() {
        ClinicPatient p = newPatient("技工测试甲", "13900010001");
        LabVendor v = newVendor("康泰义齿", 5);
        LocalDate today = LocalDate.now();

        OrderView o = order(p, v, today, null);
        assertThat(o.orderNo()).startsWith("JG");
        assertThat(o.status()).isEqualTo("ORDERED");
        assertThat(o.amount()).isEqualByComparingTo("1600.00");
        // 没填交付日时按加工厂周期推算，否则统计不到逾期
        assertThat(o.expectedDate()).isEqualTo(today.plusDays(5));
        assertThat(o.vendorName()).isEqualTo("康泰义齿");
        assertThat(o.patientName()).isEqualTo("技工测试甲");
    }

    @Test
    @DisplayName("状态只能按状态机推进，跳步会被拒绝")
    void statusMachine() {
        ClinicPatient p = newPatient("技工测试乙", "13900010002");
        LabVendor v = newVendor("精工齿科", 7);
        OrderView o = order(p, v, LocalDate.now(), null);

        assertThatThrownBy(() -> dentureService.changeStatus(o.id(),
                new OrderStatusCommand("COMPLETED", null, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不能直接改为");

        // 正常链路：制作中 → 质检 → 发货
        assertThat(dentureService.changeStatus(o.id(),
                new OrderStatusCommand("PROCESSING", null, null)).status()).isEqualTo("PROCESSING");
        assertThat(dentureService.changeStatus(o.id(),
                new OrderStatusCommand("QC", null, null)).status()).isEqualTo("QC");
        assertThat(dentureService.changeStatus(o.id(),
                new OrderStatusCommand("SHIPPING", null, null)).status()).isEqualTo("SHIPPING");
    }

    @Test
    @DisplayName("到货、试戴、完成分别落日期，本月完成统计同步")
    void arrivalAndComplete() {
        ClinicPatient p = newPatient("技工测试丙", "13900010003");
        LabVendor v = newVendor("天成义齿", 3);
        OrderView o = order(p, v, LocalDate.now(), null);
        for (String s : new String[]{"PROCESSING", "QC", "SHIPPING", "ARRIVED"}) {
            dentureService.changeStatus(o.id(), new OrderStatusCommand(s, null, null));
        }
        OrderView arrived = dentureService.detail(o.id());
        assertThat(arrived.receivedDate()).isEqualTo(LocalDate.now());

        DentureStats before = dentureService.stats();
        dentureService.changeStatus(o.id(), new OrderStatusCommand("TRIED", null, null));
        assertThat(dentureService.detail(o.id()).tryInDate()).isEqualTo(LocalDate.now());

        OrderView done = dentureService.changeStatus(o.id(), new OrderStatusCommand("COMPLETED", null, null));
        assertThat(done.completedDate()).isEqualTo(LocalDate.now());
        assertThat(done.amount()).isEqualByComparingTo("1600.00");
        assertThat(dentureService.stats().monthCompleted()).isEqualTo(before.monthCompleted() + 1);
        // 已完成是终态，不能再回到制作中
        assertThatThrownBy(() -> dentureService.changeStatus(o.id(),
                new OrderStatusCommand("PROCESSING", null, null)))
                .isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("预计交付早于今天即视为逾期，完成后不再计入")
    void overdue() {
        ClinicPatient p = newPatient("技工测试丁", "13900010004");
        LabVendor v = newVendor("快速义齿", 7);
        OrderView o = order(p, v, LocalDate.now().minusDays(10), LocalDate.now().minusDays(2));
        assertThat(o.overdue()).isTrue();
        assertThat(dentureService.stats().overdue()).isGreaterThanOrEqualTo(1);

        dentureService.changeStatus(o.id(), new OrderStatusCommand("CANCELLED", null, null));
        OrderView cancelled = dentureService.detail(o.id());
        assertThat(cancelled.overdue()).isFalse();
    }

    @Test
    @DisplayName("预设按门店自动初始化，内置不可删、自定义可停用、重复值被拒")
    void presets() {
        var presets = dentureService.presets();
        assertThat(presets).extracting(DenturePreset::getPresetValue).contains("全瓷冠", "A2", "制作中");
        // 重复调用不会把内置项插两遍
        assertThat(dentureService.presets()).hasSameSizeAs(presets);

        assertThatThrownBy(() -> dentureService.addPreset(new PresetCommand("PRODUCT", "全瓷冠")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已存在");

        DenturePreset custom = dentureService.addPreset(new PresetCommand("PRODUCT", "嵌体"));
        assertThat(custom.getBuiltin()).isZero();
        dentureService.disablePreset(custom.getId());
        assertThat(dentureService.presets()).extracting(DenturePreset::getPresetValue).doesNotContain("嵌体");

        DenturePreset builtin = presets.stream()
                .filter(x -> "全瓷冠".equals(x.getPresetValue())).findFirst().orElseThrow();
        assertThatThrownBy(() -> dentureService.disablePreset(builtin.getId()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("内置预设");
    }

    @Test
    @DisplayName("加工厂同门店内不可重名，停用后仍保留历史单厂名")
    void vendors() {
        newVendor("重名义齿", 7);
        assertThatThrownBy(() -> newVendor("重名义齿", 5))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已存在");

        ClinicPatient p = newPatient("技工测试戊", "13900010005");
        LabVendor v = newVendor("将停用义齿", 6);
        OrderView o = order(p, v, LocalDate.now(), null);
        dentureService.setVendorStatus(v.getId(), 0);
        assertThat(dentureService.vendors()).filteredOn(x -> x.getId().equals(v.getId()))
                .extracting(LabVendor::getStatus).containsExactly(0);
        assertThat(dentureService.detail(o.id()).vendorName()).isEqualTo("将停用义齿");
    }

    @Test
    @DisplayName("删除后列表与详情不可见")
    void softDelete() {
        ClinicPatient p = newPatient("技工测试己", "13900010006");
        LabVendor v = newVendor("删除测试义齿", 4);
        OrderView o = order(p, v, LocalDate.now(), null);
        dentureService.delete(o.id());
        assertThat(dentureService.list(p.getId(), null, null, null, null, null)).isEmpty();
        assertThatThrownBy(() -> dentureService.detail(o.id()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已删除");
    }
}
