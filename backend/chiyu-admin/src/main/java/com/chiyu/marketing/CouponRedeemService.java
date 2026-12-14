package com.chiyu.marketing;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.CouponRedeemLog;
import com.chiyu.domain.MarketingClaim;
import com.chiyu.domain.Tenant;
import com.chiyu.module.ModuleCatalog;
import com.chiyu.module.TenantModuleService;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.CouponRedeemLogMapper;
import com.chiyu.repository.MarketingClaimMapper;
import com.chiyu.repository.TenantMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 代金券查询、占用、核销与释放。
 * 正常状态沿 GRANTED -> LOCKED -> USED 前进；净已收为 0 的账单作废时释放为 GRANTED。
 */
@Service
public class CouponRedeemService {

    private final MarketingClaimMapper claimMapper;
    private final CouponRedeemLogMapper logMapper;
    private final ClinicPatientMapper patientMapper;
    private final TenantMapper tenantMapper;
    private final TenantModuleService moduleService;

    public CouponRedeemService(MarketingClaimMapper claimMapper,
                               CouponRedeemLogMapper logMapper,
                               ClinicPatientMapper patientMapper,
                               TenantMapper tenantMapper,
                               TenantModuleService moduleService) {
        this.claimMapper = claimMapper;
        this.logMapper = logMapper;
        this.patientMapper = patientMapper;
        this.tenantMapper = tenantMapper;
        this.moduleService = moduleService;
    }

    public record CouponQuote(MarketingClaim claim, BigDecimal discount) {
    }

    /** 收费页查询患者当前可用券；amount 为扣除手工优惠后的订单金额。 */
    public List<MarketingClaim> available(Long clinicPatientId, BigDecimal amount) {
        Long tenantId = TenantContext.require();
        assertMarketingEnabled(tenantId);
        ClinicPatient patient = requirePatient(clinicPatientId, tenantId);
        if (patient.getPatientId() == null) {
            return List.of();
        }
        BigDecimal orderAmount = nonNegative(amount);
        if (orderAmount.signum() <= 0) {
            return List.of();
        }
        LocalDateTime now = LocalDateTime.now();
        return claimMapper.selectList(new LambdaQueryWrapper<MarketingClaim>()
                        .eq(MarketingClaim::getTenantId, tenantId)
                        .eq(MarketingClaim::getPatientId, patient.getPatientId())
                        .eq(MarketingClaim::getRewardType, "COUPON")
                        .eq(MarketingClaim::getStatus, "GRANTED")
                        .orderByAsc(MarketingClaim::getValidTo)
                        .orderByDesc(MarketingClaim::getCreatedAt))
                .stream()
                .filter(c -> withinValidity(c, now))
                .filter(c -> orderAmount.compareTo(minSpend(c)) >= 0)
                .toList();
    }

    /** 患者在本门店的全部代金券（含已使用、已作废），用于档案页手工管理。 */
    public List<MarketingClaim> patientCoupons(Long clinicPatientId) {
        Long tenantId = TenantContext.require();
        ClinicPatient patient = requirePatient(clinicPatientId, tenantId);
        if (patient.getPatientId() == null) {
            return List.of();
        }
        return claimMapper.selectList(new LambdaQueryWrapper<MarketingClaim>()
                .eq(MarketingClaim::getTenantId, tenantId)
                .eq(MarketingClaim::getPatientId, patient.getPatientId())
                .eq(MarketingClaim::getRewardType, "COUPON")
                .orderByDesc(MarketingClaim::getCreatedAt)
                .last("LIMIT 100"));
    }

    /**
     * 门店后台手工发券。券不挂活动，活动列表与领取统计不受影响；
     * 面额必须为整数元，与小程序侧的面额展示口径一致。
     */
    @Transactional
    public MarketingClaim grantManual(Long clinicPatientId, BigDecimal faceValue,
                                      BigDecimal minSpend, Integer validDays, String remark) {
        Long tenantId = TenantContext.require();
        assertMarketingEnabled(tenantId);
        ClinicPatient patient = requirePatient(clinicPatientId, tenantId);
        if (patient.getPatientId() == null) {
            throw new BizException(400, "请先关联小程序患者，再发放代金券");
        }
        BigDecimal value = money(faceValue);
        if (value.signum() <= 0) {
            throw new BizException(400, "代金券面额必须大于 0");
        }
        if (value.compareTo(new BigDecimal("1000000")) > 0) {
            throw new BizException(400, "代金券面额过大");
        }
        if (value.stripTrailingZeros().scale() > 0) {
            throw new BizException(400, "代金券面额必须为整数元");
        }
        BigDecimal threshold = money(minSpend);
        if (threshold.signum() < 0) {
            throw new BizException(400, "使用门槛不能为负数");
        }
        int days = validDays == null || validDays <= 0 ? 30 : validDays;
        if (days > 3650) {
            throw new BizException(400, "有效期不能超过 3650 天");
        }
        Tenant tenant = tenantMapper.selectById(tenantId);
        MarketingClaim claim = new MarketingClaim();
        claim.setTenantId(tenantId);
        claim.setCampaignId(null);
        claim.setPatientId(patient.getPatientId());
        claim.setPatientName(patient.getName());
        claim.setPhoneMasked(patient.getPhoneMasked());
        claim.setSource("STORE");
        claim.setCampaignTitle("门店手工发放");
        claim.setStoreName(tenant == null ? null : tenant.getName());
        claim.setRewardType("COUPON");
        claim.setRewardName(value.intValueExact() + " 元代金券");
        claim.setRewardValue(value.intValueExact());
        claim.setRewardUnit("元");
        claim.setRewardCode(nextRewardCode(tenantId));
        claim.setStatus("GRANTED");
        claim.setMinSpend(threshold);
        LocalDateTime now = LocalDateTime.now();
        claim.setValidFrom(now);
        claim.setValidTo(now.plusDays(days));
        claim.setCreatedAt(now);
        claimMapper.insert(claim);
        writeLog(tenantId, claim.getId(), null, value, "GRANT", "GRANT:" + claim.getId(),
                currentOperator(), trimToNull(remark) == null ? "门店手工发放" : remark.trim());
        return claim;
    }

    /** 扣除（作废）一张尚未使用的代金券；已占用或已核销的券不能直接扣除。 */
    @Transactional
    public MarketingClaim revoke(Long claimId) {
        Long tenantId = TenantContext.require();
        assertMarketingEnabled(tenantId);
        MarketingClaim claim = claimId == null ? null : claimMapper.selectById(claimId);
        if (claim == null || !tenantId.equals(claim.getTenantId())
                || !"COUPON".equals(claim.getRewardType())) {
            throw new BizException(404, "代金券不存在");
        }
        int changed = claimMapper.update(null, new LambdaUpdateWrapper<MarketingClaim>()
                .eq(MarketingClaim::getId, claim.getId())
                .eq(MarketingClaim::getTenantId, tenantId)
                .eq(MarketingClaim::getStatus, "GRANTED")
                .set(MarketingClaim::getStatus, "VOID"));
        if (changed != 1) {
            String message = switch (claim.getStatus()) {
                case "LOCKED" -> "代金券已被账单占用，请先作废账单";
                case "USED" -> "代金券已核销，不能扣除";
                case "VOID" -> "代金券已作废";
                default -> "当前状态不能扣除";
            };
            throw new BizException(400, message);
        }
        writeLog(tenantId, claim.getId(), null, BigDecimal.valueOf(claim.getRewardValue()),
                "REVOKE", "REVOKE:" + claimId, currentOperator(), "门店手工扣除代金券");
        claim.setStatus("VOID");
        return claim;
    }

    /** 只校验并计算抵扣，不修改券状态；开单事务内再条件更新占用。 */
    public CouponQuote quote(String rewardCode, Long clinicPatientId, BigDecimal orderAmount) {
        // 不使用代金券时不依赖营销模块，基础版门诊收费不受影响。
        if (rewardCode == null || rewardCode.isBlank()) {
            return null;
        }
        Long tenantId = TenantContext.require();
        assertMarketingEnabled(tenantId);
        ClinicPatient patient = requirePatient(clinicPatientId, tenantId);
        if (patient.getPatientId() == null) {
            throw new BizException(400, "该患者未关联小程序身份，不能使用线上代金券");
        }
        MarketingClaim claim = claimMapper.selectOne(new LambdaQueryWrapper<MarketingClaim>()
                .eq(MarketingClaim::getTenantId, tenantId)
                .eq(MarketingClaim::getRewardCode, rewardCode.trim())
                .last("LIMIT 1"));
        if (claim == null || !patient.getPatientId().equals(claim.getPatientId())) {
            throw new BizException(404, "代金券不存在或不属于该患者");
        }
        if (!"COUPON".equals(claim.getRewardType())) {
            throw new BizException(400, "该领取记录不是代金券");
        }
        if (!"GRANTED".equals(claim.getStatus())) {
            String message = switch (claim.getStatus()) {
                case "LOCKED" -> "代金券已被其他账单占用";
                case "USED" -> "代金券已核销";
                default -> "代金券当前不可使用";
            };
            throw new BizException(400, message);
        }
        LocalDateTime now = LocalDateTime.now();
        if (!withinValidity(claim, now)) {
            throw new BizException(400, "代金券已过期或尚未生效");
        }
        BigDecimal amount = nonNegative(orderAmount);
        if (amount.signum() <= 0) {
            throw new BizException(400, "手工优惠后的金额必须大于 0，才能使用代金券");
        }
        if (amount.compareTo(minSpend(claim)) < 0) {
            throw new BizException(400, "订单未满 " + minSpend(claim).toPlainString() + " 元，不能使用该券");
        }
        BigDecimal faceValue = BigDecimal.valueOf(claim.getRewardValue() == null ? 0 : claim.getRewardValue())
                .setScale(2, RoundingMode.HALF_UP);
        if (faceValue.signum() <= 0) {
            throw new BizException(400, "代金券面额无效");
        }
        return new CouponQuote(claim, faceValue.min(amount));
    }

    /** 条件更新防止同一张券被两个并发账单同时占用。 */
    public void lock(CouponQuote quote, Long billId) {
        if (quote == null) {
            return;
        }
        MarketingClaim claim = quote.claim();
        int changed = claimMapper.update(null, new LambdaUpdateWrapper<MarketingClaim>()
                .eq(MarketingClaim::getId, claim.getId())
                .eq(MarketingClaim::getTenantId, TenantContext.require())
                .eq(MarketingClaim::getStatus, "GRANTED")
                .set(MarketingClaim::getStatus, "LOCKED")
                .set(MarketingClaim::getBillId, billId));
        if (changed != 1) {
            throw new BizException(409, "代金券刚刚被使用，请重新选择");
        }
    }

    /** 账单结清时核销；重复收款或并发回调通过条件更新保证只写一次。 */
    public void settleIfPaid(Bill bill) {
        if (bill == null || bill.getCouponClaimId() == null || !"PAID".equals(bill.getStatus())) {
            return;
        }
        MarketingClaim claim = claimMapper.selectById(bill.getCouponClaimId());
        if (claim == null || !"LOCKED".equals(claim.getStatus())
                || !bill.getId().equals(claim.getBillId())) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        String operator = currentOperator();
        int changed = claimMapper.update(null, new LambdaUpdateWrapper<MarketingClaim>()
                .eq(MarketingClaim::getId, claim.getId())
                .eq(MarketingClaim::getStatus, "LOCKED")
                .eq(MarketingClaim::getBillId, bill.getId())
                .set(MarketingClaim::getStatus, "USED")
                .set(MarketingClaim::getUsedAt, now)
                .set(MarketingClaim::getUsedBy, operator)
                .set(MarketingClaim::getRedeemAmount, money(bill.getCouponDiscount())));
        if (changed == 1) {
            writeLog(bill.getTenantId(), claim.getId(), bill.getId(), money(bill.getCouponDiscount()),
                    "REDEEM", "REDEEM:" + bill.getId(), operator,
                    "账单 " + bill.getBillNo() + " 已结清");
        }
    }

    /** 账单作废时返券；调用方已保证净已收为 0，因此零元券单和全额退款单也可安全释放。 */
    public void releaseForVoid(Bill bill) {
        if (bill == null || bill.getCouponClaimId() == null) {
            return;
        }
        MarketingClaim claim = claimMapper.selectById(bill.getCouponClaimId());
        if (claim == null || (!"LOCKED".equals(claim.getStatus()) && !"USED".equals(claim.getStatus()))
                || !bill.getId().equals(claim.getBillId())) {
            return;
        }
        String operator = currentOperator();
        int changed = claimMapper.update(null, new LambdaUpdateWrapper<MarketingClaim>()
                .eq(MarketingClaim::getId, claim.getId())
                .in(MarketingClaim::getStatus, "LOCKED", "USED")
                .eq(MarketingClaim::getBillId, bill.getId())
                .set(MarketingClaim::getStatus, "GRANTED")
                .set(MarketingClaim::getBillId, null)
                .set(MarketingClaim::getRedeemAmount, null)
                .set(MarketingClaim::getUsedBy, null)
                .set(MarketingClaim::getUsedAt, null));
        if (changed == 1) {
            writeLog(bill.getTenantId(), claim.getId(), bill.getId(), money(bill.getCouponDiscount()),
                    "RELEASE", "RELEASE:VOID:" + bill.getId(), operator,
                    "账单 " + bill.getBillNo() + " 作废，代金券已返还");
        }
    }

    public List<CouponRedeemLog> logs(Long claimId, Long billId) {
        return logMapper.selectList(new LambdaQueryWrapper<CouponRedeemLog>()
                .eq(CouponRedeemLog::getTenantId, TenantContext.require())
                .eq(claimId != null, CouponRedeemLog::getClaimId, claimId)
                .eq(billId != null, CouponRedeemLog::getBillId, billId)
                .orderByDesc(CouponRedeemLog::getCreatedAt)
                .last("LIMIT 200"));
    }

    private void writeLog(Long tenantId, Long claimId, Long billId, BigDecimal amount,
                          String action, String idempotencyKey, String operator, String remark) {
        CouponRedeemLog log = new CouponRedeemLog();
        log.setTenantId(tenantId);
        log.setClaimId(claimId);
        log.setBillId(billId);
        log.setAction(action);
        log.setAmount(amount);
        log.setOperator(operator);
        log.setIdempotencyKey(idempotencyKey);
        log.setRemark(remark);
        log.setCreatedAt(LocalDateTime.now());
        logMapper.insert(log);
    }

    /** 券码门店内唯一，冲突时重新生成，最多重试 10 次。 */
    private String nextRewardCode(Long tenantId) {
        for (int i = 0; i < 10; i++) {
            String code = "CY" + UUID.randomUUID().toString().replace("-", "")
                    .substring(0, 10).toUpperCase(Locale.ROOT);
            Long exists = claimMapper.selectCount(new LambdaQueryWrapper<MarketingClaim>()
                    .eq(MarketingClaim::getTenantId, tenantId)
                    .eq(MarketingClaim::getRewardCode, code));
            if (exists == 0) {
                return code;
            }
        }
        throw new BizException(500, "券码生成失败，请重试");
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private ClinicPatient requirePatient(Long clinicPatientId, Long tenantId) {
        ClinicPatient patient = clinicPatientId == null ? null : patientMapper.selectById(clinicPatientId);
        if (patient == null || !tenantId.equals(patient.getTenantId())
                || (patient.getDeleted() != null && patient.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
        return patient;
    }

    private void assertMarketingEnabled(Long tenantId) {
        if (!moduleService.isEnabled(tenantId, ModuleCatalog.MARKETING)) {
            throw new BizException(403, "当前门店未开通营销模块，不能使用代金券");
        }
    }

    private boolean withinValidity(MarketingClaim claim, LocalDateTime now) {
        return (claim.getValidFrom() == null || !now.isBefore(claim.getValidFrom()))
                && (claim.getValidTo() == null || !now.isAfter(claim.getValidTo()));
    }

    private BigDecimal minSpend(MarketingClaim claim) {
        return money(claim.getMinSpend());
    }

    private BigDecimal nonNegative(BigDecimal value) {
        BigDecimal amount = money(value);
        if (amount.signum() < 0) {
            throw new BizException(400, "订单金额不能为负数");
        }
        return amount;
    }

    private BigDecimal money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }

    private String currentOperator() {
        try {
            return AuthContext.require().username();
        } catch (RuntimeException e) {
            return "system";
        }
    }
}
