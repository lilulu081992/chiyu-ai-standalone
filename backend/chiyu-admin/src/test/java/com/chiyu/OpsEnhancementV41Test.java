package com.chiyu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.OralExamService;
import com.chiyu.clinic.PerioRisk;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.denture.DentureService;
import com.chiyu.denture.DentureService.OrderView;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.AppointmentLog;
import com.chiyu.domain.AppointmentNoticeLog;
import com.chiyu.domain.Chair;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.DoctorShift;
import com.chiyu.domain.LabVendor;
import com.chiyu.domain.OralExamFinding;
import com.chiyu.domain.ShiftTemplate;
import com.chiyu.dto.ClinicCommands.OralExamCommand;
import com.chiyu.dto.ClinicCommands.OralExamFindingCommand;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.DentureCommands.OrderCommand;
import com.chiyu.dto.DentureCommands.StageCommand;
import com.chiyu.dto.DentureCommands.VendorCommand;
import com.chiyu.dto.OpsCommands.AppointmentCommand;
import com.chiyu.dto.OpsCommands.ChairCommand;
import com.chiyu.dto.OpsCommands.ShiftCommand;
import com.chiyu.dto.OpsCommands.ShiftTemplateCommand;
import com.chiyu.dto.OpsCommands.VisitProfileCommand;
import com.chiyu.api.ScheduleController;
import com.chiyu.domain.MessageRecord;
import com.chiyu.domain.PrintTemplate;
import com.chiyu.dto.TemplateCommands.PrintTemplateCommand;
import com.chiyu.ops.ChairService;
import com.chiyu.ops.QueueService;
import com.chiyu.ops.ReminderScheduler;
import com.chiyu.ops.ScheduleService;
import com.chiyu.ops.ShiftTemplateService;
import com.chiyu.ops.ShiftTemplateService.ApplyResult;
import com.chiyu.repository.AppointmentNoticeMapper;
import com.chiyu.repository.MessageRecordMapper;
import com.chiyu.template.TemplateCenterService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v41 椅位、排班模板、预约提醒、叫号、牙周指标与技工单 SLA 回归测试。
 * <p>
 * 重点锁定六条会出真实事故的边界：
 * <ol>
 *   <li>椅位不参与唯一键，但同椅同时段不能被两位医生/两位患者占用；</li>
 *   <li>排班模板只 INSERT 不 UPDATE，重复应用幂等，停诊日不被覆盖；</li>
 *   <li>提醒重复执行不重复推；</li>
 *   <li>叫号同店同日递增、重复叫号不换号；</li>
 *   <li>牙周指标越界直接拒绝，旧记录不带分；</li>
 *   <li>技工单节点不可跳级，返工必须重新回件。</li>
 * </ol>
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class OpsEnhancementV41Test {

    @Autowired private ChairService chairService;
    @Autowired private ScheduleService scheduleService;
    @Autowired private ShiftTemplateService templateService;
    @Autowired private QueueService queueService;
    @Autowired private ReminderScheduler reminderScheduler;
    @Autowired private OralExamService oralExamService;
    @Autowired private DentureService dentureService;
    @Autowired private ClinicPatientService patientService;
    @Autowired private AppointmentNoticeMapper noticeMapper;
    @Autowired private MessageRecordMapper messageRecordMapper;
    @Autowired private TemplateCenterService templateCenterService;

    /** 固定取下一个工作日，避免周末跑测试时演示医生不在出诊日 */
    private final LocalDate workday = nextWeekday();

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
                LocalDate.of(1992, 3, 4), null, null, null, null, null,
                "v41 测试", null, "成人", null, null));
    }

    // ---------------------------------------------------------------- 椅位

    @Test
    @DisplayName("椅位：编号唯一，默认启用，停用后不能再用于排班")
    void chairDictionary() {
        Chair chair = chairService.save(null, new ChairCommand("C1", "一诊室 1 号椅", "一诊室", null, null));
        assertThat(chair.getId()).isNotNull();
        assertThat(chair.getStatus()).isEqualTo(1);
        assertThat(chairService.list(false)).extracting(Chair::getCode).contains("C1");

        assertThatThrownBy(() -> chairService.save(null, new ChairCommand("C1", "重号", null, null, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("已存在");

        chairService.changeStatus(chair.getId(), 0);
        assertThat(chairService.list(false)).extracting(Chair::getCode).doesNotContain("C1");
        assertThat(chairService.list(true)).extracting(Chair::getCode).contains("C1");
        assertThatThrownBy(() -> chairService.requireActive(chair.getId()))
                .isInstanceOf(BizException.class).hasMessageContaining("已停用");
    }

    @Test
    @DisplayName("椅位视图：列=椅位、行=时段，已约格显示 BOOKED 且带椅位")
    void chairCalendarView() {
        Chair chair = chairService.save(null, new ChairCommand("C2", "二诊室 2 号椅", "二诊室", null, null));
        scheduleService.saveShift(new ShiftCommand(3001L, null, workday, "09:00", "11:00",
                60, "NORMAL", null, chair.getId()));
        ClinicPatient p = patient("椅位患者", "13800138101");
        Appointment booked = scheduleService.create(new AppointmentCommand(3001L, p.getName(),
                p.getPhone(), workday, "09:00", "根管治疗", "CONSOLE", null,
                "FIRST", 60, chair.getId()));

        Map<String, Object> view = scheduleService.calendarByChair(workday, null);
        assertThat(view.get("view")).isEqualTo("chair");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> chairs = (List<Map<String, Object>>) view.get("chairs");
        assertThat(chairs).extracting(c -> c.get("code")).contains("C2");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) view.get("rows");
        Map<String, Object> slot = rows.stream().filter(r -> "09:00".equals(r.get("time")))
                .findFirst().orElseThrow();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cells = (List<Map<String, Object>>) slot.get("cells");
        Map<String, Object> cell = cells.stream()
                .filter(c -> chair.getId().equals(c.get("chairId"))).findFirst().orElseThrow();
        assertThat(cell.get("status")).isEqualTo("BOOKED");
        assertThat(cell.get("appointmentId")).isEqualTo(booked.getId());

        // 医生视图同步带上椅位：两个视图的号格口径必须一致
        List<Map<String, Object>> doctorView = scheduleService.calendar(workday, 3001L);
        assertThat(doctorView.get(0).get("chairId")).isEqualTo(chair.getId());
    }

    @Test
    @DisplayName("椅位冲突：同椅同时段不能被两位医生或两位患者占用")
    void chairConflictGuard() {
        Chair chair = chairService.save(null, new ChairCommand("C3", "三诊室 3 号椅", null, null, null));
        scheduleService.saveShift(new ShiftCommand(3001L, null, workday, "09:00", null,
                30, "NORMAL", null, chair.getId()));
        assertThatThrownBy(() -> scheduleService.saveShift(new ShiftCommand(3002L, null, workday,
                "09:00", null, 30, "NORMAL", null, chair.getId())))
                .isInstanceOf(BizException.class).hasMessageContaining("椅位");

        ClinicPatient p1 = patient("椅位患者甲", "13800138102");
        ClinicPatient p2 = patient("椅位患者乙", "13800138103");
        scheduleService.create(new AppointmentCommand(3001L, p1.getName(), p1.getPhone(), workday,
                "09:00", "洁牙", "CONSOLE", null, "FIRST", 30, chair.getId()));
        assertThatThrownBy(() -> scheduleService.create(new AppointmentCommand(3002L, p2.getName(),
                p2.getPhone(), workday, "09:00", "洁牙", "CONSOLE", null, "FIRST", 30, chair.getId())))
                .isInstanceOf(BizException.class).hasMessageContaining("椅位");
    }

    @Test
    @DisplayName("预约属性：初诊复诊、时长、椅位可改，改约后属性不丢")
    void visitProfile() {
        ClinicPatient p = patient("属性患者", "13800138104");
        Appointment a = scheduleService.create(new AppointmentCommand(3001L, p.getName(), p.getPhone(),
                workday, "10:00", "充填", "CONSOLE", null));
        assertThat(a.getVisitType()).isEqualTo("FIRST");

        Appointment updated = scheduleService.updateProfile(a.getId(),
                new VisitProfileCommand("REVISIT", 45, null));
        assertThat(updated.getVisitType()).isEqualTo("REVISIT");
        assertThat(updated.getEstMinutes()).isEqualTo(45);

        assertThatThrownBy(() -> scheduleService.updateProfile(a.getId(),
                new VisitProfileCommand("BAD", null, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("就诊类型");
        assertThatThrownBy(() -> scheduleService.updateProfile(a.getId(),
                new VisitProfileCommand(null, 999, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("预计时长");
    }

    // ---------------------------------------------------------------- 排班模板

    @Test
    @DisplayName("排班模板：预演不落库、重复应用幂等、停诊日不被覆盖")
    void shiftTemplateApply() {
        LocalDate monday = LocalDate.now().plusDays(1);
        while (monday.getDayOfWeek().getValue() != 1) {
            monday = monday.plusDays(1);
        }
        ShiftTemplate template = templateService.save(new ShiftTemplateCommand(null, 3001L, null, 1,
                "09:00", "12:00", 30, null, "NORMAL", null, null, "周一上午门诊"));
        assertThat(template.getId()).isNotNull();

        LocalDate to = monday.plusDays(14);
        ApplyResult dry = templateService.apply(template.getId(), monday, to, true);
        assertThat(dry.candidates()).isEqualTo(3);
        assertThat(dry.created()).isEqualTo(3);
        assertThat(scheduleService.shifts(monday, to, 3001L)).isEmpty();

        ApplyResult applied = templateService.apply(template.getId(), monday, to, false);
        assertThat(applied.created()).isEqualTo(3);
        List<DoctorShift> shifts = scheduleService.shifts(monday, to, 3001L);
        assertThat(shifts).hasSize(3);
        assertThat(shifts).allSatisfy(s -> assertThat(s.getTemplateId()).isEqualTo(template.getId()));

        ApplyResult again = templateService.apply(template.getId(), monday, to, false);
        assertThat(again.created()).isZero();
        assertThat(again.skipped()).isEqualTo(3);

        // 把其中一天手工改成停诊，再跑模板：必须跳过，不能被模板覆盖回出诊
        scheduleService.saveShift(new ShiftCommand(3001L, null, monday.plusDays(7), "09:00",
                "12:00", 30, "OFF", "主任外出会诊"));
        ApplyResult withOff = templateService.apply(template.getId(), monday, to, false);
        assertThat(withOff.created()).isZero();
        assertThat(withOff.offSkipped()).isEqualTo(1);
        DoctorShift off = scheduleService.shifts(monday.plusDays(7), monday.plusDays(7), 3001L).get(0);
        assertThat(off.getStatus()).isEqualTo("OFF");
    }

    // ---------------------------------------------------------------- 提醒与叫号

    @Test
    @DisplayName("预约提醒：只推未推送的次日/当日单，重复执行不重复推")
    void appointmentReminderIdempotent() {
        ClinicPatient p = patient("提醒患者", "13800138105");
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        Appointment a = scheduleService.create(new AppointmentCommand(3001L, p.getName(), p.getPhone(),
                tomorrow, "10:00", "复查", "CONSOLE", null));
        assertThat(a.getNotified()).isZero();

        Map<String, Object> first = reminderScheduler.run(LocalDate.now(), LocalTime.of(9, 0));
        assertThat((Integer) first.get("sent")).isGreaterThanOrEqualTo(1);
        Appointment after = scheduleService.list(tomorrow, tomorrow, null, 3001L).get(0);
        assertThat(after.getNotified()).isEqualTo(1);
        Long notices = noticeMapper.selectCount(new LambdaQueryWrapper<AppointmentNoticeLog>()
                .eq(AppointmentNoticeLog::getAppointmentId, a.getId())
                .eq(AppointmentNoticeLog::getNoticeType, AppointmentNoticeLog.TYPE_DAY_BEFORE));
        assertThat(notices).isEqualTo(1);

        Map<String, Object> second = reminderScheduler.run(LocalDate.now(), LocalTime.of(18, 0));
        assertThat((Integer) second.get("sent")).isZero();
        Long noticesAgain = noticeMapper.selectCount(new LambdaQueryWrapper<AppointmentNoticeLog>()
                .eq(AppointmentNoticeLog::getAppointmentId, a.getId())
                .eq(AppointmentNoticeLog::getNoticeType, AppointmentNoticeLog.TYPE_DAY_BEFORE));
        assertThat(noticesAgain).isEqualTo(1);
    }

    @Test
    @DisplayName("叫号：当日号票从 1 递增，重复叫号沿用原号并留两条轨迹")
    void queueNumbering() {
        LocalDate today = LocalDate.now();
        ClinicPatient p1 = patient("叫号甲", "13800138106");
        ClinicPatient p2 = patient("叫号乙", "13800138107");
        Appointment a1 = scheduleService.create(new AppointmentCommand(3001L, p1.getName(), p1.getPhone(),
                today, "09:00", "洁牙", "CONSOLE", null));
        Appointment a2 = scheduleService.create(new AppointmentCommand(3002L, p2.getName(), p2.getPhone(),
                today, "09:30", "补牙", "CONSOLE", null));

        assertThat(queueService.call(a1.getId()).get("queueNo")).isEqualTo(1);
        assertThat(queueService.call(a2.getId()).get("queueNo")).isEqualTo(2);
        // 再叫一次甲：沿用 1 号，不会重新发号
        assertThat(queueService.call(a1.getId()).get("queueNo")).isEqualTo(1);

        List<AppointmentLog> logs = scheduleService.logs(a1.getId());
        assertThat(logs).filteredOn(l -> "CALL".equals(l.getAction())).hasSize(2);

        Map<String, Object> screen = queueService.queue(today);
        assertThat(screen.get("date")).isEqualTo(today.toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> current = (Map<String, Object>) screen.get("current");
        assertThat(current.get("queueNo")).isEqualTo(1);

        // 叫号同时投递站内信（计划 P0-B：叫号广播站内信）；甲被叫两次 → 两条，乙一条
        Long toFirst = messageRecordMapper.selectCount(new LambdaQueryWrapper<MessageRecord>()
                .eq(MessageRecord::getClinicPatientId, p1.getId())
                .eq(MessageRecord::getChannel, "INAPP")
                .eq(MessageRecord::getTitle, "叫号提醒"));
        assertThat(toFirst).isEqualTo(2);
        assertThat(messageRecordMapper.selectOne(new LambdaQueryWrapper<MessageRecord>()
                .eq(MessageRecord::getClinicPatientId, p2.getId())
                .eq(MessageRecord::getTitle, "叫号提醒")).getContent()).contains("2 号");
    }

    @Test
    @DisplayName("接口契约：日历同时支持根路径与 /calendar；技工单打印模板类型可用")
    void compatibilityContracts() throws Exception {
        // 计划接口清单写的是 /ops/schedule/calendar，v40 前端打的是根路径。
        // 两个都要能通，否则「按文档对接」和「不升级前端」只能二选一。
        GetMapping mapping = ScheduleController.class
                .getMethod("calendar", LocalDate.class, Long.class, Long.class, String.class)
                .getAnnotation(GetMapping.class);
        assertThat(mapping).isNotNull();
        assertThat(Arrays.asList(mapping.value())).contains("", "/calendar");

        // 技工单打印（job slip）：类型白名单不含它时，加工单只能拿收费票据版式顶
        PrintTemplate t = templateCenterService.createTemplate(new PrintTemplateCommand(
                "技工单打印", "job_slip", null, null, null, null, null, null,
                "牙位/色号/交期", null, null, null, null, null, null, null, null, null));
        assertThat(t.getTemplateType()).isEqualTo("job_slip");
    }

    // ---------------------------------------------------------------- 牙周指标

    @Test
    @DisplayName("牙周指标：越界拒绝，风险分按公开口径计算，旧记录不带分")
    void perioRiskCalculation() {
        ClinicPatient p = patient("牙周患者", "13800138108");
        OralExamService.ExamDetail detail = oralExamService.create(p.getId(), new OralExamCommand(
                LocalDate.now(), 3001L, "李主任", "一般", null, "牙周初查",
                List.of(new OralExamFindingCommand("36", "牙周袋形成", "严重", "尽快治疗", null,
                        7, 2, 1, 6, 2))));
        OralExamFinding finding = detail.findings().get(0);
        assertThat(finding.getPocketDepth()).isEqualTo(7);
        // 40(PD≥6) + 15(BOP) + 18(松动 II) + 20(CAL≥5) + 15(根分叉 II) = 108 → 封顶 100
        assertThat(finding.getPerioRisk()).isEqualTo(100);
        assertThat(PerioRisk.level(finding.getPerioRisk())).isEqualTo(PerioRisk.LEVEL_HIGH);

        // 旧调用（5 参）仍可用，且没有录指标就不该有分数
        OralExamService.ExamDetail legacy = oralExamService.create(p.getId(), new OralExamCommand(
                LocalDate.now(), 3001L, null, "良好", null, null,
                List.of(new OralExamFindingCommand("11", "健康", null, null, null))));
        assertThat(legacy.findings().get(0).getPerioRisk()).isNull();

        assertThatThrownBy(() -> oralExamService.create(p.getId(), new OralExamCommand(
                LocalDate.now(), 3001L, null, "一般", null, null,
                List.of(new OralExamFindingCommand("46", "袋深异常", null, null, null,
                        99, null, null, null, null)))))
                .isInstanceOf(BizException.class).hasMessageContaining("牙周袋深度");
    }

    // ---------------------------------------------------------------- 技工单 SLA

    @Test
    @DisplayName("技工单：节点不可跳级，返工必须回件，毛利按 收费−材料−人工 计算")
    void dentureStageAndMargin() {
        ClinicPatient p = patient("技工患者", "13800138109");
        LabVendor vendor = dentureService.saveVendor(null,
                new VendorCommand("精工义齿", "王经理", "13800002222", "亦庄", 5, null));
        LocalDate today = LocalDate.now();
        OrderView order = dentureService.create(new OrderCommand(p.getId(), null, vendor.getId(), null,
                "全瓷冠", "36", "A2", "二氧化锆", 1, new BigDecimal("1200"),
                today.minusDays(10), today.minusDays(3), "试戴前确认咬合",
                today.minusDays(5), new BigDecimal("300"), new BigDecimal("200")));

        assertThat(order.stage()).isEqualTo(DentureService.STAGE_ORDER_SENT);
        assertThat(order.margin()).isEqualByComparingTo("700.00");
        // SLA 已过且未完成 → 进入超期清单
        assertThat(dentureService.slaAlerts(today)).extracting(OrderView::id).contains(order.id());

        assertThatThrownBy(() -> dentureService.changeStage(order.id(),
                new StageCommand("TRY_IN", null, null, null, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("顺序");

        assertThat(dentureService.changeStage(order.id(),
                new StageCommand("RETURNED", null, null, null, null)).stage())
                .isEqualTo(DentureService.STAGE_RETURNED);
        assertThat(dentureService.changeStage(order.id(),
                new StageCommand("REWORK", null, null, null, "邻接关系需返工")).stage())
                .isEqualTo(DentureService.STAGE_REWORK);
        // 返工后不能直接完成，必须重新回件
        assertThatThrownBy(() -> dentureService.changeStage(order.id(),
                new StageCommand("DONE", null, null, null, null)))
                .isInstanceOf(BizException.class);

        dentureService.changeStage(order.id(), new StageCommand("RETURNED", null, null, null, null));
        dentureService.changeStage(order.id(), new StageCommand("TRY_IN", null, null, null, null));
        OrderView done = dentureService.changeStage(order.id(),
                new StageCommand("DONE", null, null, null, null));
        assertThat(done.stage()).isEqualTo(DentureService.STAGE_DONE);
        assertThat(done.status()).isEqualTo("COMPLETED");
        // 完成后不再进超期清单
        assertThat(dentureService.slaAlerts(today)).extracting(OrderView::id).doesNotContain(order.id());
    }
}
