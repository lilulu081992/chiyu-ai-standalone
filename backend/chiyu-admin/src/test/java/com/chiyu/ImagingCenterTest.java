package com.chiyu;

import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ImagingAnnotation;
import com.chiyu.domain.ImagingReport;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ImagingCommands.AnnotationBatch;
import com.chiyu.dto.ImagingCommands.AnnotationCommand;
import com.chiyu.dto.ImagingCommands.ReportCommand;
import com.chiyu.imaging.ImagingService;
import com.chiyu.imaging.ImagingService.StudyDetail;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v30 影像中心回归测试。
 * <p>
 * 验证的是链路自洽而不是 CRUD：片子归档 → 标注覆盖 → 报告草稿/定稿 → 列表与统计同步。
 * 特别是「定稿才把检查单从待出报告移走」，这条链路断了就会出现
 * 「报告已定稿但列表还显示待出报告」的错位。
 */
@SpringBootTest(properties = "chiyu.storage.root=target/test-uploads")
@ActiveProfiles("local")
@Transactional
class ImagingCenterTest {

    @Autowired private ClinicPatientService patientService;
    @Autowired private ImagingService imagingService;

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
                LocalDate.of(1992, 3, 6), null, null, null, null, null,
                "自然到店", null, null, "成人", null));
    }

    /** 合法 JPEG 头 + 填充，够通过文件头嗅探即可。 */
    private MockMultipartFile jpeg(String name) {
        byte[] b = new byte[2048];
        b[0] = (byte) 0xFF;
        b[1] = (byte) 0xD8;
        b[2] = (byte) 0xFF;
        b[3] = (byte) 0xE0;
        for (int i = 4; i < b.length; i++) {
            b[i] = (byte) (i % 251);
        }
        return new MockMultipartFile("file", name, "image/jpeg", b);
    }

    @Test
    @DisplayName("上传影像后进入待出报告列表，类型与患者筛选都命中")
    void uploadThenList() {
        ClinicPatient p = newPatient("影像测试甲", "13900009001");
        long before = imagingService.stats().total();

        StudyDetail d = imagingService.create(p.getId(), null, jpeg("panoramic.jpg"),
                "PANORAMIC", LocalDate.now(), "全口", "ProMax", "初诊全景");
        assertThat(d.study().patientName()).isEqualTo("影像测试甲");
        assertThat(d.study().status()).isEqualTo("WAITING");
        assertThat(d.study().fileName()).isEqualTo("panoramic.jpg");
        assertThat(imagingService.stats().total()).isEqualTo(before + 1);

        List<ImagingService.StudyView> hit = imagingService.list(p.getId(), "PANORAMIC", null, null, null, null);
        assertThat(hit).extracting(ImagingService.StudyView::id).contains(d.study().id());
        // 类型不对时不能命中，避免筛选条件被忽略还看着"有结果"
        assertThat(imagingService.list(p.getId(), "CEPH", null, null, null, null)).isEmpty();
        assertThat(imagingService.list(null, null, "WAITING", "影像测试甲", null, null))
                .extracting(ImagingService.StudyView::id).contains(d.study().id());
    }

    @Test
    @DisplayName("标注按整份覆盖保存，不会越存越多")
    void annotationsReplaceAll() {
        ClinicPatient p = newPatient("影像测试乙", "13900009002");
        StudyDetail d = imagingService.create(p.getId(), null, jpeg("a.jpg"),
                "INTRAORAL", LocalDate.now(), null, null, null);

        imagingService.saveAnnotations(d.study().id(), new AnnotationBatch(List.of(
                new AnnotationCommand("TEXT", "36 近中龋", "{\"points\":[{\"x\":0.3,\"y\":0.4}]}", "#f04438"),
                new AnnotationCommand("DISTANCE", "12 px", "{\"points\":[{\"x\":0.2,\"y\":0.2},{\"x\":0.5,\"y\":0.5}]}", null))));
        assertThat(imagingService.annotations(d.study().id())).hasSize(2);

        imagingService.saveAnnotations(d.study().id(), new AnnotationBatch(List.of(
                new AnnotationCommand("RECT", "关注区", "{\"points\":[{\"x\":0.1,\"y\":0.1},{\"x\":0.4,\"y\":0.4}]}", "#00a") )));
        List<ImagingAnnotation> left = imagingService.annotations(d.study().id());
        assertThat(left).hasSize(1);
        assertThat(left.get(0).getAnnoType()).isEqualTo("RECT");
        // 非法颜色归一成默认色，而不是把脏数据写进库
        assertThat(left.get(0).getColor()).isEqualTo("#f04438");
    }

    @Test
    @DisplayName("报告草稿不定稿、定稿推进状态，定稿必须有诊断意见")
    void reportDraftAndFinalize() {
        ClinicPatient p = newPatient("影像测试丙", "13900009003");
        StudyDetail d = imagingService.create(p.getId(), null, jpeg("c.jpg"),
                "CEPH", LocalDate.now(), "头颅侧位", null, null);

        ImagingReport draft = imagingService.saveReport(d.study().id(),
                new ReportCommand("骨性 II 类倾向", null, null, "王医生", false));
        assertThat(draft.getStatus()).isEqualTo("DRAFT");
        assertThat(imagingService.detail(d.study().id()).study().status()).isEqualTo("WAITING");

        assertThatThrownBy(() -> imagingService.saveReport(d.study().id(),
                new ReportCommand("骨性 II 类倾向", null, null, "王医生", true)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("诊断意见");

        ImagingReport fin = imagingService.saveReport(d.study().id(),
                new ReportCommand("骨性 II 类倾向", "建议正畸评估", "3 个月后复诊", "王医生", true));
        assertThat(fin.getStatus()).isEqualTo("FINAL");
        assertThat(fin.getReportedAt()).isNotNull();
        StudyDetail after = imagingService.detail(d.study().id());
        assertThat(after.study().status()).isEqualTo("REPORTED");
        assertThat(after.study().reportFinal()).isTrue();
        assertThat(imagingService.list(p.getId(), null, "REPORTED", null, null, null)).hasSize(1);
    }

    @Test
    @DisplayName("删除后列表与详情都不可见，重复删除给出明确 404")
    void softDelete() {
        ClinicPatient p = newPatient("影像测试丁", "13900009004");
        StudyDetail d = imagingService.create(p.getId(), null, jpeg("d.jpg"),
                "OTHER", LocalDate.now(), null, null, null);
        Long id = d.study().id();

        imagingService.delete(id);
        assertThat(imagingService.list(p.getId(), null, null, null, null, null)).isEmpty();
        assertThatThrownBy(() -> imagingService.detail(id))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已删除");
        assertThatThrownBy(() -> imagingService.delete(id)).isInstanceOf(BizException.class);
    }
}
