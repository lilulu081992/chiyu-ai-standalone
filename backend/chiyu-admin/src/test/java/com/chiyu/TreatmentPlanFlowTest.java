package com.chiyu;

import com.chiyu.clinic.BillingService;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.TreatmentPlanService;
import com.chiyu.clinic.TreatmentPlanService.PlanDetail;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.TreatmentPlan;
import com.chiyu.domain.TreatmentPlanPayment;
import com.chiyu.dto.ClinicCommands.BillCommand;
import com.chiyu.dto.ClinicCommands.BillItemCommand;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.PayCommand;
import com.chiyu.dto.TreatmentPlanCommands.BillLinkCommand;
import com.chiyu.dto.TreatmentPlanCommands.ItemCommand;
import com.chiyu.dto.TreatmentPlanCommands.PaymentCommand;
import com.chiyu.dto.TreatmentPlanCommands.PlanCommand;
import com.chiyu.dto.TreatmentPlanCommands.StageCommand;
import com.chiyu.dto.TreatmentPlanCommands.WaiveCommand;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 治疗计划：验证三件会出生产事故的事——总价不被前端伪造、分期必须对得上账、
 * 核销必须落到真实收费单且租户之间串不了数据。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class TreatmentPlanFlowTest {

    @Autowired private TreatmentPlanService planService;
    @Autowired private ClinicPatientService patientService;
    @Autowired private BillingService billingService;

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
                LocalDate.of(1990, 1, 1), null, null, null, null, null,
                "朋友圈", null, "成人", "v19 测试", null));
    }

    /** 两阶段、四项、三期，总价 12800 = 500 + 7300 + 5000 */
    private PlanCommand command(Long patientId) {
        return new PlanCommand(patientId, "36 种植修复", "36 缺失", 2001L, "王医生",
                LocalDate.now(), LocalDate.now().plusDays(120), "演示",
                List.of(
                        new StageCommand("一期植入", LocalDate.now().plusDays(7), null, List.of(
                                new ItemCommand("种植体", "36", BigDecimal.ONE, new BigDecimal("9800"), null),
                                new ItemCommand("骨粉骨膜", "36", BigDecimal.ONE, new BigDecimal("1200"), null))),
                        new StageCommand("二期戴冠", LocalDate.now().plusDays(90), null, List.of(
                                new ItemCommand("全瓷冠", "36", BigDecimal.ONE, new BigDecimal("1800"), null)))),
                List.of(
                        new PaymentCommand("定金", LocalDate.now(), new BigDecimal("500"), null),
                        new PaymentCommand("二期款", LocalDate.now().plusDays(80), new BigDecimal("7300"), null),
                        new PaymentCommand("尾款", LocalDate.now().plusDays(120), new BigDecimal("5000"), null)));
    }

    @Test
    @DisplayName("创建：总价与牙位由明细派生，前端传的汇总不可信")
    void createComputesTotalFromItems() {
        ClinicPatient p = patient("方案患者", "13800138301");
        PlanDetail detail = planService.create(command(p.getId()));

        assertThat(detail.plan().getTotalAmount()).isEqualByComparingTo("12800");
        assertThat(detail.plan().getStatus()).isEqualTo("DRAFT");
        assertThat(detail.plan().getToothPositions()).isEqualTo("36");
        assertThat(detail.stages()).extracting("seq").containsExactly(1, 2);
        assertThat(detail.payments()).extracting("seq").containsExactly(1, 2, 3);
        assertThat(detail.items()).extracting("amount")
                .containsExactly(new BigDecimal("9800.00"), new BigDecimal("1200.00"), new BigDecimal("1800.00"));
    }

    @Test
    @DisplayName("校验：分期合计不等于总价、非法牙位都被拒绝")
    void rejectsBrokenInstallmentsAndToothCodes() {
        ClinicPatient p = patient("校验患者", "13800138302");
        PlanCommand wrongSum = new PlanCommand(p.getId(), "金额不符", null, null, null, null, null, null,
                List.of(new StageCommand("一期", null, null, List.of(
                        new ItemCommand("种植体", "36", BigDecimal.ONE, new BigDecimal("9800"), null)))),
                List.of(new PaymentCommand("定金", null, new BigDecimal("500"), null)));
        assertThatThrownBy(() -> planService.create(wrongSum))
                .isInstanceOf(BizException.class).hasMessageContaining("必须等于方案总价");

        PlanCommand badTooth = new PlanCommand(p.getId(), "牙位非法", null, null, null, null, null, null,
                List.of(new StageCommand("一期", null, null, List.of(
                        new ItemCommand("种植体", "99", BigDecimal.ONE, new BigDecimal("9800"), null)))),
                List.of(new PaymentCommand("全款", null, new BigDecimal("9800"), null)));
        assertThatThrownBy(() -> planService.create(badTooth))
                .isInstanceOf(BizException.class).hasMessageContaining("象限不合法");
    }

    @Test
    @DisplayName("编辑：草稿可整体改写，启用后结构锁定")
    void draftEditableActiveLocked() {
        ClinicPatient p = patient("编辑患者", "13800138303");
        PlanDetail created = planService.create(command(p.getId()));
        Long planId = created.plan().getId();

        PlanCommand revised = new PlanCommand(p.getId(), "36 种植修复（改价）", null, null, null, null, null, null,
                List.of(new StageCommand("一期", null, null, List.of(
                        new ItemCommand("种植体", "36", BigDecimal.ONE, new BigDecimal("13000"), null)))),
                List.of(new PaymentCommand("全款", null, new BigDecimal("13000"), null)));
        PlanDetail updated = planService.update(planId, revised);
        assertThat(updated.plan().getTotalAmount()).isEqualByComparingTo("13000");
        assertThat(updated.stages()).hasSize(1);
        assertThat(updated.payments()).hasSize(1);

        assertThat(planService.changeStatus(planId, "ACTIVE").getStatus()).isEqualTo("ACTIVE");
        assertThatThrownBy(() -> planService.update(planId, revised))
                .isInstanceOf(BizException.class).hasMessageContaining("只有草稿");
    }

    @Test
    @DisplayName("核销：收费单已收不足被拒；足额后核销成功，撤销后回落")
    void paymentMustLinkToRealBill() {
        ClinicPatient p = patient("核销患者", "13800138304");
        PlanDetail created = planService.create(command(p.getId()));
        Long planId = created.plan().getId();
        planService.changeStatus(planId, "ACTIVE");
        Long first = created.payments().get(0).getId();

        var bill = billingService.createManual(new BillCommand(p.getId(), null, BigDecimal.ZERO, null,
                List.of(new BillItemCommand("种植定金", BigDecimal.ONE, new BigDecimal("500")))));
        Long billId = bill.bill().getId();
        billingService.pay(billId, new PayCommand(new BigDecimal("200"), "CASH", null, null));

        assertThatThrownBy(() -> planService.markPaid(planId, first, billId))
                .isInstanceOf(BizException.class).hasMessageContaining("已收金额不足");

        billingService.pay(billId, new PayCommand(new BigDecimal("300"), "CASH", null, null));
        TreatmentPlanPayment paid = planService.markPaid(planId, first, billId);
        assertThat(paid.getStatus()).isEqualTo("PAID");
        assertThat(paid.getBillId()).isEqualTo(billId);
        assertThat(planService.detail(planId).plan().getPaidAmount()).isEqualByComparingTo("500");

        planService.unpay(planId, first);
        assertThat(planService.detail(planId).plan().getPaidAmount()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("完成：阶段未做完或收款未结清都不允许结束方案")
    void completionGuards() {
        ClinicPatient p = patient("结案患者", "13800138305");
        PlanDetail created = planService.create(command(p.getId()));
        Long planId = created.plan().getId();
        planService.changeStatus(planId, "ACTIVE");

        assertThatThrownBy(() -> planService.changeStatus(planId, "COMPLETED"))
                .isInstanceOf(BizException.class).hasMessageContaining("还有阶段未完成");

        for (var stage : created.stages()) {
            planService.setStageStatus(planId, stage.getId(), "DONE");
        }
        assertThatThrownBy(() -> planService.changeStatus(planId, "COMPLETED"))
                .isInstanceOf(BizException.class).hasMessageContaining("还有收款未核销");

        for (TreatmentPlanPayment payment : created.payments()) {
            var bill = billingService.createManual(new BillCommand(p.getId(), null, BigDecimal.ZERO, null,
                    List.of(new BillItemCommand(payment.getName(), BigDecimal.ONE, payment.getAmount()))));
            billingService.pay(bill.bill().getId(),
                    new PayCommand(payment.getAmount(), "CASH", null, null));
            planService.markPaid(planId, payment.getId(), bill.bill().getId());
        }
        planService.setStageStatus(planId, created.stages().get(1).getId(), "DONE");
        assertThat(planService.changeStatus(planId, "COMPLETED").getStatus()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("豁免：不能重复豁免；租户隔离：别店看不到本店方案")
    void waiveAndTenantIsolation() {
        ClinicPatient p = patient("权限患者", "13800138306");
        PlanDetail created = planService.create(command(p.getId()));
        Long planId = created.plan().getId();
        planService.changeStatus(planId, "ACTIVE");
        Long first = created.payments().get(0).getId();

        planService.waive(planId, first, new WaiveCommand("老客户减免"));
        assertThat(planService.detail(planId).payments().get(0).getStatus()).isEqualTo("WAIVED");
        assertThatThrownBy(() -> planService.waive(planId, first, new WaiveCommand("再来一次")))
                .isInstanceOf(BizException.class);

        TenantContext.set(1002L);
        assertThatThrownBy(() -> planService.detail(planId))
                .isInstanceOf(BizException.class).hasMessageContaining("不存在");
        assertThat(planService.list(null, null)).noneMatch(plan -> plan.getId().equals(planId));
        TenantContext.set(1001L);

        // 核销也必须限定在方案所属患者，串患者收费单直接拒绝
        ClinicPatient other = patient("别家患者", "13800138307");
        var bill = billingService.createManual(new BillCommand(other.getId(), null, BigDecimal.ZERO, null,
                List.of(new BillItemCommand("检查", BigDecimal.ONE, new BigDecimal("500")))));
        billingService.pay(bill.bill().getId(), new PayCommand(new BigDecimal("500"), "CASH", null, null));
        TreatmentPlan plan = planService.detail(planId).plan();
        assertThat(plan.getClinicPatientId()).isEqualTo(p.getId());
        // first 已豁免，用第二期试串患者
        assertThatThrownBy(() -> planService.markPaid(planId, created.payments().get(1).getId(),
                new BillLinkCommand(bill.bill().getId()).billId()))
                .isInstanceOf(BizException.class).hasMessageContaining("不属于本方案的患者");
    }
}
