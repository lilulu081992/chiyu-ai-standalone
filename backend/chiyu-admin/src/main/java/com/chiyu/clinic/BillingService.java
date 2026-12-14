package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Bill;
import com.chiyu.domain.BillItem;
import com.chiyu.domain.ChargeItem;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.MedicalRecordItem;
import com.chiyu.domain.Payment;
import com.chiyu.marketing.CouponRedeemService;
import com.chiyu.marketing.CouponRedeemService.CouponQuote;
import com.chiyu.points.PointsService;
import com.chiyu.points.PointsService.PointsUse;
import com.chiyu.dto.ClinicCommands.BillCommand;
import com.chiyu.dto.ClinicCommands.BillItemCommand;
import com.chiyu.dto.ClinicCommands.PayCommand;
import com.chiyu.dto.ClinicCommands.RefundCommand;
import com.chiyu.repository.BillItemMapper;
import com.chiyu.repository.BillMapper;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.PaymentMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 收费 / 退费 / 欠费。
 * <p>
 * 金额只有一个真相源：payment 流水。bill 上的 paid/refunded 是流水的汇总缓存，
 * 每次收退款后重算回写，状态由「净已收 vs 应收」推导，不允许前端直接改状态。
 * 三道硬校验：收款不超过剩余应收、退款不超过净已收、作废账单不再发生资金动作。
 */
@Service
public class BillingService {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final BillMapper billMapper;
    private final BillItemMapper itemMapper;
    private final PaymentMapper paymentMapper;
    private final ClinicPatientMapper patientMapper;
    private final MedicalRecordService recordService;
    private final CouponRedeemService couponService;
    private final PointsService pointsService;
    private final ChargeItemCatalog chargeCatalog;

    public BillingService(BillMapper billMapper,
                          BillItemMapper itemMapper,
                          PaymentMapper paymentMapper,
                          ClinicPatientMapper patientMapper,
                          MedicalRecordService recordService,
                          CouponRedeemService couponService,
                          PointsService pointsService,
                          ChargeItemCatalog chargeCatalog) {
        this.billMapper = billMapper;
        this.itemMapper = itemMapper;
        this.paymentMapper = paymentMapper;
        this.patientMapper = patientMapper;
        this.recordService = recordService;
        this.couponService = couponService;
        this.pointsService = pointsService;
        this.chargeCatalog = chargeCatalog;
    }

    public record BillDetail(Bill bill, List<BillItem> items, List<Payment> payments) {
    }

    public List<Bill> list(Long clinicPatientId, String status, boolean unpaidOnly) {
        LambdaQueryWrapper<Bill> q = new LambdaQueryWrapper<Bill>()
                .eq(clinicPatientId != null, Bill::getClinicPatientId, clinicPatientId)
                .eq(status != null && !status.isBlank(), Bill::getStatus, status)
                .orderByDesc(Bill::getCreatedAt);
        List<Bill> bills = billMapper.selectList(q);
        if (unpaidOnly) {
            bills.removeIf(b -> outstanding(b).signum() <= 0);
        }
        return bills;
    }

    public BillDetail detail(Long id) {
        Bill b = mustExist(id);
        return new BillDetail(b,
                itemMapper.selectList(new LambdaQueryWrapper<BillItem>()
                        .eq(BillItem::getBillId, id).orderByAsc(BillItem::getId)),
                paymentMapper.selectList(new LambdaQueryWrapper<Payment>()
                        .eq(Payment::getBillId, id).orderByDesc(Payment::getId)));
    }

    /** 从定稿病历的处置明细一键生成账单，避免前台重复录入。 */
    @Transactional
    public BillDetail createFromRecord(Long recordId, BigDecimal discountAmount) {
        return createFromRecord(recordId, discountAmount, null, null);
    }

    @Transactional
    public BillDetail createFromRecord(Long recordId, BigDecimal discountAmount, String couponCode) {
        return createFromRecord(recordId, discountAmount, couponCode, null);
    }

    @Transactional
    public BillDetail createFromRecord(Long recordId, BigDecimal discountAmount,
                                       String couponCode, Integer pointsUsed) {
        List<MedicalRecordItem> source = recordService.billableItems(recordId);
        if (source.isEmpty()) {
            throw new BizException(400, "该病历没有处置明细，无法生成账单");
        }
        Long exists = billMapper.selectCount(new LambdaQueryWrapper<Bill>()
                .eq(Bill::getRecordId, recordId).ne(Bill::getStatus, "VOID"));
        if (exists > 0) {
            throw new BizException(40030, "该病历已经生成过账单");
        }
        Long patientId = recordService.detail(recordId).record().getClinicPatientId();
        List<BillItem> rows = new ArrayList<>();
        for (MedicalRecordItem s : source) {
            BillItem item = new BillItem();
            item.setTenantId(TenantContext.require());
            item.setChargeItemId(s.getChargeItemId());
            item.setItemCode(s.getItemCode());
            item.setBillingUnit(s.getBillingUnit());
            item.setInsuranceType(s.getInsuranceType());
            item.setStandardPrice(s.getStandardPrice() == null ? BigDecimal.ZERO : s.getStandardPrice());
            // 病历划价时的价格就是承诺给患者的价格，生成账单按快照原值带入，
            // 不重新读价目表：避免定稿后调价让患者实付金额发生变化。
            item.setManualItem(s.getChargeItemId() == null ? 1 : 0);            item.setItemName(s.getItemName());
            BigDecimal qty = ClinicSupport.money(s.getQuantity(), "数量");
            BigDecimal price = ClinicSupport.money(s.getUnitPrice(), "单价");
            item.setQuantity(qty);
            item.setUnitPrice(price);
            item.setAmount(qty.multiply(price).setScale(2, RoundingMode.HALF_UP));
            item.setSource("RECORD");
            item.setCreatedAt(LocalDateTime.now());
            rows.add(item);
        }
        return persist(recordId, patientId, discountAmount, couponCode, pointsUsed,
                rows, "由病历划价生成");
    }

    @Transactional
    public BillDetail createManual(BillCommand cmd) {
        requirePatient(cmd.clinicPatientId());
        if (cmd.items() == null || cmd.items().isEmpty()) {
            throw new BizException(400, "账单至少要有一条明细");
        }
        Long tenantId = TenantContext.require();
        LocalDateTime now = LocalDateTime.now();
        List<BillItem> rows = new ArrayList<>();
        for (BillItemCommand c : cmd.items()) {
            rows.add(buildManualItem(c, tenantId, now));
        }
        return persist(cmd.recordId(), cmd.clinicPatientId(), cmd.discountAmount(),
                cmd.couponCode(), cmd.pointsUsed(), rows, cmd.remark());
    }

    /**
     * 手工开单明细：引用价目时名称、单价、单位、医保类别全部取服务端价目并落快照；
     * 未引用价目的行标记 manual=1，后续改价/退费按手工项走审批。
     */
    private BillItem buildManualItem(BillItemCommand c, Long tenantId, LocalDateTime now) {
        BigDecimal qty = ClinicSupport.money(c.quantity(), "数量");
        if (qty.signum() <= 0) {
            throw new BizException(400, "数量必须大于 0");
        }
        BillItem item = new BillItem();
        item.setTenantId(tenantId);
        item.setQuantity(qty);
        item.setSource("MANUAL");
        item.setCreatedAt(now);
        if (c.chargeItemId() != null) {
            ChargeItem ci = chargeCatalog.require(c.chargeItemId());
            BigDecimal price = ClinicSupport.money(ci.getOutpatientPrice(), "价目单价");
            item.setChargeItemId(ci.getId());
            item.setItemCode(ci.getCode());
            item.setCategory(ClinicSupport.trimToNull(ci.getCategory()));
            item.setBillingUnit(ClinicSupport.trimToNull(ci.getBillingUnit()));
            item.setInsuranceType(ClinicSupport.trimToNull(ci.getMedicalInsurance()));
            item.setStandardPrice(price);
            item.setManualItem(0);
            item.setItemName(ci.getName());
            item.setUnitPrice(price);
        } else {
            item.setItemName(ClinicSupport.requireText(c.itemName(), "收费项目名称", 128));
            item.setUnitPrice(ClinicSupport.money(c.unitPrice(), "单价"));
            item.setStandardPrice(BigDecimal.ZERO);
            item.setManualItem(1);
        }
        item.setAmount(qty.multiply(item.getUnitPrice()).setScale(2, RoundingMode.HALF_UP));
        return item;
    }

    private BillDetail persist(Long recordId, Long patientId, BigDecimal discount,
                               String couponCode, Integer pointsUsed,
                               List<BillItem> rows, String remark) {
        Long tenantId = TenantContext.require();
        LocalDateTime now = LocalDateTime.now();
        Bill b = new Bill();
        b.setTenantId(tenantId);
        b.setBillNo(nextBillNo());
        b.setClinicPatientId(patientId);
        b.setRecordId(recordId);
        b.setDiscountAmount(ClinicSupport.money(discount, "优惠金额"));
        b.setPaidAmount(BigDecimal.ZERO);
        b.setRefundedAmount(BigDecimal.ZERO);
        b.setStatus("UNPAID");
        b.setRemark(ClinicSupport.trimToNull(remark));
        b.setCreatedBy(ClinicSupport.currentOperator());
        b.setCreatedAt(now);
        b.setUpdatedAt(now);

        BigDecimal total = BigDecimal.ZERO;
        for (BillItem item : rows) {
            total = total.add(item.getAmount());
        }
        total = total.setScale(2, RoundingMode.HALF_UP);
        BigDecimal manualDiscount = b.getDiscountAmount();
        if (manualDiscount.compareTo(total) > 0) {
            throw new BizException(400, "优惠金额不能超过明细合计");
        }
        BigDecimal afterManual = total.subtract(manualDiscount).setScale(2, RoundingMode.HALF_UP);
        CouponQuote coupon = couponService.quote(couponCode, patientId, afterManual);
        BigDecimal couponDiscount = coupon == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : coupon.discount();
        BigDecimal afterCoupon = afterManual.subtract(couponDiscount).setScale(2, RoundingMode.HALF_UP);
        // 代金券先抵扣，积分只作用于剩余金额；券已覆盖全部应收时不再扣积分。
        PointsUse points = afterCoupon.signum() > 0
                ? pointsService.quote(patientId, pointsUsed, afterCoupon) : null;
        BigDecimal pointsDiscount = points == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : points.discount();
        b.setCouponDiscount(couponDiscount);
        b.setCouponClaimId(coupon == null ? null : coupon.claim().getId());
        b.setPointsUsed(points == null ? 0 : points.points());
        b.setPointsDiscount(pointsDiscount);
        b.setDiscountAmount(manualDiscount.add(couponDiscount).add(pointsDiscount)
                .setScale(2, RoundingMode.HALF_UP));
        b.setTotalAmount(total);
        b.setReceivable(total.subtract(b.getDiscountAmount()).setScale(2, RoundingMode.HALF_UP));
        if (b.getReceivable().signum() < 0
                || (b.getReceivable().signum() == 0 && coupon == null && points == null)) {
            throw new BizException(400, "应收金额必须大于 0");
        }
        billMapper.insert(b);
        for (BillItem item : rows) {
            item.setBillId(b.getId());
            itemMapper.insert(item);
        }
        couponService.lock(coupon, b.getId());
        pointsService.deduct(points, b.getId());
        // 券或积分覆盖全部应收时无需收款流水，直接结清并核销。
        if (b.getReceivable().signum() == 0) {
            refresh(b);
        }
        return detail(b.getId());
    }

    @Transactional
    public Bill pay(Long billId, PayCommand cmd) {
        Bill b = mustExist(billId);
        assertActive(b);
        BigDecimal amount = ClinicSupport.positiveMoney(cmd.amount(), "收款金额");
        BigDecimal remain = outstanding(b);
        if (amount.compareTo(remain) > 0) {
            throw new BizException(400, "收款金额不能超过剩余应收 " + remain.toPlainString() + " 元");
        }
        insertPayment(b, "IN", amount, cmd.method(), cmd.tradeNo(), cmd.remark());
        return refresh(b);
    }

    @Transactional
    public Bill refund(Long billId, RefundCommand cmd) {
        Bill b = mustExist(billId);
        assertActive(b);
        BigDecimal amount = ClinicSupport.positiveMoney(cmd.amount(), "退款金额");
        BigDecimal netPaid = netPaid(b);
        if (amount.compareTo(netPaid) > 0) {
            throw new BizException(400, "退款金额不能超过净已收 " + netPaid.toPlainString() + " 元");
        }
        insertPayment(b, "OUT", amount, cmd.method(), null, cmd.remark());
        return refresh(b);
    }

    @Transactional
    public Bill voidBill(Long id) {
        Bill b = mustExist(id);
        if (netPaid(b).signum() > 0) {
            throw new BizException(400, "已收款的账单不能直接作废，请先退款");
        }
        b.setStatus("VOID");
        b.setUpdatedAt(LocalDateTime.now());
        billMapper.updateById(b);
        couponService.releaseForVoid(b);
        pointsService.releaseForVoid(b);
        return b;
    }

    private void insertPayment(Bill b, String direction, BigDecimal amount,
                               String method, String tradeNo, String remark) {
        Payment p = new Payment();
        p.setTenantId(b.getTenantId());
        p.setBillId(b.getId());
        p.setDirection(direction);
        p.setAmount(amount);
        p.setMethod(ClinicSupport.trimToNull(method));
        p.setTradeNo(ClinicSupport.trimToNull(tradeNo));
        p.setOperator(ClinicSupport.currentOperator());
        p.setOccurredAt(LocalDateTime.now());
        p.setRemark(ClinicSupport.trimToNull(remark));
        p.setCreatedAt(p.getOccurredAt());
        paymentMapper.insert(p);
    }

    /** 从流水重算已收/已退并推导状态；这是状态唯一入口。 */
    private Bill refresh(Bill b) {
        BigDecimal in = sum("IN", b.getId());
        BigDecimal out = sum("OUT", b.getId());
        b.setPaidAmount(in);
        b.setRefundedAmount(out);
        BigDecimal net = in.subtract(out).setScale(2, RoundingMode.HALF_UP);
        if (b.getReceivable().signum() == 0 && out.signum() == 0) {
            b.setStatus("PAID");
        } else if (out.signum() > 0 && net.signum() <= 0) {
            b.setStatus("REFUNDED");
        } else if (net.signum() <= 0) {
            b.setStatus("UNPAID");
        } else if (net.compareTo(b.getReceivable()) < 0) {
            b.setStatus("PARTIAL");
        } else {
            b.setStatus("PAID");
        }
        b.setUpdatedAt(LocalDateTime.now());
        billMapper.updateById(b);
        couponService.settleIfPaid(b);
        return b;
    }

    private BigDecimal sum(String direction, Long billId) {
        List<Payment> rows = paymentMapper.selectList(new LambdaQueryWrapper<Payment>()
                .eq(Payment::getBillId, billId).eq(Payment::getDirection, direction));
        BigDecimal total = BigDecimal.ZERO;
        for (Payment p : rows) {
            total = total.add(p.getAmount() == null ? BigDecimal.ZERO : p.getAmount());
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal netPaid(Bill b) {
        return (b.getPaidAmount() == null ? BigDecimal.ZERO : b.getPaidAmount())
                .subtract(b.getRefundedAmount() == null ? BigDecimal.ZERO : b.getRefundedAmount())
                .setScale(2, RoundingMode.HALF_UP);
    }

    /** 剩余应收 = 应收 - 净已收，且不为负。 */
    private BigDecimal outstanding(Bill b) {
        BigDecimal left = b.getReceivable().subtract(netPaid(b));
        return left.signum() < 0 ? BigDecimal.ZERO : left.setScale(2, RoundingMode.HALF_UP);
    }

    private void requirePatient(Long patientId) {
        if (patientId == null) {
            throw new BizException(400, "缺少患者档案");
        }
        ClinicPatient p = patientMapper.selectById(patientId);
        if (p == null || (p.getDeleted() != null && p.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
    }

    private Bill mustExist(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少账单 ID");
        }
        Bill b = billMapper.selectById(id);
        if (b == null) {
            throw new BizException(404, "账单不存在");
        }
        return b;
    }

    private void assertActive(Bill b) {
        if ("VOID".equals(b.getStatus())) {
            throw new BizException(400, "账单已作废，不能收退款");
        }
    }

    private String nextBillNo() {
        String prefix = "B" + LocalDate.now().format(NO_DATE);
        for (int i = 0; i < 20; i++) {
            String no = prefix + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
            Long exists = billMapper.selectCount(new LambdaQueryWrapper<Bill>()
                    .eq(Bill::getBillNo, no));
            if (exists == 0) {
                return no;
            }
        }
        throw new BizException(500, "单号生成失败，请重试");
    }
}
