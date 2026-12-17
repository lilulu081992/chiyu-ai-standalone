package com.chiyu;

import com.chiyu.clinic.BillingService;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.MedicalRecordService;
import com.chiyu.clinic.MiniAppPatientLinkService;
import com.chiyu.clinic.WorkbenchService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ChargeItem;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.domain.MarketingClaim;
import com.chiyu.domain.Patient;
import com.chiyu.marketing.CouponRedeemService;
import com.chiyu.points.PointsService;
import com.chiyu.repository.ChargeItemMapper;
import com.chiyu.repository.CouponRedeemLogMapper;
import com.chiyu.repository.MarketingClaimMapper;
import com.chiyu.repository.PatientMapper;
import com.chiyu.repository.PointsTxnMapper;
import com.chiyu.dto.ClinicCommands.BillCommand;
import com.chiyu.dto.ClinicCommands.BillItemCommand;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.PayCommand;
import com.chiyu.dto.ClinicCommands.RecordCommand;
import com.chiyu.dto.ClinicCommands.RecordItemCommand;
import com.chiyu.dto.ClinicCommands.RefundCommand;
import com.chiyu.dto.ClinicCommands.VisitCommand;
import com.chiyu.dto.MiniAppPatientView;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v6 门诊诊疗闭环测试：建档 → 病历 → 定稿 → 划价开单 → 收款 → 退款 → 今日工作 → 合并。
 * <p>
 * 重点验证的不是 CRUD 能不能跑，而是三条容易出错的业务边界：
 * 金额只能由服务端重算、定稿病历不可改、合并不能把历史数据变成孤儿。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class ClinicFlowTest {

    @Autowired private ClinicPatientService patientService;
    @Autowired private MedicalRecordService recordService;
    @Autowired private BillingService billingService;
    @Autowired private WorkbenchService workbenchService;
    @Autowired private CouponRedeemService couponService;
    @Autowired private PointsService pointsService;
    @Autowired private MiniAppPatientLinkService linkService;
    @Autowired private MarketingClaimMapper claimMapper;
    @Autowired private CouponRedeemLogMapper couponLogMapper;
    @Autowired private PatientMapper patientMapper;
    @Autowired private PointsTxnMapper pointsTxnMapper;
    @Autowired private ChargeItemMapper chargeItemMapper;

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
                LocalDate.of(1990, 1, 1), "110101199003072316", "朝阳区测试路 1 号",
                "青霉素过敏", null, null, "朋友介绍", null, "医保", "成人", null));
    }

    private MarketingClaim newCoupon(ClinicPatient patient, String code, int value, String minSpend) {
        LocalDateTime now = LocalDateTime.now();
        MarketingClaim claim = new MarketingClaim();
        claim.setTenantId(1001L);
        claim.setCampaignId(6001L);
        claim.setPatientId(patient.getPatientId());
        claim.setPatientName(patient.getName());
        claim.setCampaignTitle("测试领券活动");
        claim.setRewardType("COUPON");
        claim.setRewardName(value + " 元代金券");
        claim.setRewardValue(value);
        claim.setRewardUnit("元");
        claim.setRewardCode(code);
        claim.setStatus("GRANTED");
        claim.setMinSpend(new BigDecimal(minSpend));
        claim.setValidFrom(now.minusDays(1));
        claim.setValidTo(now.plusDays(30));
        claim.setCreatedAt(now);
        claimMapper.insert(claim);
        return claim;
    }

    @Test
    @DisplayName("建档：手机号与证件号脱敏，回收站可恢复")
    void crudAndRecycleBin() {
        // 138 0000 8001：种子档案里 13800138001 属于张慧敏，手机号唯一后不能再用它建档；
        // 保留末四位 8001，下面断言脱敏串仍是 138****8001
        ClinicPatient p = newPatient("测试患者甲", "13800008001");
        assertThat(p.getChartNo()).startsWith("P");
        assertThat(p.getPhoneMasked()).isEqualTo("138****8001");
        // P1-6：fixture 改用校验位合法的身份证 110101199003072316，掩码尾号相应为 2316。
        assertThat(p.getIdCardMasked()).startsWith("1101").endsWith("2316");
        assertThat(p.getIdCardMasked()).doesNotContain("19900307");

        assertThat(patientService.list("测试患者甲", null, null, false))
                .extracting(ClinicPatient::getId).contains(p.getId());
        assertThat(patientService.list(null, null, null, false))
                .extracting(ClinicPatient::getName).contains("测试患者甲");

        patientService.update(p.getId(), new PatientCommand(null, "测试患者乙", null, null,
                null, null, null, null, null, null, null, null, null, null, "已改名"));
        assertThat(patientService.detail(p.getId()).getName()).isEqualTo("测试患者乙");

        patientService.softDelete(p.getId());
        assertThat(patientService.list("测试患者乙", null, null, false)).isEmpty();
        assertThat(patientService.list("测试患者乙", null, null, true)).hasSize(1);
        patientService.restore(p.getId());
        assertThat(patientService.list("测试患者乙", null, null, false)).hasSize(1);
    }

    @Test
    @DisplayName("病历：金额服务端重算，定稿后锁定，作废留痕")
    void recordLifecycle() {
        ClinicPatient p = newPatient("病历患者", "13800138002");
        RecordCommand cmd = new RecordCommand(p.getId(), null, LocalDate.now(), null, "王医生",
                "左上后牙冷热痛", "一周", "26 深龋", "26 深龋", "树脂充填", "勿咬硬物",
                List.of(new RecordItemCommand(null, "树脂充填", new BigDecimal("2"),
                                new BigDecimal("100.005"), null),
                        new RecordItemCommand(null, "局麻", BigDecimal.ONE,
                                new BigDecimal("60"), null)));
        MedicalRecordService.RecordDetail created = recordService.create(cmd);
        // 前端即使传了错误汇总金额也不采信：单价先规范为 100.01，再 2 × 100.01 = 200.02
        assertThat(created.items()).hasSize(2);
        assertThat(created.items().get(0).getAmount()).isEqualByComparingTo("200.02");

        recordService.update(created.record().getId(), cmd);
        MedicalRecord finalized = recordService.finalize(created.record().getId());
        assertThat(finalized.getStatus()).isEqualTo("FINAL");
        assertThat(finalized.getFinalizedBy()).isNotBlank();
        assertThatThrownBy(() -> recordService.update(finalized.getId(), cmd))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("只有草稿");
        assertThat(recordService.voidRecord(finalized.getId()).getStatus()).isEqualTo("VOID");
        assertThatThrownBy(() -> recordService.billableItems(finalized.getId()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("作废");
    }

    @Test
    @DisplayName("收费：应收推导、超额收退被拒、退款后状态正确")
    void billingLifecycle() {
        ClinicPatient p = newPatient("收费患者", "13800138003");
        BillCommand cmd = new BillCommand(p.getId(), null, new BigDecimal("40"), "测试",
                List.of(new BillItemCommand("树脂充填", BigDecimal.ONE, new BigDecimal("480")),
                        new BillItemCommand("局麻", BigDecimal.ONE, new BigDecimal("60"))));
        BillingService.BillDetail d = billingService.createManual(cmd);
        Bill bill = d.bill();
        assertThat(bill.getTotalAmount()).isEqualByComparingTo("540");
        assertThat(bill.getReceivable()).isEqualByComparingTo("500");
        assertThat(bill.getStatus()).isEqualTo("UNPAID");

        assertThatThrownBy(() -> billingService.pay(bill.getId(),
                new PayCommand(new BigDecimal("501"), "WECHAT", null, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("不能超过剩余应收");

        assertThat(billingService.pay(bill.getId(),
                new PayCommand(new BigDecimal("200"), "WECHAT", null, null)).getStatus())
                .isEqualTo("PARTIAL");
        assertThat(billingService.pay(bill.getId(),
                new PayCommand(new BigDecimal("300"), "CASH", null, null)).getStatus())
                .isEqualTo("PAID");
        assertThat(billingService.detail(bill.getId()).payments()).hasSize(2);

        assertThatThrownBy(() -> billingService.refund(bill.getId(),
                new RefundCommand(new BigDecimal("501"), "WECHAT", null)))
                .isInstanceOf(BizException.class).hasMessageContaining("不能超过净已收");
        assertThat(billingService.refund(bill.getId(),
                new RefundCommand(new BigDecimal("500"), "WECHAT", "整单退")).getStatus())
                .isEqualTo("REFUNDED");
        assertThat(billingService.detail(bill.getId()).bill().getRefundedAmount())
                .isEqualByComparingTo("500");
    }

    @Test
    @DisplayName("病历划价生成账单：金额一致且不允许重复生成")
    void billFromRecord() {
        ClinicPatient p = newPatient("划价患者", "13800138004");
        MedicalRecordService.RecordDetail d = recordService.create(new RecordCommand(
                p.getId(), null, LocalDate.now(), null, "刘医生", "缺失牙修复", null, null,
                null, null, null,
                List.of(new RecordItemCommand(null, "种植体", BigDecimal.ONE,
                        new BigDecimal("3000"), null))));
        // 草稿病历不允许生成账单，必须先定稿
        assertThatThrownBy(() -> billingService.createFromRecord(d.record().getId(), BigDecimal.ZERO))
                .isInstanceOf(BizException.class).hasMessageContaining("尚未定稿");
        recordService.finalize(d.record().getId());

        BillingService.BillDetail bill = billingService.createFromRecord(d.record().getId(), BigDecimal.ZERO);
        assertThat(bill.bill().getClinicPatientId()).isEqualTo(p.getId());
        assertThat(bill.bill().getReceivable()).isEqualByComparingTo("3000");
        assertThat(bill.items()).hasSize(1);
        assertThat(bill.items().get(0).getSource()).isEqualTo("RECORD");

        assertThatThrownBy(() -> billingService.createFromRecord(d.record().getId(), BigDecimal.ZERO))
                .isInstanceOf(BizException.class).hasMessageContaining("已经生成过账单");
    }

    @Test
    @DisplayName("收费：价目不存在/停用拒绝开单，价格以服务端价目为准并留快照")
    void billItemsFollowChargePriceList() {
        ClinicPatient p = newPatient("价目患者", "13800138009");
        ChargeItem filling = newChargeItem("T-FILL-01", "树脂充填（单面）", "380", 1);

        // 前端传 1 元无效：引用了价目就以服务端价目为准
        BillingService.BillDetail d = billingService.createManual(new BillCommand(
                p.getId(), null, BigDecimal.ZERO, null,
                List.of(new BillItemCommand(filling.getId(), "树脂充填", BigDecimal.ONE,
                        new BigDecimal("1")))));
        var item = d.items().get(0);
        assertThat(item.getChargeItemId()).isEqualTo(filling.getId());
        assertThat(item.getItemName()).isEqualTo("树脂充填（单面）");
        assertThat(item.getUnitPrice()).isEqualByComparingTo("380");
        assertThat(item.getStandardPrice()).isEqualByComparingTo("380");
        assertThat(item.getItemCode()).isEqualTo("T-FILL-01");
        assertThat(item.getBillingUnit()).isEqualTo("牙");
        assertThat(item.getInsuranceType()).isEqualTo("自费");
        assertThat(item.getManualItem()).isZero();
        assertThat(d.bill().getTotalAmount()).isEqualByComparingTo("380");

        // 快照：价目调价不影响已开出的账单
        filling.setOutpatientPrice(new BigDecimal("500"));
        chargeItemMapper.updateById(filling);
        assertThat(billingService.detail(d.bill().getId()).items().get(0).getUnitPrice())
                .isEqualByComparingTo("380");

        assertThatThrownBy(() -> billingService.createManual(new BillCommand(p.getId(), null,
                BigDecimal.ZERO, null,
                List.of(new BillItemCommand(99999999L, "不存在的价目", BigDecimal.ONE,
                        BigDecimal.ONE)))))
                .isInstanceOf(BizException.class).hasMessageContaining("价目不存在");

        filling.setEnabled(0);
        chargeItemMapper.updateById(filling);
        assertThatThrownBy(() -> billingService.createManual(new BillCommand(p.getId(), null,
                BigDecimal.ZERO, null,
                List.of(new BillItemCommand(filling.getId(), "树脂充填", BigDecimal.ONE,
                        BigDecimal.ONE)))))
                .isInstanceOf(BizException.class).hasMessageContaining("已停用");

        // 未引用价目的手工项落 manual=1，便于后续改价审批与报表识别
        BillingService.BillDetail manual = billingService.createManual(new BillCommand(
                p.getId(), null, BigDecimal.ZERO, null,
                List.of(new BillItemCommand("一次性器械费", BigDecimal.ONE, new BigDecimal("10")))));
        assertThat(manual.items().get(0).getManualItem()).isEqualTo(1);
        assertThat(manual.items().get(0).getStandardPrice()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("病历划价引用价目：名称单价由价目带出，生成账单按划价快照不随调价变化")
    void recordItemsFollowChargePriceList() {
        ClinicPatient p = newPatient("划价价目患者", "13800138010");
        ChargeItem implant = newChargeItem("T-IMP-01", "种植体植入", "3000", 1);
        MedicalRecordService.RecordDetail d = recordService.create(new RecordCommand(
                p.getId(), null, LocalDate.now(), null, "刘医生", "缺失牙修复", null, null,
                null, null, null,
                List.of(new RecordItemCommand(implant.getId(), null, "种植", BigDecimal.ONE,
                        new BigDecimal("1"), null))));
        var recItem = d.items().get(0);
        assertThat(recItem.getItemName()).isEqualTo("种植体植入");
        assertThat(recItem.getUnitPrice()).isEqualByComparingTo("3000");
        assertThat(recItem.getChargeItemId()).isEqualTo(implant.getId());
        recordService.finalize(d.record().getId());

        // 定稿后价目涨价，账单仍按划价时的价格结算
        implant.setOutpatientPrice(new BigDecimal("3600"));
        chargeItemMapper.updateById(implant);

        BillingService.BillDetail bill = billingService.createFromRecord(d.record().getId(), BigDecimal.ZERO);
        var billItem = bill.items().get(0);
        assertThat(billItem.getSource()).isEqualTo("RECORD");
        assertThat(billItem.getChargeItemId()).isEqualTo(implant.getId());
        assertThat(billItem.getUnitPrice()).isEqualByComparingTo("3000");
        assertThat(billItem.getStandardPrice()).isEqualByComparingTo("3000");
        assertThat(bill.bill().getTotalAmount()).isEqualByComparingTo("3000");
    }

    private ChargeItem newChargeItem(String code, String name, String price, int enabled) {
        ChargeItem item = new ChargeItem();
        item.setTenantId(1001L);
        item.setCode(code);
        item.setName(name);
        item.setCategory("牙体牙髓");
        item.setBillingUnit("牙");
        item.setMedicalInsurance("自费");
        item.setOutpatientPrice(new BigDecimal(price));
        item.setEnabled(enabled);
        item.setCreatedAt(LocalDateTime.now());
        item.setUpdatedAt(LocalDateTime.now());
        chargeItemMapper.insert(item);
        return item;
    }

    @Test
    @DisplayName("今日工作：登记不重复，状态机不允许回退，KPI 可聚合")
    void workbenchFlow() {
        ClinicPatient p = newPatient("候诊患者", "13800138005");
        var visit = workbenchService.checkIn(new VisitCommand(p.getId(), null, LocalDate.now(),
                null, "王医生", "1 诊室", null));
        assertThat(visit.getStatus()).isEqualTo("WAITING");
        assertThatThrownBy(() -> workbenchService.checkIn(new VisitCommand(p.getId(), null,
                LocalDate.now(), null, null, null, null)))
                .isInstanceOf(BizException.class).hasMessageContaining("已在候诊队列");

        assertThat(workbenchService.changeStatus(visit.getId(), "IN_TREATMENT").getStatus())
                .isEqualTo("IN_TREATMENT");
        assertThatThrownBy(() -> workbenchService.changeStatus(visit.getId(), "WAITING"))
                .isInstanceOf(BizException.class).hasMessageContaining("不允许");
        assertThat(workbenchService.changeStatus(visit.getId(), "DONE").getEndAt()).isNotNull();

        Map<String, Object> today = workbenchService.today();
        @SuppressWarnings("unchecked")
        Map<String, Object> kpi = (Map<String, Object>) today.get("kpi");
        assertThat(kpi).containsKeys("visits", "waiting", "income", "outstanding");
        assertThat(((Number) kpi.get("visits")).intValue()).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("患者合并：历史病历与账单整体改挂，源档进入回收站")
    void mergeReattachesHistory() {
        ClinicPatient source = newPatient("重复档案", "13800138006");
        ClinicPatient target = newPatient("主档案", "13800138007");
        MedicalRecordService.RecordDetail rec = recordService.create(new RecordCommand(
                source.getId(), null, LocalDate.now(), null, "王医生", "主诉", null, null,
                null, null, null, List.of()));
        BillingService.BillDetail bill = billingService.createManual(new BillCommand(
                source.getId(), null, BigDecimal.ZERO, null,
                List.of(new BillItemCommand("检查费", BigDecimal.ONE, new BigDecimal("50")))));

        patientService.merge(source.getId(), target.getId());

        assertThat(recordService.detail(rec.record().getId()).record().getClinicPatientId())
                .isEqualTo(target.getId());
        assertThat(billingService.detail(bill.bill().getId()).bill().getClinicPatientId())
                .isEqualTo(target.getId());
        ClinicPatient merged = patientService.detail(source.getId());
        assertThat(merged.getMergedInto()).isEqualTo(target.getId());
        assertThat(merged.getDeleted()).isEqualTo(1);
        assertThatThrownBy(() -> patientService.restore(source.getId()))
                .isInstanceOf(BizException.class).hasMessageContaining("不能恢复");
    }

    @Test
    @DisplayName("永久删除：有关联业务数据时拒绝，防止孤儿记录")
    void purgeIsGuarded() {
        ClinicPatient p = newPatient("有病史患者", "13800138008");
        recordService.create(new RecordCommand(p.getId(), null, LocalDate.now(), null,
                null, "主诉", null, null, null, null, null, List.of()));
        assertThatThrownBy(() -> patientService.purge(p.getId()))
                .isInstanceOf(BizException.class).hasMessageContaining("只能移入回收站");
    }

    @Test
    @DisplayName("代金券：门槛校验、开单占用、部分收款不核销、结清后幂等核销")
    void couponRedeemLifecycle() {
        Patient member = newMiniPatient(88001L, "用券用户", "138****8101");
        ClinicPatient p = patientService.create(new PatientCommand(member.getId(), "用券患者", "13800138101", "女",
                null, null, null, null, null, null, null, null, null, null, null));
        MarketingClaim coupon = newCoupon(p, "TEST-REDEEM-001", 50, "200");
        assertThat(couponService.available(p.getId(), new BigDecimal("199.99"))).isEmpty();
        assertThat(couponService.available(p.getId(), new BigDecimal("200"))).hasSize(1);

        Bill bill = billingService.createManual(new BillCommand(p.getId(), null, new BigDecimal("20"), "用券",
                List.of(new BillItemCommand("树脂充填", BigDecimal.ONE, new BigDecimal("300"))),
                coupon.getRewardCode())).bill();
        assertThat(bill.getDiscountAmount()).isEqualByComparingTo("70");
        assertThat(bill.getCouponDiscount()).isEqualByComparingTo("50");
        assertThat(bill.getReceivable()).isEqualByComparingTo("230");
        assertThat(claimMapper.selectById(coupon.getId()).getStatus()).isEqualTo("LOCKED");
        assertThat(claimMapper.selectById(coupon.getId()).getBillId()).isEqualTo(bill.getId());

        assertThatThrownBy(() -> billingService.createManual(new BillCommand(p.getId(), null,
                BigDecimal.ZERO, null,
                List.of(new BillItemCommand("检查费", BigDecimal.ONE, new BigDecimal("300"))),
                coupon.getRewardCode())))
                .isInstanceOf(BizException.class).hasMessageContaining("占用");

        billingService.pay(bill.getId(), new PayCommand(new BigDecimal("100"), "WECHAT", null, null));
        assertThat(claimMapper.selectById(coupon.getId()).getStatus()).isEqualTo("LOCKED");
        Bill paid = billingService.pay(bill.getId(), new PayCommand(new BigDecimal("130"), "CASH", null, null));
        MarketingClaim used = claimMapper.selectById(coupon.getId());
        assertThat(used.getStatus()).isEqualTo("USED");
        assertThat(used.getRedeemAmount()).isEqualByComparingTo("50");
        assertThat(used.getUsedAt()).isNotNull();
        assertThat(couponService.logs(coupon.getId(), bill.getId())).hasSize(1);

        couponService.settleIfPaid(paid);
        assertThat(couponService.logs(coupon.getId(), bill.getId())).hasSize(1);
    }

    @Test
    @DisplayName("代金券：未收款账单作废自动返券并写释放记录")
    void voidBillReleasesCoupon() {
        Patient member = newMiniPatient(88002L, "作废用券用户", "138****8102");
        ClinicPatient p = patientService.create(new PatientCommand(member.getId(), "作废用券患者", "13800138102", "男",
                null, null, null, null, null, null, null, null, null, null, null));
        MarketingClaim coupon = newCoupon(p, "TEST-RELEASE-001", 50, "200");
        Bill bill = billingService.createManual(new BillCommand(p.getId(), null, BigDecimal.ZERO, null,
                List.of(new BillItemCommand("洁牙", BigDecimal.ONE, new BigDecimal("250"))),
                coupon.getRewardCode())).bill();
        assertThat(claimMapper.selectById(coupon.getId()).getStatus()).isEqualTo("LOCKED");

        billingService.voidBill(bill.getId());
        MarketingClaim released = claimMapper.selectById(coupon.getId());
        assertThat(released.getStatus()).isEqualTo("GRANTED");
        assertThat(released.getBillId()).isNull();
        assertThat(couponService.logs(coupon.getId(), bill.getId()))
                .singleElement().satisfies(log -> assertThat(log.getAction()).isEqualTo("RELEASE"));
    }

    @Test
    @DisplayName("代金券：覆盖全部应收时自动结清并核销，抵扣不超过订单金额")
    void fullCouponCoverageAutoSettles() {
        Patient member = newMiniPatient(88003L, "全额抵扣用户", "138****8103");
        ClinicPatient p = patientService.create(new PatientCommand(member.getId(), "全额抵扣患者", "13800138103", "女",
                null, null, null, null, null, null, null, null, null, null, null));
        MarketingClaim coupon = newCoupon(p, "TEST-FULL-001", 100, "0");
        Bill bill = billingService.createManual(new BillCommand(p.getId(), null, BigDecimal.ZERO, null,
                List.of(new BillItemCommand("检查费", BigDecimal.ONE, new BigDecimal("80"))),
                coupon.getRewardCode())).bill();
        assertThat(bill.getCouponDiscount()).isEqualByComparingTo("80");
        assertThat(bill.getReceivable()).isEqualByComparingTo("0");
        assertThat(bill.getStatus()).isEqualTo("PAID");
        assertThat(claimMapper.selectById(coupon.getId()).getStatus()).isEqualTo("USED");
        assertThat(couponLogMapper.selectList(null)).anyMatch(log -> coupon.getId().equals(log.getClaimId())
                && "REDEEM".equals(log.getAction()));

        billingService.voidBill(bill.getId());
        assertThat(claimMapper.selectById(coupon.getId()).getStatus()).isEqualTo("GRANTED");
    }

    private Patient newMiniPatient(Long id, String nickname, String phoneMasked) {
        return newMiniPatient(id, nickname, phoneMasked, null);
    }

    private Patient newMiniPatient(Long id, String nickname, String phoneMasked, String phone) {
        Patient patient = new Patient();
        patient.setId(id);
        patient.setOpenId("wx-test-" + id);
        patient.setNickname(nickname);
        patient.setPhoneMasked(phoneMasked);
        patient.setPhone(phone);
        patient.setStatus(1);
        patient.setLastLoginAt(LocalDateTime.now());
        patient.setCreatedAt(LocalDateTime.now());
        patient.setUpdatedAt(LocalDateTime.now());
        patientMapper.insert(patient);
        return patient;
    }

    @Test
    @DisplayName("积分：按门店比例抵扣，余额不足拒绝，作废返还且幂等")
    void pointsDeductionAndRelease() {
        Patient member = newMiniPatient(88101L, "积分用户", "138****8101");
        ClinicPatient p = patientService.create(new PatientCommand(member.getId(), "积分患者", "13800138101", "女",
                null, null, null, null, null, null, null, null, null, null, null));
        assertThat(pointsService.currentRate()).isEqualTo(100);

        pointsService.adjust(p.getId(), 500, "测试发放");
        assertThat(pointsService.account(p.getId()).balance()).isEqualTo(500);
        assertThatThrownBy(() -> pointsService.adjust(p.getId(), -600, "超扣"))
                .isInstanceOf(BizException.class).hasMessageContaining("余额不足");

        Bill bill = billingService.createManual(new BillCommand(p.getId(), null, BigDecimal.ZERO, "积分抵扣",
                List.of(new BillItemCommand("洁牙", BigDecimal.ONE, new BigDecimal("300"))),
                null, 500)).bill();
        assertThat(bill.getPointsUsed()).isEqualTo(500);
        assertThat(bill.getPointsDiscount()).isEqualByComparingTo("5");
        assertThat(bill.getReceivable()).isEqualByComparingTo("295");
        assertThat(pointsService.account(p.getId()).balance()).isZero();

        billingService.voidBill(bill.getId());
        assertThat(pointsService.account(p.getId()).balance()).isEqualTo(500);
        assertThat(pointsTxnMapper.selectList(null)).anyMatch(t -> "RELEASE".equals(t.getType())
                && bill.getId().equals(t.getBillId()));

        pointsService.releaseForVoid(bill);
        assertThat(pointsService.account(p.getId()).balance()).isEqualTo(500);
    }

    @Test
    @DisplayName("积分比例：门店自定义 50 分抵 1 元后立即生效")
    void pointsRateIsCustomizable() {
        Patient member = newMiniPatient(88102L, "比例用户", "138****8102");
        ClinicPatient p = patientService.create(new PatientCommand(member.getId(), "比例患者", "13800138102", "男",
                null, null, null, null, null, null, null, null, null, null, null));
        pointsService.adjust(p.getId(), 500, "测试发放");
        pointsService.updateRate(50);

        Bill bill = billingService.createManual(new BillCommand(p.getId(), null, BigDecimal.ZERO, null,
                List.of(new BillItemCommand("检查费", BigDecimal.ONE, new BigDecimal("20"))),
                null, 500)).bill();
        assertThat(bill.getPointsDiscount()).isEqualByComparingTo("10");
        assertThat(bill.getReceivable()).isEqualByComparingTo("10");
        assertThat(bill.getPointsUsed()).isEqualTo(500);
    }

    @Test
    @DisplayName("手工代金券：发放、占用、作废返还后可扣除")
    void manualCouponGrantAndRevoke() {
        Patient member = newMiniPatient(88103L, "手工券用户", "138****8103");
        ClinicPatient p = patientService.create(new PatientCommand(member.getId(), "手工券患者", "13800138103", "女",
                null, null, null, null, null, null, null, null, null, null, null));

        MarketingClaim granted = couponService.grantManual(p.getId(), new BigDecimal("50"),
                new BigDecimal("100"), 30, "测试发券");
        assertThat(granted.getCampaignId()).isNull();
        assertThat(granted.getStatus()).isEqualTo("GRANTED");
        assertThat(couponService.patientCoupons(p.getId())).hasSize(1);

        // 手工券不挂活动，同一患者可以多次发放
        MarketingClaim second = couponService.grantManual(p.getId(), new BigDecimal("30"),
                BigDecimal.ZERO, 15, "第二张");
        assertThat(second.getId()).isNotEqualTo(granted.getId());
        assertThat(couponService.patientCoupons(p.getId())).hasSize(2);

        Bill bill = billingService.createManual(new BillCommand(p.getId(), null, BigDecimal.ZERO, null,
                List.of(new BillItemCommand("洁牙", BigDecimal.ONE, new BigDecimal("200"))),
                granted.getRewardCode(), null)).bill();
        assertThat(claimMapper.selectById(granted.getId()).getStatus()).isEqualTo("LOCKED");
        assertThatThrownBy(() -> couponService.revoke(granted.getId()))
                .isInstanceOf(BizException.class).hasMessageContaining("占用");

        billingService.voidBill(bill.getId());
        assertThat(claimMapper.selectById(granted.getId()).getStatus()).isEqualTo("GRANTED");
        couponService.revoke(granted.getId());
        assertThat(claimMapper.selectById(granted.getId()).getStatus()).isEqualTo("VOID");
    }

    @Test
    @DisplayName("小程序关联：按手机号搜索、绑定去重、解绑")
    void miniAppLinkSearchAndBind() {
        Patient member = newMiniPatient(88104L, "关联用户", "138****8104", "13800138104");
        ClinicPatient p = patientService.create(new PatientCommand(null, "关联患者", null, "女",
                null, null, null, null, null, null, null, null, null, null, null));
        ClinicPatient other = patientService.create(new PatientCommand(null, "另一份档案", "13800138105", "男",
                null, null, null, null, null, null, null, null, null, null, null));

        assertThat(linkService.search("13800138104"))
                .extracting(MiniAppPatientView::id).contains(member.getId());
        linkService.bind(p.getId(), member.getId());
        assertThat(linkService.linked(p.getId()).phoneMasked()).isEqualTo("138****8104");
        assertThat(linkService.linked(p.getId()).phone()).isEqualTo("13800138104");
        // 档案手机号为空时，绑定小程序手机号会自动补全
        assertThat(patientService.detail(p.getId()).getPhone()).isEqualTo("13800138104");
        assertThatThrownBy(() -> linkService.bind(other.getId(), member.getId()))
                .isInstanceOf(BizException.class).hasMessageContaining("已关联");

        linkService.unbind(p.getId());
        assertThat(linkService.linked(p.getId())).isNull();
    }
}
