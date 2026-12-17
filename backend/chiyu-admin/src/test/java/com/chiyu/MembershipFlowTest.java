package com.chiyu;

import com.chiyu.clinic.BillingService;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.MembershipService;
import com.chiyu.clinic.MembershipService.MemberProfile;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ChargeItem;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.dto.ClinicCommands.BillCommand;
import com.chiyu.dto.ClinicCommands.BillItemCommand;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.PayCommand;
import com.chiyu.dto.ClinicCommands.RefundCommand;
import com.chiyu.dto.MembershipCommands.RuleCommand;
import com.chiyu.dto.TemplateCommands.ChargeItemCommand;
import com.chiyu.template.TemplateCenterService;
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
 * 会员等级：验证「累计实收 → 自动升级 → 折扣建议」这条链路，
 * 以及最容易被退费打穿的「只升不降」规则。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class MembershipFlowTest {

    private static final long TENANT = 1002L;

    @Autowired private MembershipService membershipService;
    @Autowired private ClinicPatientService patientService;
    @Autowired private TemplateCenterService templateService;
    @Autowired private BillingService billingService;

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ClinicPatient patient(String name, String phone) {
        return patientService.create(new PatientCommand(null, name, phone, "女",
                LocalDate.of(1990, 6, 1), null, null, null, null, null,
                "老客转介绍", null, "成人", "v44 会员测试", null));
    }

    private ChargeItem chargeItem(String code, String name, String price) {
        return templateService.createChargeItem(new ChargeItemCommand(code, name, "修复", "技术", null,
                "自费", "牙", new BigDecimal(price), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, null, null, null, null, null, null, null, true,
                null, null, null));
    }

    /** 开一张手工账单并全额收款，用来把累计实收推过门槛。 */
    private Bill payBill(ClinicPatient p, ChargeItem item, String amount) {
        BillingService.BillDetail created = billingService.createManual(new BillCommand(p.getId(), null,
                BigDecimal.ZERO, "v44 会员测试",
                List.of(new BillItemCommand(item.getId(), null, BigDecimal.ONE, null))));
        Long billId = created.bill().getId();
        billingService.pay(billId, new PayCommand(new BigDecimal(amount), "CASH", null, null));
        return billingService.detail(billId).bill();
    }

    @Test
    @DisplayName("默认三档：新门店不配规则也能用，初始为普通会员")
    void seedsDefaultRulesAndStartsAtNormal() {
        assertThat(membershipService.rules()).hasSize(3);
        ClinicPatient p = patient("会员甲", "13900000501");
        MemberProfile profile = membershipService.profile(p.getId(), new BigDecimal("1000"));
        assertThat(profile.levelCode()).isEqualTo("NORMAL");
        assertThat(profile.discountRate()).isEqualByComparingTo("1.0000");
        assertThat(profile.totalSpent()).isEqualByComparingTo("0");
        assertThat(profile.suggestedDiscount()).isEqualByComparingTo("0");
        assertThat(profile.nextLevelName()).contains("银卡");
        assertThat(profile.amountToNext()).isEqualByComparingTo("3000");
    }

    @Test
    @DisplayName("收款后按累计实收自动升级，退款只减金额不降级")
    void upgradesOnPaymentAndNeverDowngradesOnRefund() {
        ClinicPatient p = patient("会员乙", "13900000502");
        ChargeItem item = chargeItem("V44-A", "种植服务", "3500");

        Bill first = payBill(p, item, "3500");
        ClinicPatient afterFirst = patientService.detail(p.getId());
        assertThat(afterFirst.getMemberLevel()).isEqualTo("SILVER");
        assertThat(afterFirst.getTotalSpent()).isEqualByComparingTo("3500");
        assertThat(afterFirst.getMemberSince()).isNotNull();

        MemberProfile silver = membershipService.profile(p.getId(), new BigDecimal("1000"));
        assertThat(silver.levelName()).contains("银卡");
        assertThat(silver.discountRate()).isEqualByComparingTo("0.9500");
        assertThat(silver.suggestedDiscount()).isEqualByComparingTo("50");

        // 再收 7000，累计 10500 跨过金卡门槛
        ChargeItem big = chargeItem("V44-B", "正畸服务", "7000");
        Bill second = payBill(p, big, "7000");
        assertThat(membershipService.profile(p.getId(), null).levelCode()).isEqualTo("GOLD");

        // 全额退款 7000：累计回落到 3500，但等级保持金卡（只升不降）
        billingService.refund(second.getId(), new RefundCommand(new BigDecimal("7000"), "CASH", "患者终止治疗"));
        MemberProfile afterRefund = membershipService.profile(p.getId(), new BigDecimal("2000"));
        assertThat(afterRefund.levelCode()).isEqualTo("GOLD");
        assertThat(afterRefund.totalSpent()).isEqualByComparingTo("3500");
        assertThat(afterRefund.suggestedDiscount()).isEqualByComparingTo("200");
        assertThat(first.getReceivable()).isEqualByComparingTo("3500");
    }

    @Test
    @DisplayName("规则校验：折扣率越界、编码重复、编码格式非法都被拒")
    void validatesRuleInput() {
        assertThatThrownBy(() -> membershipService.createRule(new RuleCommand(
                "PLATINUM", "铂金会员", new BigDecimal("20000"), new BigDecimal("1.2"),
                BigDecimal.ONE, 30, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("折扣率");

        assertThatThrownBy(() -> membershipService.createRule(new RuleCommand(
                "bad code", "非法编码", new BigDecimal("20000"), new BigDecimal("0.85"),
                BigDecimal.ONE, 30, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("等级编码");

        membershipService.rules();
        assertThatThrownBy(() -> membershipService.createRule(new RuleCommand(
                "SILVER", "重复银卡", new BigDecimal("4000"), new BigDecimal("0.9"),
                BigDecimal.ONE, 30, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("已存在");

        assertThat(membershipService.createRule(new RuleCommand(
                "PLATINUM", "铂金会员", new BigDecimal("20000"), new BigDecimal("0.85"),
                new BigDecimal("2.00"), 30, "年消费两万")).getLevelCode()).isEqualTo("PLATINUM");
        assertThat(membershipService.rules()).hasSize(4);
    }

    @Test
    @DisplayName("停用等级不影响历史快照，租户之间规则与患者互相隔离")
    void disablesRuleAndIsolatesTenants() {
        List<com.chiyu.domain.MembershipRule> rules = membershipService.rules();
        Long silverId = rules.stream().filter(r -> "SILVER".equals(r.getLevelCode())).findFirst().orElseThrow().getId();
        assertThat(membershipService.disableRule(silverId).getStatus()).isEqualTo(0);
        assertThat(membershipService.rules().stream()
                .filter(r -> "SILVER".equals(r.getLevelCode())).findFirst().orElseThrow().getStatus()).isEqualTo(0);

        ClinicPatient p = patient("会员丙", "13900000503");
        TenantContext.set(1003L);
        assertThatThrownBy(() -> membershipService.profile(p.getId(), null))
                .isInstanceOf(BizException.class).hasMessageContaining("不存在");
        assertThat(membershipService.rules()).hasSize(3);
        TenantContext.set(TENANT);
    }
}
