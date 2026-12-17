package com.chiyu;

import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.ConsentService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ConsentDocument;
import com.chiyu.domain.ConsentTemplate;
import com.chiyu.dto.ClinicCommands.ConsentSignCommand;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 同意书签名图与作废留痕：签名地址校验、正文快照不被覆盖、作废时间可追溯。 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class ConsentSignatureTest {

    @Autowired private ConsentService consentService;
    @Autowired private ClinicPatientService patientService;

    @BeforeEach
    void setUp() {
        TenantContext.set(1002L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ClinicPatient patient(String phone) {
        return patientService.create(new PatientCommand(null, "同意书患者", phone, "男",
                LocalDate.of(1988, 8, 8), null, null, null, null, null,
                "到店", null, "成人", "v45 同意书测试", null));
    }

    @Test
    @DisplayName("签署可存签名图地址，正文以模板快照为准，作废写入作废时间")
    void signsWithSignatureAndVoidsWithTimestamp() {
        ClinicPatient p = patient("13900000511");
        ConsentTemplate template = consentService.templates().stream().findFirst().orElseThrow();

        ConsentDocument doc = consentService.sign(new ConsentSignCommand(template.getId(), p.getId(),
                null, "张三", "ELECTRONIC", "https://cdn.example.com/sign/1001.png", "术中签字"));

        assertThat(doc.getStatus()).isEqualTo("SIGNED");
        assertThat(doc.getSignatureUrl()).isEqualTo("https://cdn.example.com/sign/1001.png");
        // R8-E10：签署时回填患者姓名并附签署信息，文书不再留空白姓名
        assertThat(doc.getContent()).contains("患者姓名：" + p.getName());
        assertThat(doc.getContent()).contains("签署信息").contains("电子签署");
        assertThat(doc.getVoidAt()).isNull();

        ConsentDocument voided = consentService.voidDocument(doc.getId(), "签名图拍错，重新签");
        assertThat(voided.getStatus()).isEqualTo("VOID");
        assertThat(voided.getVoidAt()).isNotNull();
        assertThat(consentService.documents(p.getId())).hasSize(1);
    }

    @Test
    @DisplayName("签名图地址只接受 http(s) 或站内路径，base64 与超长串被拒")
    void rejectsInvalidSignatureUrl() {
        ClinicPatient p = patient("13900000512");
        ConsentTemplate template = consentService.templates().stream().findFirst().orElseThrow();

        assertThatThrownBy(() -> consentService.sign(new ConsentSignCommand(template.getId(), p.getId(),
                null, null, "ELECTRONIC", "data:image/png;base64,AAAA", null)))
                .isInstanceOf(BizException.class).hasMessageContaining("签名图片地址");

        String tooLong = "https://cdn.example.com/" + "a".repeat(500);
        assertThatThrownBy(() -> consentService.sign(new ConsentSignCommand(template.getId(), p.getId(),
                null, null, "ELECTRONIC", tooLong, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("500");

        ConsentDocument paper = consentService.sign(new ConsentSignCommand(template.getId(), p.getId(),
                null, null, "PAPER", null, "纸质件已归档"));
        assertThat(paper.getSignatureUrl()).isNull();
    }
}
