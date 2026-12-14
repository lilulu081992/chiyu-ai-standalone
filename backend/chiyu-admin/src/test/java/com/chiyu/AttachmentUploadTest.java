package com.chiyu;

import com.chiyu.clinic.AttachmentService;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 影像上传链路：体积上限、空文件、类型校验、去重与批量。
 * <p>
 * 背景：Spring Boot 的 multipart 默认只允许 1MB/文件，一张全景片就会在进 Controller
 * 之前被挡掉，前端只看到「服务内部错误」。这里的用例把这个配置钉死，
 * 以后谁删了 application-common.yml 里的 multipart 段，测试立刻红。
 */
@SpringBootTest(properties = "chiyu.storage.root=target/test-uploads")
@ActiveProfiles("local")
@Transactional
class AttachmentUploadTest {

    @Autowired private ClinicPatientService patientService;
    @Autowired private AttachmentService attachmentService;
    @Autowired private MultipartProperties multipartProperties;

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

    /** 造一张合法 JPEG 头 + 指定填充长度，模拟真实大小的片子。 */
    private byte[] jpegOfSize(int size) {
        byte[] b = new byte[Math.max(size, 4)];
        b[0] = (byte) 0xFF;
        b[1] = (byte) 0xD8;
        b[2] = (byte) 0xFF;
        b[3] = (byte) 0xE0;
        for (int i = 4; i < b.length; i++) {
            b[i] = (byte) (i % 251);
        }
        return b;
    }

    private MockMultipartFile jpeg(String name, byte[] bytes) {
        return new MockMultipartFile("file", name, "image/jpeg", bytes);
    }

    @Test
    @DisplayName("上传上限：multipart 允许 20MB，足够放下一张全景片")
    void multipartLimitIsLargeEnough() {
        assertThat(multipartProperties.getMaxFileSize()).isGreaterThanOrEqualTo(DataSize.ofMegabytes(20));
        assertThat(multipartProperties.getMaxRequestSize()).isGreaterThanOrEqualTo(DataSize.ofMegabytes(20));
    }

    @Test
    @DisplayName("上传：2MB 的片子能正常入库并读回等长的字节流")
    void uploadTwoMegabyteImage() throws Exception {
        ClinicPatient p = newPatient("大影像患者", "13900139101");
        byte[] bytes = jpegOfSize(2 * 1024 * 1024);

        var view = attachmentService.upload(jpeg("全景片.jpg", bytes), p.getId(), null, "PANORAMIC");

        assertThat(view.sizeBytes()).isEqualTo(bytes.length);
        assertThat(view.contentType()).isEqualTo("image/jpeg");
        try (var in = attachmentService.load(view.id()).stream()) {
            assertThat(in.readAllBytes()).hasSize(bytes.length);
        }
    }

    @Test
    @DisplayName("上传：空文件被拒，提示可操作而不是 500")
    void rejectEmptyFile() {
        ClinicPatient p = newPatient("空文件患者", "13900139102");

        assertThatThrownBy(() -> attachmentService.upload(
                new MockMultipartFile("file", "empty.jpg", "image/jpeg", new byte[0]),
                p.getId(), null, "XRAY"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("空的");
    }

    @Test
    @DisplayName("上传：超限报出实际大小与上限，不再只说『服务内部错误』")
    void rejectOversize() {
        ClinicPatient p = newPatient("超限患者", "13900139103");
        // 用 1MB 上限的临时实例，避免真的造 20MB 数据
        AttachmentService small = new AttachmentService(
                null, null, null, null, null, 1024 * 1024);
        byte[] bytes = jpegOfSize(1024 * 1024 + 1024);

        assertThatThrownBy(() -> small.upload(jpeg("cbct.jpg", bytes), p.getId(), null, "CBCT"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("文件太大")
                .hasMessageContaining("1MB");
    }

    @Test
    @DisplayName("上传：同一份片子重复提交，只留一条记录并标记为重复")
    void deduplicateSameContent() {
        ClinicPatient p = newPatient("去重患者", "13900139104");
        byte[] bytes = jpegOfSize(2048);

        var first = attachmentService.upload(jpeg("根尖片.jpg", bytes), p.getId(), null, "XRAY");
        var second = attachmentService.upload(jpeg("根尖片.jpg", bytes), p.getId(), null, "XRAY");

        assertThat(first.duplicated()).isFalse();
        assertThat(second.duplicated()).isTrue();
        assertThat(second.id()).isEqualTo(first.id());
        assertThat(attachmentService.list(p.getId(), null)).hasSize(1);
    }

    @Test
    @DisplayName("上传：文件名里的目录与控制字符被清掉，后缀对齐真实类型")
    void sanitizeFileName() {
        ClinicPatient p = newPatient("文件名患者", "13900139105");
        byte[] bytes = jpegOfSize(1024);

        var view = attachmentService.upload(
                jpeg("../../etc/pa\nsswd.jpeg", bytes), p.getId(), null, "OTHER");

        // .jpeg 归一成 .jpg；路径前缀与控制字符（换行）都不能保留
        assertThat(view.fileName()).isEqualTo("passwd.jpg");
    }

    @Test
    @DisplayName("上传：只把后缀写成 .dcm 的垃圾文件进不来")
    void rejectFakeDicom() {
        ClinicPatient p = newPatient("假 DICOM 患者", "13900139106");
        byte[] junk = "this is not a dicom file".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> attachmentService.upload(
                new MockMultipartFile("file", "fake.dcm", "application/dicom", junk),
                p.getId(), null, "CBCT"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("只支持");
    }

    @Test
    @DisplayName("批量上传：坏文件只记原因，好文件照常入库")
    void batchPartialFailure() {
        ClinicPatient p = newPatient("批量患者", "13900139107");
        byte[] good = jpegOfSize(4096);
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);

        var result = attachmentService.uploadBatch(List.of(
                jpeg("a.jpg", good),
                new MockMultipartFile("files", "b.jpg", "image/jpeg", html),
                jpeg("c.jpg", good)), p.getId(), null, "PHOTO");

        assertThat(result.total()).isEqualTo(3);
        assertThat(result.success()).isEqualTo(1);      // a/c 内容相同，第二份按重复跳过
        assertThat(result.duplicated()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(1);
        assertThat(result.failures().get(0).fileName()).isEqualTo("b.jpg");
        assertThat(result.failures().get(0).message()).contains("只支持");
        assertThat(attachmentService.list(p.getId(), null)).hasSize(1);
    }

    @Test
    @DisplayName("批量上传：一次超过 10 个文件被拒")
    void batchTooManyFiles() {
        ClinicPatient p = newPatient("文件太多患者", "13900139108");
        MockMultipartFile[] files = new MockMultipartFile[11];
        for (int i = 0; i < files.length; i++) {
            files[i] = jpeg("f" + i + ".jpg", jpegOfSize(256));
        }

        assertThatThrownBy(() -> attachmentService.uploadBatch(
                java.util.Arrays.<org.springframework.web.multipart.MultipartFile>asList(files),
                p.getId(), null, "OTHER"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("最多上传");
    }
}
