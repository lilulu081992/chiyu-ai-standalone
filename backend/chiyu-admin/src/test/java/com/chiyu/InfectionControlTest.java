package com.chiyu;

import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.DisinfectionRecord;
import com.chiyu.domain.Equipment;
import com.chiyu.domain.MedicalWasteRecord;
import com.chiyu.dto.InfectionCommands.DisinfectionCommand;
import com.chiyu.dto.InfectionCommands.EquipmentCommand;
import com.chiyu.dto.InfectionCommands.MaintenanceCommand;
import com.chiyu.dto.InfectionCommands.MonitorCommand;
import com.chiyu.dto.InfectionCommands.WasteCommand;
import com.chiyu.infection.InfectionService;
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
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v32 感控与设备回归测试。
 * <p>
 * 重点验证感控闭环：设备保修/保养提醒能算出来、消毒批次「先登记后判读」不可跳步、
 * 维修记录能自动把设备置回正常、医废按重量汇总。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class InfectionControlTest {

    @Autowired private InfectionService service;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private Equipment equipment(String name) {
        return service.createEquipment(new EquipmentCommand(name, "影像设备", "Planmeca", "ProMax",
                "SN-" + name, "一楼影像室", "王工", LocalDate.now().minusYears(1),
                LocalDate.now().plusDays(10), null));
    }

    @Test
    @DisplayName("设备登记后可查、可改状态，保修 30 天内到期会标记")
    void equipmentLifecycle() {
        Equipment e = equipment("全景机");
        var list = service.equipmentList("全景", null);
        assertThat(list).extracting(InfectionService.EquipmentView::name).contains("全景机");
        assertThat(list.get(0).warrantySoon()).isTrue();

        service.setEquipmentStatus(e.getId(), "REPAIR");
        assertThat(service.equipmentList(null, "REPAIR"))
                .extracting(InfectionService.EquipmentView::id).contains(e.getId());
        assertThat(service.stats().repairCount()).isGreaterThanOrEqualTo(1);

        service.deleteEquipment(e.getId());
        assertThat(service.equipmentList("全景", null)).isEmpty();
        assertThatThrownBy(() -> service.setEquipmentStatus(e.getId(), "NORMAL"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已删除");
    }

    @Test
    @DisplayName("维修记录把设备置为维修中，修好后自动恢复；下次保养进入提醒")
    void maintenanceFlow() {
        Equipment e = equipment("种植机");
        LocalDate today = LocalDate.now();
        service.createMaintenance(new MaintenanceCommand(e.getId(), "MAINTENANCE", today.minusDays(1),
                today.plusDays(7), new BigDecimal("300"), "厂商工程师", "更换滤芯", "OK", null));

        var view = service.equipmentList(null, null).stream()
                .filter(x -> x.id().equals(e.getId())).findFirst().orElseThrow();
        assertThat(view.nextDueDate()).isEqualTo(today.plusDays(7));
        assertThat(view.maintenanceDue()).isTrue();

        service.createMaintenance(new MaintenanceCommand(e.getId(), "REPAIR", today,
                null, new BigDecimal("1200"), "第三方", "更换电机", "NG", null));
        assertThat(service.equipmentList(null, "REPAIR"))
                .extracting(InfectionService.EquipmentView::id).contains(e.getId());
        service.createMaintenance(new MaintenanceCommand(e.getId(), "REPAIR", today,
                null, new BigDecimal("0"), "第三方", "复检通过", "OK", null));
        assertThat(service.equipmentList(null, "NORMAL"))
                .extracting(InfectionService.EquipmentView::id).contains(e.getId());
        assertThat(service.maintenanceList(e.getId())).hasSize(3);
    }

    @Test
    @DisplayName("消毒批次先待判读、判读后不可改，批次号重复被拒")
    void disinfectionFlow() {
        DisinfectionRecord r = service.createDisinfection(new DisinfectionCommand("XD-T-1", "STEAM",
                "灭菌器 1 号", LocalDateTime.now().minusHours(2), LocalDateTime.now().minusHours(1),
                new BigDecimal("134.0"), 45, 12, null, "护士甲", null, null));
        assertThat(r.getMonitorResult()).isEqualTo("PENDING");

        assertThatThrownBy(() -> service.createDisinfection(new DisinfectionCommand("XD-T-1", "STEAM",
                null, LocalDateTime.now(), null, null, null, 1, null, null, null, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已存在");
        assertThatThrownBy(() -> service.createDisinfection(new DisinfectionCommand(null, "BOIL",
                null, LocalDateTime.now(), null, null, null, 1, null, null, null, null)))
                .isInstanceOf(BizException.class);

        service.judgeMonitor(r.getId(), new MonitorCommand("FAIL", "感控员", "第 3 包化学指示卡未变色"));
        assertThat(service.disinfectionList(null, null, "FAIL", null)).hasSize(1);
        assertThatThrownBy(() -> service.judgeMonitor(r.getId(), new MonitorCommand("PASS", null, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("重复判读");
        assertThat(service.stats().monthFail()).isGreaterThanOrEqualTo(1);
        // 判读不能直接写 PENDING
        DisinfectionRecord r2 = service.createDisinfection(new DisinfectionCommand(null, "PLASMA",
                null, LocalDateTime.now(), null, null, 30, 4, null, null, null, null));
        assertThat(r2.getBatchNo()).startsWith("XD");
        assertThatThrownBy(() -> service.judgeMonitor(r2.getId(), new MonitorCommand("PENDING", null, null)))
                .isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("医废按重量汇总，类别与重量非法直接拒绝，可删除")
    void wasteFlow() {
        BigDecimal before = service.stats().monthWasteKg();
        MedicalWasteRecord w = service.createWaste(new WasteCommand(LocalDate.now(), "INFECTIOUS",
                new BigDecimal("3.25"), 4, 0, "护士乙", "市医废处置中心", "LY20261213001", "焚烧", null));
        assertThat(w.getWeightKg()).isEqualByComparingTo("3.25");
        assertThat(service.stats().monthWasteKg()).isEqualByComparingTo(before.add(new BigDecimal("3.25")));
        assertThat(service.wasteList(LocalDate.now(), LocalDate.now(), "INFECTIOUS"))
                .extracting(MedicalWasteRecord::getId).contains(w.getId());

        assertThatThrownBy(() -> service.createWaste(new WasteCommand(LocalDate.now(), "RADIO",
                BigDecimal.ONE, 1, 0, null, null, null, null, null)))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.createWaste(new WasteCommand(LocalDate.now(), "CHEMICAL",
                new BigDecimal("-1"), 1, 0, null, null, null, null, null)))
                .isInstanceOf(BizException.class);

        service.deleteWaste(w.getId());
        assertThat(service.wasteList(LocalDate.now(), LocalDate.now(), null))
                .extracting(MedicalWasteRecord::getId).doesNotContain(w.getId());
    }
}
