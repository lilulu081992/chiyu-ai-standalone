package com.chiyu;

import com.chiyu.clinic.BillingService;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.MedicalRecordService;
import com.chiyu.clinic.WorkbenchService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.AccountTxn;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.AppointmentLog;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.FollowUpRule;
import com.chiyu.domain.FollowUpTask;
import com.chiyu.domain.InventoryBatch;
import com.chiyu.dto.ClinicCommands.BillCommand;
import com.chiyu.dto.ClinicCommands.BillItemCommand;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.RecordCommand;
import com.chiyu.dto.ClinicCommands.RecordItemCommand;
import com.chiyu.dto.ClinicCommands.VisitCommand;
import com.chiyu.dto.OpsCommands.AdjustCommand;
import com.chiyu.dto.OpsCommands.AppointmentCommand;
import com.chiyu.dto.OpsCommands.BalancePayCommand;
import com.chiyu.dto.OpsCommands.InboundCommand;
import com.chiyu.dto.OpsCommands.ItemCommand;
import com.chiyu.dto.OpsCommands.RechargeCommand;
import com.chiyu.dto.OpsCommands.RescheduleCommand;
import com.chiyu.dto.OpsCommands.RuleCommand;
import com.chiyu.dto.OpsCommands.ShiftCommand;
import com.chiyu.ops.FinanceService;
import com.chiyu.ops.FollowUpService;
import com.chiyu.ops.InventoryService;
import com.chiyu.ops.ScheduleService;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v7 门诊运营增强测试：排班与改约、回访与弹屏、预交款与报表、库房 FIFO 与预警。
 * <p>
 * 重点验证四条会出生产事故的边界：号源冲突、改约不丢历史、余额不被重复花、库存不超发。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class OpsFlowTest {

    @Autowired private ScheduleService scheduleService;
    @Autowired private FollowUpService followUpService;
    @Autowired private FinanceService financeService;
    @Autowired private InventoryService inventoryService;
    @Autowired private ClinicPatientService patientService;
    @Autowired private MedicalRecordService recordService;
    @Autowired private WorkbenchService workbenchService;
    @Autowired private BillingService billingService;

    /** 固定取下一个工作日：演示医生只在工作日出诊，避免周末跑测试时日历为空。 */
    private final LocalDate scheduleTestDate = nextWeekday();

    private static LocalDate nextWeekday() {
        LocalDate d = LocalDate.now().plusDays(1);
        while (d.getDayOfWeek().getValue() > 5) {
            d = d.plusDays(1);
        }
        return d;
    }

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ClinicPatient patient(String name, String phone) {
        return patientService.create(new PatientCommand(null, name, phone, "女",
                LocalDate.of(1990, 1, 1), "110101199003072316", "朝阳区测试路 1 号",
                "青霉素过敏", null, null, "朋友介绍", null, "成人", "v7 测试", null));
    }

    private void shift(Long doctorId, String time) {
        scheduleService.saveShift(new ShiftCommand(doctorId, null, scheduleTestDate,
                time, null, 30, "NORMAL", null));
    }

    @Test
    @DisplayName("排班：停诊与号源冲突都被拒绝，日历标出占用")
    void scheduleConflictGuard() {
        shift(3001L, "09:00");
        shift(3001L, "10:00");
        ClinicPatient p = patient("排班患者", "13800138021");
        Appointment booked = scheduleService.create(new AppointmentCommand(3001L, p.getName(),
                p.getPhone(), scheduleTestDate, "09:00", "树脂充填", "PHONE", null));
        assertThat(booked.getStatus()).isEqualTo("CONFIRMED");

        assertThatThrownBy(() -> scheduleService.create(new AppointmentCommand(3001L, p.getName(),
                p.getPhone(), booked.getAppointDate(), "09:00", "树脂充填", "PHONE", null)))
                .isInstanceOf(BizException.class).hasMessageContaining("已被预约");

        assertThatThrownBy(() -> scheduleService.saveShift(new ShiftCommand(3001L, null,
                booked.getAppointDate(), "09:00", null, 30, "OFF", "临时停诊")))
                .isInstanceOf(BizException.class).hasMessageContaining("请先改约");

        List<Map<String, Object>> calendar = scheduleService.calendar(booked.getAppointDate(), 3001L);
        assertThat(calendar).hasSize(1);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> slots = (List<Map<String, Object>>) calendar.get(0).get("slots");
        assertThat(slots).filteredOn(s -> "09:00".equals(s.get("time")))
                .singleElement().extracting(s -> s.get("status")).isEqualTo("BOOKED");
    }

    @Test
    @DisplayName("改约：原单置 RESCHEDULED，新单落库，轨迹完整")
    void rescheduleKeepsHistory() {
        shift(3001L, "09:00");
        shift(3001L, "10:00");
        ClinicPatient p = patient("改约患者", "13800138022");
        Appointment original = scheduleService.create(new AppointmentCommand(3001L, p.getName(),
                p.getPhone(), scheduleTestDate, "09:00", "种植", "PHONE", null));

        Appointment next = scheduleService.reschedule(original.getId(),
                new RescheduleCommand(original.getAppointDate(), "10:00", "患者临时有事"));

        assertThat(next.getId()).isNotEqualTo(original.getId());
        assertThat(next.getStatus()).isEqualTo("CONFIRMED");
        assertThat(next.getAppointTime()).isEqualTo("10:00");
        // 项目名称是快照，改约后新单必须继承，否则列表项目列会变空
        assertThat(next.getServiceName()).isEqualTo("种植");
        assertThat(scheduleService.list(null, null, "ALL", 3001L))
                .extracting(Appointment::getId).contains(original.getId(), next.getId());
        // 默认列表排除已取消/已改约的历史单
        assertThat(scheduleService.list(null, null, null, 3001L))
                .extracting(Appointment::getId).contains(next.getId()).doesNotContain(original.getId());
        List<AppointmentLog> logs = scheduleService.logs(original.getId());
        assertThat(logs).extracting(AppointmentLog::getAction).contains("CREATE", "RESCHEDULE");

        assertThatThrownBy(() -> scheduleService.reschedule(original.getId(),
                new RescheduleCommand(original.getAppointDate(), "09:00", "重复改")))
                .isInstanceOf(BizException.class).hasMessageContaining("只有已确认");
    }

    @Test
    @DisplayName("回访：规则按项目生成且幂等，完成后进入待办之外")
    void followUpRuleAndCompletion() {
        FollowUpRule rule = followUpService.saveRule(new RuleCommand(null, "种植", 0,
                "AI_CALL", "术后当天回访", 1));
        ClinicPatient p = patient("回访患者", "13800138023");
        ClinicVisit visit = workbenchService.checkIn(new VisitCommand(p.getId(), null,
                LocalDate.now(), null, "王医生", "1 诊室", "种植一期"));
        recordService.create(new RecordCommand(p.getId(), visit.getId(), LocalDate.now(), null,
                "王医生", "缺牙修复", null, null, null, "种植一期", null,
                List.of(new RecordItemCommand(null, "种植体", BigDecimal.ONE, new BigDecimal("3000"), null))));

        List<FollowUpTask> first = followUpService.generate(visit.getId());
        List<FollowUpTask> second = followUpService.generate(visit.getId());
        assertThat(first).hasSize(1);
        assertThat(second).isEmpty();
        assertThat(first.get(0).getDueDate()).isEqualTo(visit.getVisitDate());
        assertThat(first.get(0).getChannel()).isEqualTo("AI_CALL");
        assertThat(followUpService.aiQueue()).extracting(FollowUpTask::getId).contains(first.get(0).getId());

        assertThat(followUpService.complete(first.get(0).getId(),
                new com.chiyu.dto.OpsCommands.CompleteFollowUpCommand("患者无不适", null)).getStatus())
                .isEqualTo("DONE");
        assertThat(followUpService.aiQueue()).extracting(FollowUpTask::getId)
                .doesNotContain(first.get(0).getId());
        assertThat(followUpService.rules()).extracting(FollowUpRule::getId).contains(rule.getId());
    }

    @Test
    @DisplayName("来电弹屏：按掩码识别患者并聚合账单与待回访")
    void popupAggregatesContext() {
        ClinicPatient p = patient("弹屏患者", "13800138024");
        followUpService.create(new com.chiyu.dto.OpsCommands.FollowUpCommand(p.getId(), "复诊提醒",
                LocalDate.now(), "RECALL", "PHONE", null, null));
        Map<String, Object> popup = followUpService.popup("138****8024");
        assertThat(popup.get("found")).isEqualTo(true);
        @SuppressWarnings("unchecked")
        Map<String, Object> profile = (Map<String, Object>) popup.get("patient");
        assertThat(profile.get("name")).isEqualTo("弹屏患者");
        assertThat((List<?>) popup.get("tasks")).hasSize(1);
        assertThat(popup.get("outstanding")).isEqualTo(BigDecimal.ZERO);

        assertThat(followUpService.popup("19900001111").get("found")).isEqualTo(false);
    }

    @Test
    @DisplayName("预交款：充值后余额支付，超额支付被拒且余额不变")
    void prepaidBalanceGuard() {
        ClinicPatient p = patient("预交患者", "13800138025");
        AccountTxn recharge = financeService.recharge(p.getId(),
                new RechargeCommand(new BigDecimal("500"), "WECHAT", "演示充值"));
        assertThat(recharge.getBalanceAfter()).isEqualByComparingTo("500");

        var bill = billingService.createManual(new BillCommand(p.getId(), null, BigDecimal.ZERO, null,
                List.of(new BillItemCommand("树脂充填", BigDecimal.ONE, new BigDecimal("300")))));
        AccountTxn paid = financeService.payByBalance(p.getId(),
                new BalancePayCommand(bill.bill().getId(), new BigDecimal("300"), "余额支付"));
        assertThat(paid.getBalanceAfter()).isEqualByComparingTo("200");
        assertThat(billingService.detail(bill.bill().getId()).bill().getStatus()).isEqualTo("PAID");

        assertThatThrownBy(() -> financeService.payByBalance(p.getId(),
                new BalancePayCommand(bill.bill().getId(), new BigDecimal("201"), "超额")))
                .isInstanceOf(BizException.class).hasMessageContaining("余额不足");
        assertThat(((java.math.BigDecimal) financeService.account(p.getId()).get("balance")))
                .isEqualByComparingTo("200");
    }

    @Test
    @DisplayName("报表：日结与经营概览可聚合，欠费口径一致")
    void financeReports() {
        ClinicPatient p = patient("报表患者", "13800138026");
        var bill = billingService.createManual(new BillCommand(p.getId(), null, BigDecimal.ZERO, null,
                List.of(new BillItemCommand("检查费", BigDecimal.ONE, new BigDecimal("150")))));
        billingService.pay(bill.bill().getId(),
                new com.chiyu.dto.ClinicCommands.PayCommand(new BigDecimal("100"), "CASH", null, null));

        Map<String, Object> daily = financeService.daily(LocalDate.now());
        assertThat(daily).containsKeys("income", "refund", "net", "outstanding", "methods");
        assertThat(((BigDecimal) daily.get("income")).signum()).isGreaterThan(0);
        Map<String, Object> overview = financeService.overview(LocalDate.now().minusDays(1), LocalDate.now());
        assertThat(overview).containsKeys("billCount", "net", "doctorPerformance", "itemMix", "sourceCounts");
        Map<String, Object> outstanding = financeService.outstanding();
        assertThat(((BigDecimal) outstanding.get("total")).signum()).isGreaterThan(0);
    }

    @Test
    @DisplayName("库房：按效期 FIFO 领用，超领与盘点差额都留痕")
    void inventoryFifoAndAlerts() {
        inventoryService.saveItem(new ItemCommand(null, "TEST-COMPOSITE", "测试树脂", "充填",
                "A2", "支", new BigDecimal("5"), 1));
        var item = inventoryService.items().stream()
                .filter(row -> "TEST-COMPOSITE".equals(
                        ((com.chiyu.domain.InventoryItem) row.get("item")).getSku()))
                .findFirst().orElseThrow();
        Long itemId = ((com.chiyu.domain.InventoryItem) item.get("item")).getId();

        InventoryBatch near = inventoryService.inbound(new InboundCommand(itemId, "B-NEAR",
                new BigDecimal("6"), new BigDecimal("100"), LocalDate.now().plusDays(10), null));
        inventoryService.inbound(new InboundCommand(itemId, "B-FAR",
                new BigDecimal("10"), new BigDecimal("110"), LocalDate.now().plusDays(200), null));

        List<InventoryBatch> used = inventoryService.consume(
                new com.chiyu.dto.OpsCommands.ConsumeCommand(itemId, new BigDecimal("8"), "临床领用"));
        assertThat(used).hasSize(2);
        assertThat(used.get(0).getId()).isEqualTo(near.getId());
        assertThat(used.get(0).getQuantity()).isEqualByComparingTo("0");
        assertThat(used.get(1).getQuantity()).isEqualByComparingTo("8");

        assertThatThrownBy(() -> inventoryService.consume(
                new com.chiyu.dto.OpsCommands.ConsumeCommand(itemId, new BigDecimal("100"), "超领")))
                .isInstanceOf(BizException.class).hasMessageContaining("库存不足");

        inventoryService.adjust(new AdjustCommand(near.getId(), new BigDecimal("2"), "盘点修正"));
        assertThat(inventoryService.alerts()).extracting("sku").contains("TEST-COMPOSITE");
        assertThat(inventoryService.txns(itemId)).hasSize(5);
    }
}
