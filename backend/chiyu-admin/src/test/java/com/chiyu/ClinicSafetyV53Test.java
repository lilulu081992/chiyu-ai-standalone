package com.chiyu;

import com.chiyu.clinic.BillingService;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.ConsentService;
import com.chiyu.clinic.OralExamService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ConsentDocument;
import com.chiyu.domain.ConsentTemplate;
import com.chiyu.domain.FollowUpTask;
import com.chiyu.dto.ClinicCommands.BillCommand;
import com.chiyu.dto.ClinicCommands.BillItemCommand;
import com.chiyu.dto.ClinicCommands.ConsentSignCommand;
import com.chiyu.dto.ClinicCommands.OralExamCommand;
import com.chiyu.dto.ClinicCommands.OralExamFindingCommand;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.PayCommand;
import com.chiyu.ops.FollowUpService;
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
 * 第八轮（诊所业务视角）：复查自动生成回访、医保支付方式、同意书真实签署。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class ClinicSafetyV53Test {

    @Autowired private OralExamService oralExamService;
    @Autowired private FollowUpService followUpService;
    @Autowired private BillingService billingService;
    @Autowired private ConsentService consentService;
    @Autowired private ClinicPatientService patientService;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ClinicPatient patient(String name) {
        String phone = "137" + String.format("%08d", Math.abs(System.nanoTime() % 100_000_000L));
        return patientService.create(new PatientCommand(null, name, phone, "女",
                LocalDate.of(1990, 3, 7), "110101199003072316", "测试路 2 号",
                "青霉素过敏", null, "高血压", "朋友介绍", null, "成人", "v53 测试", null));
    }

    @Test
    @DisplayName("E9：口腔检查填了下次复查，自动生成一条回访任务，重复保存不重复生成")
    void oralExamCreatesRecallTaskOnce() {
        ClinicPatient p = patient("复查联动患者");
        LocalDate due = LocalDate.now().plusDays(30);
        oralExamService.create(p.getId(), new OralExamCommand(LocalDate.now(), 3001L, "李主任",
                "良好", due, "定期复查", List.of(new OralExamFindingCommand("36", "龋", "中等",
                        null, null, null, null, null, null, null))));
        List<FollowUpTask> tasks = followUpService.tasks(null, null, null, null).stream()
                .filter(t -> p.getId().equals(t.getClinicPatientId())
                        && OralExamService.RECALL_PROJECT.equals(t.getProjectName())).toList();
        assertThat(tasks).hasSize(1);
        assertThat(tasks.get(0).getDueDate()).isEqualTo(due);
        assertThat(tasks.get(0).getStatus()).isEqualTo("PENDING");

        oralExamService.create(p.getId(), new OralExamCommand(LocalDate.now(), 3001L, "李主任",
                "一般", due, null, List.of()));
        assertThat(followUpService.tasks(null, null, null, null).stream()
                .filter(t -> p.getId().equals(t.getClinicPatientId())
                        && OralExamService.RECALL_PROJECT.equals(t.getProjectName())).count()).isEqualTo(1);
    }

    @Test
    @DisplayName("E16：医保统筹 / 个人账户可作为支付方式，非法方式仍被拒绝")
    void medicalInsurancePaymentMethods() {
        ClinicPatient p = patient("医保结算患者");
        BillingService.BillDetail detail = billingService.createManual(new BillCommand(p.getId(), null,
                BigDecimal.ZERO, "医保测试",
                List.of(new BillItemCommand("补牙", BigDecimal.ONE, new BigDecimal("300"))), null, null));
        Bill bill = detail.bill();
        billingService.pay(bill.getId(), new PayCommand(new BigDecimal("200"), "MEDICAID", null, "医保统筹"));
        billingService.pay(bill.getId(), new PayCommand(new BigDecimal("100"), "MEDICAID_ACCOUNT", null, "个人账户"));
        assertThat(billingService.detail(bill.getId()).bill().getStatus()).isEqualTo("PAID");
        assertThat(billingService.detail(bill.getId()).payments())
                .extracting(x -> x.getMethod()).containsExactlyInAnyOrder("MEDICAID", "MEDICAID_ACCOUNT");

        BillingService.BillDetail other = billingService.createManual(new BillCommand(p.getId(), null,
                BigDecimal.ZERO, "非法方式", List.of(new BillItemCommand("检查", BigDecimal.ONE, BigDecimal.ONE)), null, null));
        assertThatThrownBy(() -> billingService.pay(other.bill().getId(),
                new PayCommand(BigDecimal.ONE, "BITCOIN", null, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("支付方式不合法");
    }

    @Test
    @DisplayName("E10：电子签必须有签名图；签署时回填患者姓名、诊断、牙位、医师与时间")
    void consentSignFillsBlanksAndRequiresSignature() {
        ClinicPatient p = patient("签署患者");
        ConsentTemplate template = consentService.templates().stream()
                .filter(t -> t.getContent() != null && t.getContent().contains("拟拔除牙位")).findFirst().orElseThrow();

        assertThatThrownBy(() -> consentService.sign(new ConsentSignCommand(template.getId(), p.getId(),
                null, null, "ELECTRONIC", null, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("手写签名");

        ConsentDocument doc = consentService.sign(new ConsentSignCommand(template.getId(), p.getId(),
                null, null, "ELECTRONIC", "/api/v1/clinic/attachments/9/file", "电子签",
                "36 慢性根尖周炎", "36", "李主任"));
        assertThat(doc.getContent()).contains("患者姓名：签署患者");
        assertThat(doc.getContent()).contains("诊断：36 慢性根尖周炎");
        assertThat(doc.getContent()).contains("拟拔除牙位：36");
        assertThat(doc.getContent()).contains("签署医师：李主任").contains("电子签署");
        assertThat(doc.getContent()).doesNotContain("患者姓名：____");
    }
}
