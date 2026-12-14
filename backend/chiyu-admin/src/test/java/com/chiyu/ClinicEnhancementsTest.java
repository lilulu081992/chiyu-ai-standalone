package com.chiyu;

import com.chiyu.clinic.AttachmentService;
import com.chiyu.clinic.ClinicImportService;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.MedicalRecordService;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.RecordCommand;
import com.chiyu.dto.ImportCommands.ImportResult;
import com.chiyu.dto.ImportCommands.PatientImportRow;
import com.chiyu.dto.ImportCommands.RecordImportRow;
import com.chiyu.dto.OpsCommands.AppointmentCommand;
import com.chiyu.dto.OpsCommands.DoctorCommand;
import com.chiyu.dto.OpsCommands.ShiftCommand;
import com.chiyu.ops.DoctorAdminService;
import com.chiyu.ops.ScheduleService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 17-21 号需求回归：批量导入、雪花 ID 精度、病历详情带影像、常用语候选。
 * <p>
 * 18/19 的根因在前端（Number() 把雪花 ID 转丢精度），这里守的是两端契约：
 * 后端必须能精确接收字符串形式的大 Long，且真雪花 ID 医生能排班、能预约。
 */
@SpringBootTest(properties = "chiyu.storage.root=target/test-uploads")
@ActiveProfiles("local")
@Transactional
class ClinicEnhancementsTest {

    @Autowired private ClinicImportService importService;
    @Autowired private ClinicPatientService patientService;
    @Autowired private MedicalRecordService recordService;
    @Autowired private AttachmentService attachmentService;
    @Autowired private DoctorAdminService doctorAdminService;
    @Autowired private ScheduleService scheduleService;
    @Autowired private ObjectMapper objectMapper;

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
                LocalDate.of(1988, 5, 20), null, null, null, null, null,
                "测试", null, null, null, null));
    }

    @Test
    @DisplayName("P1 前端改传字符串后，19 位雪花医生 ID 能被精确还原（不再报医生不存在）")
    void stringSnowflakeDoctorIdKeepsPrecision() throws Exception {
        long snowflake = 1_900_000_000_000_000_001L;
        ShiftCommand shift = objectMapper.readValue(
                "{\"doctorId\":\"" + snowflake + "\",\"date\":\"2026-12-20\","
                        + "\"startTime\":\"09:00\",\"endTime\":\"12:00\"}", ShiftCommand.class);
        AppointmentCommand appt = objectMapper.readValue(
                "{\"doctorId\":\"" + snowflake + "\",\"patientName\":\"测试\","
                        + "\"date\":\"2026-12-20\",\"time\":\"09:00\"}", AppointmentCommand.class);
        assertThat(shift.doctorId()).isEqualTo(snowflake);
        assertThat(appt.doctorId()).isEqualTo(snowflake);
    }

    @Test
    @DisplayName("P1 新建医生（真雪花 ID）可排班、可手工预约")
    void snowflakeDoctorCanBeScheduledAndBooked() {
        Doctor doctor = doctorAdminService.create(new DoctorCommand(
                "TEST" + (System.nanoTime() % 100000), "雪花医生", "主治医师", "种植",
                null, "09:00,10:00", 1));
        assertThat(doctor.getId()).isGreaterThan(9_007_199_254_740_992L);

        LocalDate day = LocalDate.now().plusDays(3);
        String isoDay = String.valueOf(day.getDayOfWeek().getValue());
        doctorAdminService.update(doctor.getId(), new DoctorCommand(null, "雪花医生", null, null,
                isoDay, "09:00,10:00", null));

        scheduleService.saveShift(new ShiftCommand(doctor.getId(), null, day,
                "09:00", "12:00", 30, "NORMAL", null));
        var appt = scheduleService.create(new AppointmentCommand(doctor.getId(), "测试患者",
                "13900009007", day, "09:00", "口腔检查", "CONSOLE", null));
        assertThat(appt.getDoctorId()).isEqualTo(doctor.getId());
    }

    @Test
    @DisplayName("P0 患者批量导入：dryRun 只校验不写库")
    void patientDryRunDoesNotWrite() {
        long before = patientService.list(null, null, null, false).size();
        ImportResult r = importService.importPatients(List.of(
                new PatientImportRow("导入测试甲", "13900009001", "男", "1990-01-01",
                        null, null, null, null, null),
                new PatientImportRow("", "13900009002", null, null,
                        null, null, null, null, null)
        ), true);
        assertThat(r.dryRun()).isTrue();
        assertThat(r.created()).isEqualTo(1);
        assertThat(r.skipped()).isEqualTo(1);
        assertThat(r.errors()).extracting("row").containsExactly(2);
        assertThat(r.errors().get(0).message()).contains("姓名不能为空");
        assertThat(patientService.list(null, null, null, false)).hasSize((int) before);
    }

    @Test
    @DisplayName("P0 患者批量导入：正式写入，重复手机号跳过且坏行不拖累其余行")
    void patientImportWritesAndSkipsDuplicates() {
        ImportResult first = importService.importPatients(List.of(
                new PatientImportRow("导入测试乙", "13900009003", "女", "1988-03-04",
                        null, "青霉素过敏", null, "导入", null)
        ), false);
        assertThat(first.created()).isEqualTo(1);
        assertThat(first.dryRun()).isFalse();

        ImportResult second = importService.importPatients(List.of(
                new PatientImportRow("同号另一人", "13900009003", null, null,
                        null, null, null, null, null),
                new PatientImportRow("导入测试丙", "13900009004", null, "bad-date",
                        null, null, null, null, null),
                new PatientImportRow("导入测试丁", null, null, null,
                        null, null, null, null, null)
        ), false);
        assertThat(second.created()).isEqualTo(1);
        assertThat(second.skipped()).isEqualTo(2);
        assertThat(second.errors()).hasSize(2);
        assertThat(second.errors().get(0).message()).contains("已有档案");
        assertThat(second.errors().get(1).message()).contains("yyyy-MM-dd");
        assertThat(patientService.list("导入测试丁", null, null, false)).hasSize(1);
    }

    @Test
    @DisplayName("P0 病历导入：匹配不到已有档案直接报错，绝不自动建档")
    void recordImportRequiresExistingPatient() {
        ImportResult r = importService.importRecords(List.of(
                new RecordImportRow("13900009999", "查无此人", null, null,
                        "主诉", "诊断", null, null, null, null, null)
        ), true);
        assertThat(r.created()).isZero();
        assertThat(r.skipped()).isEqualTo(1);
        assertThat(r.errors().get(0).message()).contains("找不到患者档案");
    }

    @Test
    @DisplayName("P0 病历导入：牙位与日期逐行校验，合法行写成草稿")
    void recordImportWritesDraft() {
        ClinicPatient p = newPatient("病历导入甲", "13900009005");
        ImportResult r = importService.importRecords(List.of(
                new RecordImportRow("13900009005", "病历导入甲",
                        LocalDate.now().minusDays(1).toString(), "王医生",
                        "冷热痛 3 天", "36 深龋", "树脂充填", "复查", null, null, "36 37"),
                new RecordImportRow("13900009005", "病历导入甲", null, null,
                        null, null, null, null, null, null, "99"),
                new RecordImportRow("13900009005", "病历导入甲", "2099-01-01", null,
                        null, null, null, null, null, null, null)
        ), false);
        assertThat(r.created()).isEqualTo(1);
        assertThat(r.skipped()).isEqualTo(2);
        List<MedicalRecord> records = recordService.list(p.getId(), null, null);
        assertThat(records).anySatisfy(m -> {
            assertThat(m.getChiefComplaint()).isEqualTo("冷热痛 3 天");
            assertThat(m.getToothPositions()).contains("36").contains("37");
            assertThat(m.getStatus()).isEqualTo("DRAFT");
        });
    }

    @Test
    @DisplayName("P2 病历详情一次带回影像，不必再等第二个请求")
    void recordDetailCarriesAttachments() {
        ClinicPatient p = newPatient("影像详情甲", "13900009006");
        var created = recordService.create(new RecordCommand(
                p.getId(), null, LocalDate.now(), null, "王医生",
                "主诉", null, null, "诊断", null, null, List.of(), List.of()));
        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3, 4, 5};
        attachmentService.upload(new MockMultipartFile("file", "根尖片.jpg", "image/jpeg", jpeg),
                p.getId(), created.record().getId(), "XRAY");

        var detail = recordService.detail(created.record().getId());
        assertThat(detail.attachments()).hasSize(1);
        assertThat(detail.attachments().get(0).fileName()).isEqualTo("根尖片.jpg");
        assertThat(detail.attachments().get(0).previewable()).isTrue();
    }

    @Test
    @DisplayName("P2 书写病历常用语：内置口腔词条按字段返回")
    void phrasesIncludeBuiltin() {
        Map<String, List<String>> phrases = recordService.phrases();
        assertThat(phrases).containsKeys("chiefComplaint", "presentIllness", "oralExam",
                "diagnosis", "treatment", "advice");
        assertThat(phrases.get("diagnosis")).contains("36 深龋");
        assertThat(phrases.get("treatment")).contains("去腐备洞，树脂充填");
    }
}
