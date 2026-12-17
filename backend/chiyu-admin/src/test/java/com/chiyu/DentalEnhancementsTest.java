package com.chiyu;

import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.ConsentService;
import com.chiyu.clinic.OralExamService;
import com.chiyu.clinic.WorkbenchService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.ConsentDocument;
import com.chiyu.domain.ConsentTemplate;
import com.chiyu.domain.OralExamFinding;
import com.chiyu.dto.ClinicCommands.ConsentSignCommand;
import com.chiyu.dto.ClinicCommands.ConsentTemplateCommand;
import com.chiyu.dto.ClinicCommands.OralExamCommand;
import com.chiyu.dto.ClinicCommands.OralExamFindingCommand;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.repository.AppointmentMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v22：借鉴单店版 DentOS 的三项门诊细化能力回归测试。
 * <p>
 * 验证重点不是 CRUD，而是业务边界：未到店要看得见、签到不能重复、
 * 牙位校验要共用 FDI 规则、同意书签署后模板改版不能篡改历史。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class DentalEnhancementsTest {

    @Autowired private ClinicPatientService patientService;
    @Autowired private WorkbenchService workbenchService;
    @Autowired private OralExamService oralExamService;
    @Autowired private ConsentService consentService;
    @Autowired private AppointmentMapper appointmentMapper;
    @Autowired private com.chiyu.ops.ScheduleService scheduleService;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ClinicPatient newPatient(String name, String phone) {
        return patientService.create(new PatientCommand(null, name, phone, "女",
                LocalDate.of(1990, 1, 1), null, null, null, null, null,
                null, null, null, "成人", null));
    }

    @Test
    @DisplayName("今日工作：未到店预约可见，一键签到后不再重复登记")
    void appointmentCheckIn() {
        ClinicPatient p = newPatient("预约患者", "13900003001");
        Appointment a = new Appointment();
        a.setTenantId(1001L);
        a.setPatientId(p.getPatientId());
        a.setPatientName(p.getName());
        a.setPatientPhoneMasked(p.getPhoneMasked());
        a.setDoctorId(2001L);
        a.setAppointDate(LocalDate.now());
        a.setAppointTime("10:30");
        a.setIdempotencyKey("test-" + UUID.randomUUID());
        a.setStatus("CONFIRMED");
        a.setNotified(0);
        a.setCreatedAt(LocalDateTime.now());
        a.setUpdatedAt(a.getCreatedAt());
        appointmentMapper.insert(a);

        Map<String, Object> today = workbenchService.today();
        @SuppressWarnings("unchecked")
        List<WorkbenchService.AppointmentItem> items =
                (List<WorkbenchService.AppointmentItem>) today.get("appointments");
        assertThat(items).extracting(WorkbenchService.AppointmentItem::arrivalStatus)
                .contains("NOT_ARRIVED");
        @SuppressWarnings("unchecked")
        Map<String, Object> kpi = (Map<String, Object>) today.get("kpi");
        assertThat(kpi.get("notArrived")).isNotNull();

        ClinicVisit visit = workbenchService.checkInAppointment(a.getId());
        assertThat(visit.getAppointmentId()).isEqualTo(a.getId());
        assertThat(visit.getClinicPatientId()).isEqualTo(p.getId());
        assertThat(visit.getDoctorId()).isEqualTo(2001L);

        assertThatThrownBy(() -> workbenchService.checkInAppointment(a.getId()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已经登记到诊");
    }

    @Test
    @DisplayName("关联档案：电话预约挂到门诊档案后能签到，按档案主键解析而不是全局 patient_id")
    void linkPatientThenCheckIn() {
        ClinicPatient p = newPatient("关联档案患者", "13900009888");
        Appointment a = new Appointment();
        a.setTenantId(1001L);
        // 预约上留的是电话登记的名字/号码，与档案不一致，模拟前台登记时的漏关联
        a.setPatientName("电话登记人");
        a.setPatientPhoneMasked("139****0000");
        a.setDoctorId(2001L);
        a.setAppointDate(LocalDate.now());
        a.setAppointTime("11:00");
        a.setIdempotencyKey("test-" + UUID.randomUUID());
        a.setStatus("CONFIRMED");
        a.setNotified(0);
        a.setCreatedAt(LocalDateTime.now());
        a.setUpdatedAt(a.getCreatedAt());
        appointmentMapper.insert(a);

        // 关联前：解析不到档案
        Map<String, Object> before = workbenchService.today();
        @SuppressWarnings("unchecked")
        List<WorkbenchService.AppointmentItem> beforeItems =
                (List<WorkbenchService.AppointmentItem>) before.get("appointments");
        assertThat(beforeItems).filteredOn(i -> i.appointment().getId().equals(a.getId()))
                .singleElement().extracting(WorkbenchService.AppointmentItem::clinicPatientId).isNull();

        scheduleService.linkPatient(a.getId(), p.getId());

        // 关联后：病历号带出，且能一键签到
        Map<String, Object> after = workbenchService.today();
        @SuppressWarnings("unchecked")
        List<WorkbenchService.AppointmentItem> afterItems =
                (List<WorkbenchService.AppointmentItem>) after.get("appointments");
        assertThat(afterItems).filteredOn(i -> i.appointment().getId().equals(a.getId()))
                .singleElement().satisfies(i -> {
                    assertThat(i.clinicPatientId()).isEqualTo(p.getId());
                    assertThat(i.chartNo()).isEqualTo(p.getChartNo());
                });
        ClinicVisit visit = workbenchService.checkInAppointment(a.getId());
        assertThat(visit.getClinicPatientId()).isEqualTo(p.getId());

        // 签到后预约状态置 ARRIVED，且仍留在今日预约列表里（不再凭空消失）
        Appointment reloaded = appointmentMapper.selectById(a.getId());
        assertThat(reloaded.getStatus()).isEqualTo("ARRIVED");
        Map<String, Object> afterCheckIn = workbenchService.today();
        @SuppressWarnings("unchecked")
        List<WorkbenchService.AppointmentItem> stillListed =
                (List<WorkbenchService.AppointmentItem>) afterCheckIn.get("appointments");
        assertThat(stillListed).filteredOn(i -> i.appointment().getId().equals(a.getId())).hasSize(1);
    }

    @Test
    @DisplayName("口腔检查：逐牙发现按 FDI 校验，可按牙位反查")
    void oralExam() {
        ClinicPatient p = newPatient("检查患者", "13900003002");
        OralExamCommand cmd = new OralExamCommand(
                LocalDate.now(), null, "王医生", "一般", LocalDate.now().plusDays(7), "牙周检查",
                List.of(
                        new OralExamFindingCommand("36", "深龋近髓", "中等", "1 周内复查", null),
                        new OralExamFindingCommand("46", "牙龈退缩", "较轻", "3 个月复查", null)));
        OralExamService.ExamDetail created = oralExamService.create(p.getId(), cmd);
        assertThat(created.findings()).hasSize(2);
        assertThat(created.exam().getHealthLevel()).isEqualTo("一般");
        assertThat(created.exam().getDoctorName()).isEqualTo("王医生");

        List<OralExamService.ExamDetail> byTooth = oralExamService.list(p.getId(), "36");
        assertThat(byTooth).hasSize(1);
        assertThat(byTooth.get(0).findings()).extracting(OralExamFinding::getToothCode).containsExactly("36");

        assertThatThrownBy(() -> oralExamService.create(p.getId(), new OralExamCommand(
                LocalDate.now(), null, null, "一般", null, null,
                List.of(new OralExamFindingCommand("39", "不存在牙位", null, null, null)))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("恒牙牙位");
    }

    @Test
    @DisplayName("租户隔离：新表沿用 TenantLine 插件，跨店查询读不到数据")
    void tenantIsolation() {
        ClinicPatient p = newPatient("隔离患者", "13900003004");
        oralExamService.create(p.getId(), new OralExamCommand(
                LocalDate.now(), null, null, "良好", null, null,
                List.of(new OralExamFindingCommand("11", "健康", null, null, null))));
        assertThat(oralExamService.list(p.getId(), null)).hasSize(1);

        TenantContext.set(1002L);
        assertThat(oralExamService.list(p.getId(), null)).isEmpty();
        assertThat(consentService.documents(p.getId())).isEmpty();
    }

    @Test
    @DisplayName("知情同意书：内置模板自动初始化，签署快照正文，作废只改状态")
    void consentLifecycle() {
        ClinicPatient p = newPatient("同意患者", "13900003003");
        List<ConsentTemplate> templates = consentService.templates();
        assertThat(templates).hasSizeGreaterThanOrEqualTo(8);
        assertThat(templates).anyMatch(t -> "拔牙知情同意书".equals(t.getName()));

        ConsentTemplate template = templates.stream()
                .filter(t -> "拔牙知情同意书".equals(t.getName()))
                .findFirst().orElseThrow();
        String snapshot = template.getContent();

        ConsentDocument doc = consentService.sign(new ConsentSignCommand(
                template.getId(), p.getId(), null, null, "ELECTRONIC", "/api/v1/clinic/attachments/1/file", null));
        assertThat(doc.getStatus()).isEqualTo("SIGNED");
        // 正文以模板快照为准，并回填患者姓名、附签署信息
        assertThat(doc.getContent()).contains("患者姓名：" + p.getName());
        assertThat(doc.getContent()).contains(snapshot.split("\n")[1]);
        assertThat(doc.getContent()).contains("签署信息");
        assertThat(doc.getSigner()).isEqualTo(p.getName());

        ConsentDocument voided = consentService.voidDocument(doc.getId(), "签署信息有误，重新签署");
        assertThat(voided.getStatus()).isEqualTo("VOID");
        assertThat(voided.getVoidReason()).contains("重新签署");
        assertThat(consentService.documents(p.getId())).hasSize(1);

        ConsentTemplate custom = consentService.createTemplate(new ConsentTemplateCommand(
                "本院拔牙补充告知", "拔牙", "补充内容：术后 24 小时勿刷牙。", 950));
        assertThat(custom.getBuiltin()).isZero();
        assertThat(custom.getCode()).startsWith("CUSTOM_");
        assertThat(consentService.disableTemplate(custom.getId()).getStatus()).isZero();
    }
}
