package com.chiyu;

import com.chiyu.clinic.BillingService;
import com.chiyu.clinic.BillingService.BillDetail;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.TreatmentOrderService;
import com.chiyu.clinic.TreatmentOrderService.OrderDetail;
import com.chiyu.clinic.TreatmentOrderService.Quote;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ChargeItem;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.PayCommand;
import com.chiyu.dto.ClinicCommands.RefundCommand;
import com.chiyu.dto.TemplateCommands.ChargeItemCommand;
import com.chiyu.dto.TreatmentOrderCommands.ChargeCommand;
import com.chiyu.dto.TreatmentOrderCommands.ItemCommand;
import com.chiyu.dto.TreatmentOrderCommands.OrderCommand;
import com.chiyu.dto.TreatmentOrderCommands.QuoteCommand;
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
 * 处置单：验证四件会出生产事故的事——金额只认服务端、技耗拆分能对上账、
 * 状态只能一步步走、已收费的钱不能被悄悄改掉。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class TreatmentOrderFlowTest {

    @Autowired private TreatmentOrderService orderService;
    @Autowired private ClinicPatientService patientService;
    @Autowired private BillingService billingService;
    @Autowired private TemplateCenterService templateService;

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
                "朋友圈", null, "成人", "v42 测试", null));
    }

    /** price = tech + material；两个都为 0 表示不分拆，开单时全额计入技术费。 */
    private ChargeItem chargeItem(String code, String name, String price, String tech, String material,
                                  String kind) {
        return templateService.createChargeItem(new ChargeItemCommand(code, name, "修复", "技术", null,
                "自费", "牙", new BigDecimal(price), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, null, null, null, null, null, null, null, true,
                new BigDecimal(tech), new BigDecimal(material), kind));
    }

    /** 11200 = 9800(种植体 6800技/3000材) + 1200(骨粉 全材料) + 200(手工抛光 全技术) */
    private OrderCommand command(ClinicPatient p, Long implantId, Long boneId) {
        return new OrderCommand(p.getId(), null, null, 2001L, "王医生", new BigDecimal("800"),
                "MANUAL", "v42 演示",
                List.of(new ItemCommand(implantId, "36", BigDecimal.ONE),
                        new ItemCommand(boneId, "36", BigDecimal.ONE),
                        new ItemCommand("抛光", "36", BigDecimal.ONE, new BigDecimal("200"))));
    }

    private OrderCommand command(ClinicPatient p, List<ItemCommand> items, String discount) {
        return new OrderCommand(p.getId(), null, null, 2001L, "王医生",
                discount == null ? BigDecimal.ZERO : new BigDecimal(discount),
                "MANUAL", null, items);
    }

    private Long[] idsFor(ClinicPatient p, String implantPrice, String tech, String material,
                          String bonePrice, String boneMaterial) {
        ChargeItem implant = chargeItem("T" + p.getId() + "01", "种植体", implantPrice, tech, material, "TECH");
        ChargeItem bone = chargeItem("T" + p.getId() + "02", "骨粉", bonePrice, "0", boneMaterial, "MATERIAL");
        return new Long[]{implant.getId(), bone.getId()};
    }

    private OrderDetail completedOrder(ClinicPatient p, Long implantId, Long boneId) {
        OrderDetail created = orderService.create(command(p, implantId, boneId));
        orderService.changeStatus(created.order().getId(), "CONFIRMED");
        orderService.changeStatus(created.order().getId(), "IN_PROGRESS");
        orderService.changeStatus(created.order().getId(), "COMPLETED");
        return orderService.detail(created.order().getId());
    }

    @Test
    @DisplayName("开单：金额与技耗拆分由服务端算，前端传的汇总不采信")
    void createComputesAmountsAndSplits() {
        ClinicPatient p = patient("处置患者", "13800138401");
        Long[] ids = idsFor(p, "9800", "6800", "3000", "1200", "1200");
        OrderDetail detail = orderService.create(command(p, ids[0], ids[1]));

        assertThat(detail.order().getStatus()).isEqualTo("DRAFT");
        assertThat(detail.order().getTotalAmount()).isEqualByComparingTo("11200");
        assertThat(detail.order().getTechAmount()).isEqualByComparingTo("7000");
        assertThat(detail.order().getMaterialAmount()).isEqualByComparingTo("4200");
        assertThat(detail.order().getReceivable()).isEqualByComparingTo("10400");
        assertThat(detail.order().getTitle()).isNotBlank();
        assertThat(detail.records()).hasSize(3);
        assertThat(detail.records()).extracting("itemKind").containsExactly("TECH", "MATERIAL", "SERVICE");
        assertThat(detail.records().get(0).getTechFee()).isEqualByComparingTo("6800");
        assertThat(detail.records().get(0).getMaterialFee()).isEqualByComparingTo("3000");
        assertThat(detail.records().get(2).getTechFee()).isEqualByComparingTo("200");
        assertThat(detail.records().get(2).getMaterialFee()).isEqualByComparingTo("0");
        // 每行都满足 技+材 = 金额
        for (var row : detail.records()) {
            assertThat(row.getTechFee().add(row.getMaterialFee())).isEqualByComparingTo(row.getAmount());
        }
    }

    @Test
    @DisplayName("校验：价目技耗拆分与门诊价不一致、项目类型非法、优惠吃满全额都被拒")
    void rejectsBrokenSplitKindAndDiscount() {
        ClinicPatient p = patient("校验患者", "13800138402");
        ChargeItem broken = chargeItem("TB01", "错配价目", "300", "100", "100", "TECH");
        List<ItemCommand> brokenItems = List.of(new ItemCommand(broken.getId(), "36", BigDecimal.ONE));
        assertThatThrownBy(() -> orderService.create(command(p, brokenItems, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("不一致");

        List<ItemCommand> ghostKind = List.of(new ItemCommand(null, "36", "神秘项目", "GHOST",
                BigDecimal.ONE, new BigDecimal("100"), null, null, null, null, null));
        assertThatThrownBy(() -> orderService.create(command(p, ghostKind, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("项目类型不合法");

        // 合计 200，优惠 800：必须拒绝，否则会出现负应收
        ClinicPatient p2 = patient("校验患者2", "13800138403");
        Long[] cheap = idsFor(p2, "100", "0", "0", "100", "0");
        List<ItemCommand> cheapItems = List.of(new ItemCommand(cheap[0], "36", BigDecimal.ONE),
                new ItemCommand(cheap[1], "36", BigDecimal.ONE));
        assertThatThrownBy(() -> orderService.create(command(p2, cheapItems, "800")))
                .isInstanceOf(BizException.class).hasMessageContaining("优惠金额必须小于处置合计");
    }

    @Test
    @DisplayName("状态机：不能跳级，完成后明细锁定，完成时回填执行时间")
    void stateMachine() {
        ClinicPatient p = patient("状态患者", "13800138404");
        Long[] ids = idsFor(p, "9800", "6800", "3000", "1200", "1200");
        OrderDetail created = orderService.create(command(p, ids[0], ids[1]));
        Long id = created.order().getId();

        assertThatThrownBy(() -> orderService.changeStatus(id, "COMPLETED"))
                .isInstanceOf(BizException.class).hasMessageContaining("只有处置中的单据可以完成");
        assertThatThrownBy(() -> orderService.changeStatus(id, "CHARGED"))
                .isInstanceOf(BizException.class).hasMessageContaining("状态不合法");

        orderService.changeStatus(id, "CONFIRMED");
        orderService.changeStatus(id, "IN_PROGRESS");
        orderService.changeStatus(id, "COMPLETED");
        OrderDetail done = orderService.detail(id);
        assertThat(done.order().getStatus()).isEqualTo("COMPLETED");
        assertThat(done.records()).allSatisfy(r -> {
            assertThat(r.getExecutedAt()).isNotNull();
            assertThat(r.getExecutorId()).isEqualTo(2001L);
        });

        assertThatThrownBy(() -> orderService.update(id, command(p, ids[0], ids[1])))
                .isInstanceOf(BizException.class).hasMessageContaining("不能修改明细");
    }

    @Test
    @DisplayName("收费：生成收费单并带上技耗拆分；重复收费被拒；退费后状态与金额可追溯")
    void chargeCreatesBillWithSplit() {
        ClinicPatient p = patient("收费患者", "13800138405");
        Long[] ids = idsFor(p, "9800", "6800", "3000", "1200", "1200");
        OrderDetail detail = completedOrder(p, ids[0], ids[1]);

        BillDetail bill = orderService.charge(detail.order().getId(),
                new ChargeCommand(null, null, null, null));
        assertThat(bill.bill().getOrderId()).isEqualTo(detail.order().getId());
        assertThat(bill.bill().getTotalAmount()).isEqualByComparingTo("11200");
        assertThat(bill.bill().getDiscountAmount()).isEqualByComparingTo("800");
        assertThat(bill.bill().getReceivable()).isEqualByComparingTo("10400");
        assertThat(bill.items()).hasSize(3);
        assertThat(bill.items()).allSatisfy(i -> assertThat(i.getSource()).isEqualTo("ORDER"));
        assertThat(bill.items().get(0).getItemKind()).isEqualTo("TECH");
        assertThat(bill.items().get(0).getTechFee()).isEqualByComparingTo("6800");
        assertThat(bill.items().get(0).getMaterialFee()).isEqualByComparingTo("3000");

        OrderDetail charged = orderService.detail(detail.order().getId());
        assertThat(charged.order().getStatus()).isEqualTo("CHARGED");
        assertThat(charged.order().getBillId()).isEqualTo(bill.bill().getId());
        assertThat(charged.bill().getStatus()).isEqualTo("UNPAID");

        assertThatThrownBy(() -> orderService.charge(detail.order().getId(),
                new ChargeCommand(null, null, null, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("已收费");
        assertThatThrownBy(() -> orderService.changeStatus(detail.order().getId(), "VOID"))
                .isInstanceOf(BizException.class).hasMessageContaining("已收费");

        billingService.pay(bill.bill().getId(),
                new PayCommand(new BigDecimal("10400"), "CASH", null, null));
        assertThat(billingService.detail(bill.bill().getId()).bill().getStatus()).isEqualTo("PAID");

        billingService.refund(bill.bill().getId(),
                new RefundCommand(new BigDecimal("10400"), "CASH", "患者改约退费"));
        assertThat(billingService.detail(bill.bill().getId()).bill().getStatus()).isEqualTo("REFUNDED");
        assertThat(orderService.detail(detail.order().getId()).order().getReceivable())
                .isEqualByComparingTo("10400");
    }

    @Test
    @DisplayName("重收：收费单作废后处置单可重新收费，旧单仍在库里可追溯")
    void rechargeAfterBillVoided() {
        ClinicPatient p = patient("重收患者", "13800138406");
        Long[] ids = idsFor(p, "9800", "6800", "3000", "1200", "1200");
        OrderDetail detail = completedOrder(p, ids[0], ids[1]);
        BillDetail first = orderService.charge(detail.order().getId(), null);
        billingService.voidBill(first.bill().getId());

        BillDetail second = orderService.charge(detail.order().getId(),
                new ChargeCommand(new BigDecimal("500"), null, null, "重收"));
        assertThat(second.bill().getId()).isNotEqualTo(first.bill().getId());
        assertThat(second.bill().getDiscountAmount()).isEqualByComparingTo("500");
        assertThat(orderService.detail(detail.order().getId()).order().getBillId())
                .isEqualTo(second.bill().getId());
        assertThat(billingService.detail(first.bill().getId()).bill().getStatus()).isEqualTo("VOID");

        // 两张单都作废后，处置单才能作废，且作废只改状态不删数据
        billingService.voidBill(second.bill().getId());
        assertThat(orderService.changeStatus(detail.order().getId(), "VOID").getStatus()).isEqualTo("VOID");
        assertThat(orderService.detail(detail.order().getId()).records()).hasSize(3);
    }

    @Test
    @DisplayName("报价：不落库，折扣边界与技耗拆分按服务端口径回算")
    void quoteComputesWithoutPersisting() {
        ClinicPatient p = patient("报价患者", "13800138407");
        Long[] ids = idsFor(p, "9800", "6800", "3000", "1200", "1200");
        Quote quote = orderService.quote(new QuoteCommand(new BigDecimal("200"),
                List.of(new ItemCommand(ids[0], "36", BigDecimal.ONE),
                        new ItemCommand(ids[1], "36", BigDecimal.ONE))));

        assertThat(quote.totalAmount()).isEqualByComparingTo("11000");
        assertThat(quote.techAmount()).isEqualByComparingTo("6800");
        assertThat(quote.materialAmount()).isEqualByComparingTo("4200");
        assertThat(quote.receivable()).isEqualByComparingTo("10800");
        assertThat(quote.rows()).hasSize(2);
        assertThat(orderService.list(p.getId(), null, null, null)).isEmpty();

        assertThatThrownBy(() -> orderService.quote(new QuoteCommand(new BigDecimal("11000"),
                List.of(new ItemCommand(ids[0], "36", BigDecimal.ONE),
                        new ItemCommand(ids[1], "36", BigDecimal.ONE)))))
                .isInstanceOf(BizException.class).hasMessageContaining("必须小于");
    }

    @Test
    @DisplayName("租户隔离：别店看不到也收不了本店处置单")
    void tenantIsolation() {
        ClinicPatient p = patient("隔离患者", "13800138408");
        Long[] ids = idsFor(p, "9800", "6800", "3000", "1200", "1200");
        OrderDetail detail = orderService.create(command(p, ids[0], ids[1]));

        TenantContext.set(1002L);
        assertThatThrownBy(() -> orderService.detail(detail.order().getId()))
                .isInstanceOf(BizException.class).hasMessageContaining("不存在");
        assertThatThrownBy(() -> orderService.charge(detail.order().getId(), null))
                .isInstanceOf(BizException.class).hasMessageContaining("不存在");
        assertThat(orderService.list(null, null, null, null)).isEmpty();
        TenantContext.set(1001L);

        assertThat(orderService.list(p.getId(), "DRAFT", LocalDate.now(), LocalDate.now())).hasSize(1);
    }
}
