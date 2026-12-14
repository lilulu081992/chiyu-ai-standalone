package com.chiyu;

import com.chiyu.clinic.AttachmentService;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.MedicalRecordService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.RecordCommand;
import com.chiyu.dto.ClinicCommands.RecordToothCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 牙位（FDI）与病历影像。
 * <p>
 * 这两块的价值都在「结构化」与「可追溯」：牙位若退化成自由文本，
 * 就无法回答「36 号牙做过几次」；影像若按客户端声明类型保存，
 * 一份伪装成 JPG 的 HTML 就能在诊所内网里执行脚本。
 */
@SpringBootTest(properties = "chiyu.storage.root=target/test-uploads")
@ActiveProfiles("local")
@Transactional
class RecordToothImageTest {

    @Autowired private ClinicPatientService patientService;
    @Autowired private MedicalRecordService recordService;
    @Autowired private AttachmentService attachmentService;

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
                LocalDate.of(1988, 5, 20), "110101198805201234", "海淀区测试路 8 号",
                null, null, null, "自然到店", null, null, null, null));
    }

    private RecordCommand recordWithTeeth(ClinicPatient p, List<RecordToothCommand> teeth) {
        return new RecordCommand(p.getId(), null, LocalDate.now(), null, "李医生",
                "右下后牙咬物痛", null, "46 咬合面深龋", "46 慢性牙髓炎", null, null, null, teeth);
    }

    @Test
    @DisplayName("牙位：保存后按 FDI 排序、派生病历展示串，并能按牙位反查")
    void toothPersistAndQuery() {
        ClinicPatient p = newPatient("牙位患者", "13900139001");
        var detail = recordService.create(recordWithTeeth(p, List.of(
                new RecordToothCommand("46", "龋齿", "咬合面深龋"),
                new RecordToothCommand("36", "已充填", null),
                new RecordToothCommand("11", "冠修复", "全瓷冠"))));

        assertThat(detail.teeth()).hasSize(3);
        // 排序是牙位数值序，不是用户点击顺序
        assertThat(detail.teeth()).extracting("toothCode").containsExactly("11", "36", "46");
        assertThat(detail.record().getToothPositions()).isEqualTo("11,36,46");

        List<MedicalRecord> hit = recordService.list(p.getId(), null, "36");
        assertThat(hit).hasSize(1);
        assertThat(hit.get(0).getId()).isEqualTo(detail.record().getId());

        // 同一患者其他牙位不应被查出来
        assertThat(recordService.list(p.getId(), null, "47")).isEmpty();
    }

    @Test
    @DisplayName("牙位：草稿重复保存整体替换，不会残留上一次的牙位")
    void toothReplaceOnUpdate() {
        // 139 0000 9002：种子档案里 13900139002 属于陈建国，手机号唯一后需换一个未被占用的号码
        ClinicPatient p = newPatient("牙位替换患者", "13900009002");
        var created = recordService.create(recordWithTeeth(p, List.of(
                new RecordToothCommand("46", "龋齿", null))));
        var updated = recordService.update(created.record().getId(), recordWithTeeth(p, List.of(
                new RecordToothCommand("36", "缺失", null),
                new RecordToothCommand("37", "种植牙", "2024 年种植"))));

        assertThat(updated.teeth()).extracting("toothCode").containsExactly("36", "37");
        assertThat(updated.record().getToothPositions()).isEqualTo("36,37");

        var cleared = recordService.update(created.record().getId(), recordWithTeeth(p, null));
        assertThat(cleared.teeth()).isEmpty();
        assertThat(cleared.record().getToothPositions()).isNull();
    }

    @Test
    @DisplayName("牙位：非法 FDI、重复牙位、越界状况都被拒绝")
    void toothValidation() {
        ClinicPatient p = newPatient("牙位校验患者", "13900139003");

        assertThatThrownBy(() -> recordService.create(recordWithTeeth(p, List.of(
                new RecordToothCommand("99", "龋齿", null)))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("象限不合法");

        assertThatThrownBy(() -> recordService.create(recordWithTeeth(p, List.of(
                new RecordToothCommand("36", "龋齿", null),
                new RecordToothCommand("36", "缺失", null)))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("重复");

        assertThatThrownBy(() -> recordService.create(recordWithTeeth(p, List.of(
                new RecordToothCommand("36", "随便写的", null)))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不在可选范围");

        // 乳牙象限第二位只能是 1-5：56 不存在的牙
        assertThatThrownBy(() -> recordService.create(recordWithTeeth(p, List.of(
                new RecordToothCommand("56", "龋齿", null)))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("乳牙");

        assertThatThrownBy(() -> recordService.create(recordWithTeeth(p, List.of(
                new RecordToothCommand("3b", "龋齿", null)))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("两位 FDI");
    }

    @Test
    @DisplayName("牙位：定稿病历的牙位一同锁定")
    void toothLockedAfterFinalize() {
        ClinicPatient p = newPatient("牙位锁定患者", "13900139004");
        var created = recordService.create(recordWithTeeth(p, List.of(
                new RecordToothCommand("46", "龋齿", null))));
        recordService.finalize(created.record().getId());

        assertThatThrownBy(() -> recordService.update(created.record().getId(), recordWithTeeth(p, List.of(
                new RecordToothCommand("36", "缺失", null)))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("只有草稿");
    }

    @Test
    @DisplayName("影像：JPEG 按真实内容识别类型，落在患者目录下并可读回")
    void uploadJpeg() throws Exception {
        ClinicPatient p = newPatient("影像患者", "13900139005");
        byte[] jpeg = jpegBytes();
        var view = attachmentService.upload(
                new MockMultipartFile("file", "全景片.jpg", "text/html", jpeg),
                p.getId(), null, "PANORAMIC");

        // 客户端声称 text/html，服务端必须按文件头判定成 image/jpeg
        assertThat(view.contentType()).isEqualTo("image/jpeg");
        assertThat(view.previewable()).isTrue();
        assertThat(view.sizeBytes()).isEqualTo(jpeg.length);
        assertThat(view.fileName()).isEqualTo("全景片.jpg");

        var file = attachmentService.load(view.id());
        assertThat(file.size()).isEqualTo(jpeg.length);
        try (var in = file.stream()) {
            assertThat(in.readAllBytes()).isEqualTo(jpeg);
        }
        assertThat(attachmentService.list(p.getId(), null)).hasSize(1);
    }

    @Test
    @DisplayName("影像：HTML 改名成 .jpg 会被拒绝，不会变成存储型 XSS")
    void rejectDisguisedHtml() {
        ClinicPatient p = newPatient("伪装文件患者", "13900139006");
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> attachmentService.upload(
                new MockMultipartFile("file", "x.jpg", "image/jpeg", html), p.getId(), null, "XRAY"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("只支持");
    }

    @Test
    @DisplayName("影像：PDF 与 DICOM 可入库，DICOM 不标记为可预览")
    void uploadPdfAndDicom() {
        ClinicPatient p = newPatient("DICOM 患者", "13900139007");
        byte[] pdf = "%PDF-1.4\n%test\n".getBytes(StandardCharsets.UTF_8);
        var pdfView = attachmentService.upload(
                new MockMultipartFile("file", "报告.pdf", "application/octet-stream", pdf),
                p.getId(), null, "OTHER");
        assertThat(pdfView.contentType()).isEqualTo("application/pdf");
        assertThat(pdfView.previewable()).isFalse();

        byte[] dcm = new byte[200];
        Arrays.fill(dcm, (byte) 0);
        dcm[128] = 'D';
        dcm[129] = 'I';
        dcm[130] = 'C';
        dcm[131] = 'M';
        var dcmView = attachmentService.upload(
                new MockMultipartFile("file", "cbct.dcm", "application/dicom", dcm),
                p.getId(), null, "CBCT");
        assertThat(dcmView.contentType()).isEqualTo("application/dicom");
        assertThat(dcmView.previewable()).isFalse();
        assertThat(dcmView.category()).isEqualTo("CBCT");
    }

    @Test
    @DisplayName("影像：挂在别人病历上被拒绝，删除是软删且列表立即不可见")
    void attachmentScopeAndSoftDelete() {
        ClinicPatient a = newPatient("影像患者甲", "13900139008");
        ClinicPatient b = newPatient("影像患者乙", "13900139009");
        var recordOfA = recordService.create(recordWithTeeth(a, List.of(
                new RecordToothCommand("46", "龋齿", null))));

        assertThatThrownBy(() -> attachmentService.upload(
                new MockMultipartFile("file", "a.jpg", "image/jpeg", jpegBytes()),
                b.getId(), recordOfA.record().getId(), "XRAY"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不属于所选患者");

        var view = attachmentService.upload(
                new MockMultipartFile("file", "a.jpg", "image/jpeg", jpegBytes()),
                a.getId(), recordOfA.record().getId(), "XRAY");
        assertThat(attachmentService.list(a.getId(), recordOfA.record().getId())).hasSize(1);

        attachmentService.delete(view.id());
        assertThat(attachmentService.list(a.getId(), recordOfA.record().getId())).isEmpty();
        assertThatThrownBy(() -> attachmentService.load(view.id()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不存在或已删除");
    }

    private static byte[] jpegBytes() {
        // 最小可用 JPEG 头：FFD8FF + 填充，哨兵只关心魔数
        byte[] b = new byte[64];
        b[0] = (byte) 0xFF;
        b[1] = (byte) 0xD8;
        b[2] = (byte) 0xFF;
        for (int i = 3; i < b.length; i++) {
            b[i] = (byte) 0x20;
        }
        return b;
    }
}
