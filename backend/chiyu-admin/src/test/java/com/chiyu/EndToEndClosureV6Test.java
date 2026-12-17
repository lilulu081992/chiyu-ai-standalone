package com.chiyu;

import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.RoleCode;
import com.chiyu.clinic.BillingService;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.TriageService;
import com.chiyu.clinic.WorkbenchService;
import com.chiyu.common.BizException;
import com.chiyu.common.Texts;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.AppointmentLog;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.DailyReportArchive;
import com.chiyu.dto.ClinicCommands.BillCommand;
import com.chiyu.dto.ClinicCommands.BillItemCommand;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.PayCommand;
import com.chiyu.dto.ClinicCommands.RefundCommand;
import com.chiyu.dto.OpsCommands.AppointmentCommand;
import com.chiyu.dto.OpsCommands.AppointmentStatusCommand;
import com.chiyu.dto.OpsCommands.RescheduleCommand;
import com.chiyu.dto.StoreFinanceView;
import com.chiyu.merchant.SubscriptionBillingService;
import com.chiyu.metering.AiUsageAdminService;
import com.chiyu.metering.MeteringService;
import com.chiyu.notify.DailyReport;
import com.chiyu.ops.FinanceService;
import com.chiyu.ops.FollowUpService;
import com.chiyu.ops.QueueService;
import com.chiyu.ops.ScheduleService;
import com.chiyu.report.DailyPushResult;
import com.chiyu.report.DailyReportService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 第六轮：端到端经营闭环与数据口径整改（R6-P0-1 ~ R6-P2-17）。
 * <p>
 * 覆盖：到诊撤销事务/受控回退、日报预约拆分与推送留档、叫号屏 current 契约、
 * 收退分列与作废单冲销、客单价分母、月份校验、营业时间与日期上限、
 * 支付方式白名单、档案删除关联校验、订阅发票未来账期/作废、用量固定额度、
 * 分页/枚举/倒置区间与严格日期反序列化。
 */
@SpringBootTest(properties = "chiyu.auth.dev-header-fallback=false")
@ActiveProfiles("local")
@AutoConfigureMockMvc
@Transactional
class EndToEndClosureV6Test {

    @Autowired private MockMvc mvc;
    @Autowired private ScheduleService scheduleService;
    @Autowired private WorkbenchService workbenchService;
    @Autowired private TriageService triageService;
    @Autowired private QueueService queueService;
    @Autowired private BillingService billingService;
    @Autowired private ClinicPatientService patientService;
    @Autowired private FinanceService financeService;
    @Autowired private DailyReportService dailyReportService;
    @Autowired private MeteringService meteringService;
    @Autowired private FollowUpService followUpService;
    @Autowired private SubscriptionBillingService subscriptionBillingService;
    @Autowired private AiUsageAdminService aiUsageAdminService;
    @Autowired private com.chiyu.merchant.TenantSubscriptionService tenantSubscriptionService;
    @Autowired private com.chiyu.repository.ClinicPatientMapper patientMapper;
    @Autowired private com.chiyu.repository.ClinicVisitMapper visitMapper;
    @Autowired private com.chiyu.repository.AppointmentMapper appointmentMapper;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
        AuthContext.clear();
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
        TenantContext.clear();
    }

    // ==================== R6-P0-1：到诊撤销 / 受控回退 / 删除校验 ====================

    @Test
    @DisplayName("到诊签到可撤销：预约回退 CONFIRMED、就诊取消、号票释放、日志留痕、权限与原因校验")
    void undoCheckInReversesArrivalAtomically() {
        ClinicPatient p = patient("撤销测试患者");
        LocalDate today = LocalDate.now();
        Appointment appointment = scheduleService.create(new AppointmentCommand(3001L, p.getName(),
                p.getPhone(), today, "15:30", "种植", "PHONE", null));

        ClinicVisit visit = workbenchService.checkInAppointment(appointment.getId());
        assertThat(scheduleService.list(today, today, "ALL", 3001L))
                .extracting(Appointment::getStatus).contains("ARRIVED");
        triageService.callNext(null);

        Map<String, Object> board = queueService.queue(today);
        assertThat(board.get("current")).isNotNull();

        DailyReport beforeUndo = dailyReportService.build(today);
        int appointmentsBefore = beforeUndo.appointments();
        int arrivedBefore = beforeUndo.arrivedAppointments();

        // 非管理员不能撤销
        AuthContext.set(new AuthUser(9999L, "staff", "员工", AuthUser.TYPE_MERCHANT,
                Map.of(1001L, RoleCode.STAFF), false));
        assertThatThrownBy(() -> workbenchService.undoCheckIn(visit.getId(), "误签到"))
                .isInstanceOf(BizException.class).hasMessageContaining("仅门店管理员");

        // 管理员但未填原因
        AuthContext.set(adminUser());
        assertThatThrownBy(() -> workbenchService.undoCheckIn(visit.getId(), "  "))
                .isInstanceOf(BizException.class).hasMessageContaining("撤销原因");

        Map<String, Object> undone = workbenchService.undoCheckIn(visit.getId(), "前台误点签到");
        assertThat(undone.get("previousStatus")).isEqualTo("CALLED");
        assertThat(undone.get("status")).isEqualTo("CANCELLED");
        assertThat(undone.get("appointmentStatus")).isEqualTo("CONFIRMED");
        ClinicVisit afterUndoVisit = visitMapper.selectById(visit.getId());
        assertThat(afterUndoVisit.getStatus()).isEqualTo("CANCELLED");
        assertThat(afterUndoVisit.getQueueNo()).isNull();

        Appointment after = appointmentMapper.selectById(appointment.getId());
        assertThat(after.getStatus()).isEqualTo("CONFIRMED");
        assertThat(after.getQueueNo()).isNull();
        List<AppointmentLog> logs = scheduleService.logs(appointment.getId());
        assertThat(logs).extracting(AppointmentLog::getAction).contains("UNDO_ARRIVAL");

        Map<String, Object> boardAfter = queueService.queue(today);
        assertThat(boardAfter.get("current")).isNull();
        // R7-P2-12：撤销后的到诊不再留在工作台队列，KPI 到诊数回到撤销前
        List<?> queueAfter = (List<?>) workbenchService.today().get("queue");
        assertThat(queueAfter).noneMatch(q -> ((WorkbenchService.QueueItem) q).visit().getId().equals(visit.getId()));

        // 日报的新建预约不随到诊/撤销回退，已到店数同步回落
        DailyReport afterUndo = dailyReportService.build(today);
        assertThat(afterUndo.appointments()).isEqualTo(appointmentsBefore);
        assertThat(afterUndo.arrivedAppointments()).isLessThanOrEqualTo(arrivedBefore);

        // 重复撤销明确提示
        assertThatThrownBy(() -> workbenchService.undoCheckIn(visit.getId(), "重复撤销"))
                .isInstanceOf(BizException.class).hasMessageContaining("无需重复撤销");
    }

    @Test
    @DisplayName("已到店预约受控回退：非管理员 403、原因必填、回退后就诊取消并留痕")
    void arrivedAppointmentRollbackIsControlled() {
        ClinicPatient p = patient("状态回退患者");
        LocalDate today = LocalDate.now();
        Appointment appointment = scheduleService.create(new AppointmentCommand(3001L, p.getName(),
                p.getPhone(), today, "16:00", "补牙", "PHONE", null));
        workbenchService.checkInAppointment(appointment.getId());

        AuthContext.set(new AuthUser(9999L, "staff", "员工", AuthUser.TYPE_MERCHANT,
                Map.of(1001L, RoleCode.STAFF), false));
        assertThatThrownBy(() -> scheduleService.changeStatus(appointment.getId(),
                new AppointmentStatusCommand("CONFIRMED", "误签到")))
                .isInstanceOf(BizException.class).hasMessageContaining("仅门店管理员");

        AuthContext.set(adminUser());
        assertThatThrownBy(() -> scheduleService.changeStatus(appointment.getId(),
                new AppointmentStatusCommand("CONFIRMED", "")))
                .isInstanceOf(BizException.class).hasMessageContaining("必须填写原因");

        Appointment rolled = scheduleService.changeStatus(appointment.getId(),
                new AppointmentStatusCommand("CONFIRMED", "误签到回退"));
        assertThat(rolled.getStatus()).isEqualTo("CONFIRMED");
        assertThat(scheduleService.logs(appointment.getId()))
                .extracting(AppointmentLog::getAction).contains("UNDO_ARRIVAL");
        assertThat(visitMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getAppointmentId, appointment.getId())
                .ne(ClinicVisit::getStatus, "CANCELLED"))).isEmpty();
    }

    @Test
    @DisplayName("删除患者前校验关联：有未完成预约/在途就诊/未结清账单时拒绝并说明")
    void patientDeleteValidatesLinksAndDisplayHidesPrimaryKey() {
        ClinicPatient p = patient("删除校验患者");
        LocalDate today = LocalDate.now();
        Appointment appointment = scheduleService.create(new AppointmentCommand(3001L, p.getName(),
                p.getPhone(), today, "16:30", "检查", "PHONE", null));
        assertThatThrownBy(() -> patientService.softDelete(p.getId()))
                .isInstanceOf(BizException.class).hasMessageContaining("未完成的预约");

        // 处理预约与就诊后仍存在未结清账单，同样被拦截
        workbenchService.checkInAppointment(appointment.getId());
        AuthContext.set(adminUser());
        scheduleService.changeStatus(appointment.getId(),
                new AppointmentStatusCommand("CANCELLED", "患者改期"));
        BillingService.BillDetail billDetail = billingService.createManual(new BillCommand(
                p.getId(), null, BigDecimal.ZERO, "测试开单",
                List.of(new BillItemCommand("检查费", BigDecimal.ONE, new BigDecimal("88"))), null, null));
        Bill bill = billDetail.bill();
        assertThatThrownBy(() -> patientService.softDelete(p.getId()))
                .isInstanceOf(BizException.class).hasMessageContaining("未结清账单");

        // 结清后可以移入回收站，历史数据展示统一用「已删除档案（病历号 X）」，不暴露 19 位主键
        billingService.pay(bill.getId(), new PayCommand(new BigDecimal("88"), "CASH", null, null));
        patientService.softDelete(p.getId());
        ClinicPatient deleted = patientMapper.selectById(p.getId());
        String display = Texts.patientDisplay(deleted);
        assertThat(display).isEqualTo("已删除档案（病历号 " + deleted.getChartNo() + "）");

        // 未找到档案时的兜底文案
        assertThat(Texts.patientDisplay(null)).isEqualTo("已删除档案");
    }

    // ==================== R6-P0-4：叫号屏 current 契约三态 ====================

    @Test
    @DisplayName("候诊队列 current：有叫号为对象、撤销后为 null、空日期无 current")
    void queueCurrentContractThreeStates() {
        LocalDate emptyDay = LocalDate.now().minusDays(30);
        Map<String, Object> empty = queueService.queue(emptyDay);
        assertThat(empty.get("current")).isNull();
        assertThat((List<?>) empty.get("entries")).isEmpty();

        ClinicPatient p = patient("叫号契约患者");
        LocalDate today = LocalDate.now();
        Appointment appointment = scheduleService.create(new AppointmentCommand(3001L, p.getName(),
                p.getPhone(), today, "17:00", "检查", "PHONE", null));
        ClinicVisit visit = workbenchService.checkInAppointment(appointment.getId());
        triageService.callNext(null);

        Map<String, Object> called = queueService.queue(today);
        @SuppressWarnings("unchecked")
        Map<String, Object> current = (Map<String, Object>) called.get("current");
        assertThat(current).isNotNull();
        assertThat(current.get("visitId")).isEqualTo(visit.getId());
        assertThat(current.get("patientName")).isEqualTo(p.getName());
        assertThat(current.get("queueNo")).isNotNull();
        assertThat(current.get("doctorName")).isEqualTo("李主任");
    }

    // ==================== R6-P0-2 / P0-3 / P1-13：收退分列、作废冲销、日报留档 ====================

    @Test
    @DisplayName("对账日结：methods 只含收款、refundMethods 单独统计，作废单流水默认排除并可切换纳入")
    void dailySeparatesRefundAndVoidFlows() {
        LocalDate today = LocalDate.now();
        Map<String, Object> baseExcluded = financeService.daily(today, false);
        Map<String, Object> baseIncluded = financeService.daily(today, true);
        BigDecimal baseIncome = (BigDecimal) baseExcluded.get("income");
        BigDecimal baseRefund = (BigDecimal) baseExcluded.get("refund");
        BigDecimal baseReversedIn = (BigDecimal) baseExcluded.get("reversedIncome");
        BigDecimal baseReversedOut = (BigDecimal) baseExcluded.get("reversedRefund");
        long baseVoid = ((Number) baseExcluded.get("voidBillCount")).longValue();
        long baseBills = ((Number) baseExcluded.get("bills")).longValue();

        ClinicPatient p = patient("冲销口径患者");
        BillingService.BillDetail detail = billingService.createManual(new BillCommand(
                p.getId(), null, BigDecimal.ZERO, "测试开单",
                List.of(new BillItemCommand("治疗费", BigDecimal.ONE, new BigDecimal("321"))), null, null));
        Bill bill = detail.bill();
        billingService.pay(bill.getId(), new PayCommand(new BigDecimal("100"), "CASH", null, null));
        billingService.refund(bill.getId(), new RefundCommand(new BigDecimal("100"), "CASH", null));
        billingService.voidBill(bill.getId());

        Map<String, Object> excluded = financeService.daily(today, false);
        // 作废单流水不计入 income/refund，单列在 reversed*
        assertThat((BigDecimal) excluded.get("income")).isEqualByComparingTo(baseIncome);
        assertThat((BigDecimal) excluded.get("refund")).isEqualByComparingTo(baseRefund);
        assertThat((BigDecimal) excluded.get("reversedIncome")).isEqualByComparingTo(baseReversedIn.add(new BigDecimal("100")));
        assertThat((BigDecimal) excluded.get("reversedRefund")).isEqualByComparingTo(baseReversedOut.add(new BigDecimal("100")));
        assertThat(((Number) excluded.get("voidBillCount")).longValue()).isEqualTo(baseVoid + 1);
        assertThat(((Number) excluded.get("bills")).longValue()).isEqualTo(baseBills);

        Map<String, Object> included = financeService.daily(today, true);
        assertThat((BigDecimal) included.get("income"))
                .isEqualByComparingTo(((BigDecimal) baseIncluded.get("income")).add(new BigDecimal("100")));
        assertThat((BigDecimal) included.get("refund"))
                .isEqualByComparingTo(((BigDecimal) baseIncluded.get("refund")).add(new BigDecimal("100")));
        assertThat(((Number) included.get("bills")).longValue())
                .isEqualTo(((Number) baseIncluded.get("bills")).longValue() + 1);
        assertThat((BigDecimal) included.get("reversedIncome")).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("客单价分母为已收款账单数：新开未收款单不摊薄客单价，收款后才参与")
    void avgTicketUsesPaidBillCount() {
        LocalDate day = LocalDate.now();
        Map<String, Object> base = financeService.overview(day, day);
        BigDecimal baseNet = (BigDecimal) base.get("net");
        BigDecimal baseAvg = (BigDecimal) base.get("avgTicket");
        long basePaid = ((Number) base.get("paidBillCount")).longValue();
        long baseBills = ((Number) base.get("billCount")).longValue();

        ClinicPatient p = patient("客单价口径患者");
        BillingService.BillDetail detail = billingService.createManual(new BillCommand(
                p.getId(), null, BigDecimal.ZERO, "测试开单",
                List.of(new BillItemCommand("检查费", BigDecimal.ONE, new BigDecimal("200"))), null, null));
        Bill bill = detail.bill();

        Map<String, Object> afterUnpaid = financeService.overview(day, day);
        assertThat(((Number) afterUnpaid.get("billCount")).longValue()).isEqualTo(baseBills + 1);
        assertThat(((Number) afterUnpaid.get("paidBillCount")).longValue()).isEqualTo(basePaid);
        assertThat((BigDecimal) afterUnpaid.get("avgTicket")).isEqualByComparingTo(baseAvg);

        billingService.pay(bill.getId(), new PayCommand(new BigDecimal("200"), "WECHAT", null, null));
        Map<String, Object> afterPaid = financeService.overview(day, day);
        assertThat(((Number) afterPaid.get("paidBillCount")).longValue()).isEqualTo(basePaid + 1);
        assertThat((BigDecimal) afterPaid.get("net")).isEqualByComparingTo(baseNet.add(new BigDecimal("200")));
        BigDecimal expectedAvg = baseNet.add(new BigDecimal("200"))
                .divide(BigDecimal.valueOf(basePaid + 1), 2, java.math.RoundingMode.HALF_UP);
        assertThat((BigDecimal) afterPaid.get("avgTicket")).isEqualByComparingTo(expectedAvg);
        @SuppressWarnings("unchecked")
        Map<String, String> caliber = (Map<String, String>) afterPaid.get("caliber");
        assertThat(caliber.get("avgTicket")).contains("客单价");
        assertThat(caliber.get("revisitRate")).contains("复诊患者数");
    }

    @Test
    @DisplayName("日报推送支持预览编辑并留档：history 可查原文与最终发送文本")
    void dailyReportPushArchivesEditedVersion() {
        LocalDate today = LocalDate.now();
        DailyReport report = dailyReportService.build(today);
        assertThat(report.appointments()).isNotNull();

        DailyPushResult result = dailyReportService.sendWithResult(today, "手工编辑后的日报正文");
        assertThat(result.status()).isNotBlank();
        assertThat(result.reportText()).isEqualTo("手工编辑后的日报正文");
        assertThat(result.pushedAt()).isNotNull();

        List<DailyReportArchive> history = dailyReportService.history(today);
        assertThat(history).isNotEmpty();
        DailyReportArchive latest = history.get(0);
        assertThat(latest.getEdited()).isEqualTo(1);
        assertThat(latest.getFinalText()).isEqualTo("手工编辑后的日报正文");
        assertThat(latest.getBuiltText()).contains("服务日报");
        assertThat(latest.getPushStatus()).isEqualTo(result.status());
    }

    // ==================== R6-P1-8 / P1-9 / P1-12 / P1-7 / P1-14 ====================

    @Test
    @DisplayName("营业时间校验：23:30 拒绝、force 强制覆盖；超 6 个月拒绝；带时间日期串 400 可读提示")
    void scheduleTimeDateGuards() {
        LocalDate today = LocalDate.now();
        assertThatThrownBy(() -> scheduleService.create(new AppointmentCommand(3001L, "夜间患者",
                "13900002001", today, "23:30", "种植", "PHONE", null)))
                .isInstanceOf(BizException.class).hasMessageContaining("不在门店营业时间");
        Appointment forced = scheduleService.create(new AppointmentCommand(3001L, "夜间患者",
                "13900002001", today, "23:30", "种植", "PHONE", null), true);
        assertThat(forced.getId()).isNotNull();

        assertThatThrownBy(() -> scheduleService.create(new AppointmentCommand(3001L, "远期患者",
                "13900002002", LocalDate.now().plusMonths(7), "10:00", "种植", "PHONE", null)))
                .isInstanceOf(BizException.class).hasMessageContaining("最多可预约未来 6 个月");

        // 改约同样受营业时间约束
        Appointment normal = scheduleService.create(new AppointmentCommand(3001L, "改约营业时间",
                "13900002003", today.plusDays(1), "10:00", "种植", "PHONE", null));
        assertThatThrownBy(() -> scheduleService.reschedule(normal.getId(),
                new RescheduleCommand(today.plusDays(1), "22:00", "改到夜间")))
                .isInstanceOf(BizException.class).hasMessageContaining("不在门店营业时间");
    }

    @Test
    @DisplayName("支付方式白名单与作废幂等：非法 method 先校验并 400，不落库；作废需先退款且不可重复")
    void paymentMethodWhitelistAndVoidIdempotent() {
        ClinicPatient p = patient("支付方式患者");
        BillingService.BillDetail detail = billingService.createManual(new BillCommand(
                p.getId(), null, BigDecimal.ZERO, "测试开单",
                List.of(new BillItemCommand("治疗费", BigDecimal.ONE, new BigDecimal("321"))), null, null));
        Bill bill = detail.bill();

        // 先校验方式，不能被「剩余应收」文案掩盖
        assertThatThrownBy(() -> billingService.pay(bill.getId(),
                new PayCommand(new BigDecimal("321"), "XXX", null, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("支付方式不合法");
        assertThat(billingService.detail(bill.getId()).payments()).isEmpty();

        billingService.pay(bill.getId(), new PayCommand(new BigDecimal("100"), "WECHAT", null, null));
        assertThatThrownBy(() -> billingService.refund(bill.getId(),
                new RefundCommand(new BigDecimal("10"), "XXX", null)))
                .isInstanceOf(BizException.class).hasMessageContaining("支付方式不合法");

        // 已收款不能直接作废
        assertThatThrownBy(() -> billingService.voidBill(bill.getId()))
                .isInstanceOf(BizException.class).hasMessageContaining("请先退款");

        billingService.refund(bill.getId(), new RefundCommand(new BigDecimal("100"), "WECHAT", null));
        Bill voided = billingService.voidBill(bill.getId());
        assertThat(voided.getStatus()).isEqualTo("VOID");
        assertThatThrownBy(() -> billingService.voidBill(bill.getId()))
                .isInstanceOf(BizException.class).hasMessageContaining("账单已作废");
    }

    @Test
    @DisplayName("月份/用量：非法月份 400，指定无数据月份返回零值空态并带 statMonth")
    void monthlyUsageAndBillingMonthValidation() {
        assertThatThrownBy(() -> meteringService.monthlyUsage(1001L, "2026-13"))
                .isInstanceOf(BizException.class).hasMessageContaining("YYYY-MM");
        UsageRecordView empty = UsageRecordView.of(meteringService.monthlyUsage(1001L, "2019-01"));
        assertThat(empty.statMonth).isEqualTo("2019-01");
        assertThat(empty.callCount).isZero();
        assertThat(empty.appointmentCount).isZero();
        assertThat(empty.durationSec).isZero();

        // /ops/bill 同样拒绝非法月份
        assertThatThrownBy(() -> meteringService.bill(1001L, "2026-99"))
                .isInstanceOf(BizException.class).hasMessageContaining("YYYY-MM");
    }

    @Test
    @DisplayName("订阅账单：提前未来账期 400、非法月份 400；作废幂等且生成跳过已作废")
    void subscriptionInvoiceGenerateAndVoid() {
        String future = YearMonth.now().plusMonths(2).toString();
        assertThatThrownBy(() -> subscriptionBillingService.generate(future))
                .isInstanceOf(BizException.class).hasMessageContaining("尚未开始");
        assertThatThrownBy(() -> subscriptionBillingService.generate("2026-13"))
                .isInstanceOf(BizException.class).hasMessageContaining("YYYY-MM");

        String current = YearMonth.now().toString();
        List<com.chiyu.dto.InvoiceView> invoices = subscriptionBillingService.generate(current);
        assertThat(invoices).isNotEmpty();
        com.chiyu.dto.InvoiceView first = invoices.get(0);
        com.chiyu.dto.InvoiceView voided = subscriptionBillingService.voidInvoice(first.id(), "测试作废");
        assertThat(voided.status()).isEqualTo("VOID");
        assertThatThrownBy(() -> subscriptionBillingService.voidInvoice(first.id(), "重复作废"))
                .isInstanceOf(BizException.class).hasMessageContaining("已作废");
    }

    @Test
    @DisplayName("计费口径：AI 用量 includedMinutes 固定为套餐额度，不再展示首月折算值")
    void includedMinutesComesFromPlan() {
        String month = YearMonth.now().toString();
        var view = aiUsageAdminService.settle(1001L, month);
        assertThat(view).isNotNull();
        assertThat(view.includedMinutes()).isEqualTo(500);

        StoreFinanceView.Subscription sub = tenantSubscriptionService.storeFinance(1001L);
        assertThat(sub).isNotNull();
        assertThat(sub.aiPlanMonthlyFee()).isEqualByComparingTo("600.00");
        assertThat(sub.systemMonthlyFee()).isEqualByComparingTo("3000.00");
        assertThat(sub.aiMinutesIncluded()).isEqualTo(500);
    }

    @Test
    @DisplayName("回访分页：page/limit 服务端生效并返回 total，越界 400")
    void followUpPaginationWorks() {
        Map<String, Object> page1 = followUpService.tasksPage(null, null, null, null, 1, 1);
        assertThat(page1.get("page")).isEqualTo(1);
        assertThat(page1.get("limit")).isEqualTo(1);
        assertThat(page1.get("total")).isInstanceOf(Integer.class);
        assertThat((List<?>) page1.get("items")).hasSizeLessThanOrEqualTo(1);

        Map<String, Object> page99 = followUpService.tasksPage(null, null, null, null, 99, 10);
        assertThat((List<?>) page99.get("items")).isEmpty();
        assertThat(page99.get("total")).isEqualTo(page1.get("total"));

        assertThatThrownBy(() -> followUpService.tasksPage(null, null, null, null, 0, 10))
                .isInstanceOf(BizException.class).hasMessageContaining("page");
        assertThatThrownBy(() -> followUpService.tasksPage(null, null, null, null, 1, 101))
                .isInstanceOf(BizException.class).hasMessageContaining("limit 取值范围");
        assertThatThrownBy(() -> followUpService.tasksPage(null, null,
                LocalDate.now(), LocalDate.now().minusDays(1), 1, 10))
                .isInstanceOf(BizException.class).hasMessageContaining("开始日期不能晚于结束日期");
    }

    // ==================== HTTP 契约与参数边界 ====================

    @Test
    @DisplayName("HTTP 参数校验：严格日期、月份、账单状态、倒置区间、分页与通话 limit 均 400 可读提示")
    void httpBoundaryValidationIsReadable() throws Exception {
        String owner = tokenOf("13900001111", "Store@123");

        // 带时间部分的日期字符串被明确拒绝，不再静默截断
        JsonNode badDate = postJson("/api/v1/ops/schedule/appointments", Map.of(
                "doctorId", 3001, "patientName", "日期串患者", "phone", "13900003001",
                "date", LocalDate.now().plusDays(1).toString() + "T10:00:00",
                "time", "10:00", "serviceName", "种植", "source", "PHONE"), owner, "1001", 400);
        assertThat(badDate.path("message").asText()).contains("日期格式应为");

        // /ops/usage 月份校验与空态
        JsonNode badMonth = getJson("/api/v1/ops/usage?month=2026-13", owner, "1001", 400);
        assertThat(badMonth.path("message").asText()).contains("YYYY-MM");
        JsonNode emptyUsage = getJson("/api/v1/ops/usage?month=2019-01", owner, "1001", 200).path("data");
        assertThat(emptyUsage.path("statMonth").asText()).isEqualTo("2019-01");
        assertThat(emptyUsage.path("callCount").asInt()).isZero();

        // 账单状态枚举非法 400
        JsonNode badStatus = getJson("/api/v1/clinic/bills?status=ZZZ", owner, "1001", 400);
        assertThat(badStatus.path("message").asText()).contains("账单状态不合法");

        // 经营概览倒置区间 400
        JsonNode inverted = getJson("/api/v1/ops/finance/overview?from=2026-12-16&to=2026-12-01",
                owner, "1001", 400);
        assertThat(inverted.path("message").asText()).contains("开始日期不能晚于结束日期");

        // 回访分页：非法 limit 400；合法分页返回 items/total 结构
        JsonNode badLimit = getJson("/api/v1/ops/followups?limit=0", owner, "1001", 400);
        assertThat(badLimit.path("message").asText()).contains("limit 取值范围");
        JsonNode badFollowStatus = getJson("/api/v1/ops/followups?status=ZZZ", owner, "1001", 400);
        assertThat(badFollowStatus.path("message").asText()).contains("回访任务状态不合法");
        JsonNode page = getJson("/api/v1/ops/followups?page=1&limit=1", owner, "1001", 200).path("data");
        assertThat(page.path("items").isArray()).isTrue();
        assertThat(page.has("total")).isTrue();
        assertThat(page.path("page").asInt()).isEqualTo(1);

        // 通话列表 limit 越界 400
        JsonNode badCalls = getJson("/api/v1/calls/sessions?limit=0", owner, "1001", 400);
        assertThat(badCalls.path("message").asText()).contains("limit 取值范围 1–200");

        // 预约列表非法状态 400，默认过滤已取消/改约
        JsonNode badApptStatus = getJson("/api/v1/ops/schedule/appointments?status=ZZZ",
                owner, "1001", 400);
        assertThat(badApptStatus.path("message").asText()).contains("预约状态不合法");
    }

    // ==================== helpers ====================

    private static final class UsageRecordView {
        String statMonth;
        int callCount;
        int appointmentCount;
        long durationSec;

        static UsageRecordView of(com.chiyu.domain.UsageRecord r) {
            UsageRecordView v = new UsageRecordView();
            v.statMonth = r.getStatMonth();
            v.callCount = r.getCallCount() == null ? 0 : r.getCallCount();
            v.appointmentCount = r.getAppointmentCount() == null ? 0 : r.getAppointmentCount();
            v.durationSec = r.getDurationSec() == null ? 0 : r.getDurationSec();
            return v;
        }
    }

    private AuthUser adminUser() {
        return new AuthUser(8002L, "13900001111", "王店长", AuthUser.TYPE_MERCHANT,
                Map.of(1001L, RoleCode.TENANT_ADMIN), false);
    }

    private ClinicPatient patient(String name) {
        String phone = String.format("139%08d", Math.abs(System.nanoTime() % 100_000_000L));
        return patientService.create(new PatientCommand(null, name, phone, "女",
                LocalDate.of(1990, 1, 1), "110101199003072316", "朝阳区测试路 1 号",
                "无", null, null, "朋友介绍", null, "成人", "v6 测试", null));
    }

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

    private JsonNode read(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        if (body == null || body.isBlank()) {
            return mapper.createObjectNode();
        }
        return mapper.readTree(body);
    }
}
