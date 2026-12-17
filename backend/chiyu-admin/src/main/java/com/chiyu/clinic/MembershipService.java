package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.MembershipRule;
import com.chiyu.domain.Payment;
import com.chiyu.dto.MembershipCommands.RuleCommand;
import com.chiyu.repository.BillMapper;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.MembershipRuleMapper;
import com.chiyu.repository.PaymentMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 会员等级：按累计实收自动升级，并把折扣率提供给开单/报价。
 * <p>
 * 四条口径：
 * <ol>
 *   <li>累计实收 = 该患者所有有效账单的「收款 - 退款」，由 payment 流水重算，不存两份账；</li>
 *   <li>等级 = 门槛 ≤ 累计实收的最高一档，门槛含本数；</li>
 *   <li>只升不降：退费让金额回落时不自动降级，避免权益抖动，降级由人工调整；</li>
 *   <li>折扣只提供「建议值」，真正落单仍由收银/医生确认并固化在单据上，
 *       后续改规则不影响历史单。</li>
 * </ol>
 */
@Service
public class MembershipService {

    private static final Logger log = LoggerFactory.getLogger(MembershipService.class);
    private static final Pattern CODE = Pattern.compile("[A-Z0-9_]{2,32}");

    /** 新门店的默认三档：不配也能用，配了以门店为准。 */
    private static final List<Object[]> DEFAULTS = List.of(
            new Object[]{"NORMAL", "普通会员", new BigDecimal("0"), new BigDecimal("1.0000"), new BigDecimal("1.00")},
            new Object[]{"SILVER", "银卡会员", new BigDecimal("3000"), new BigDecimal("0.9500"), new BigDecimal("1.20")},
            new Object[]{"GOLD", "金卡会员", new BigDecimal("10000"), new BigDecimal("0.9000"), new BigDecimal("1.50")}
    );

    private final MembershipRuleMapper ruleMapper;
    private final ClinicPatientMapper patientMapper;
    private final BillMapper billMapper;
    private final PaymentMapper paymentMapper;

    public MembershipService(MembershipRuleMapper ruleMapper,
                             ClinicPatientMapper patientMapper,
                             BillMapper billMapper,
                             PaymentMapper paymentMapper) {
        this.ruleMapper = ruleMapper;
        this.patientMapper = patientMapper;
        this.billMapper = billMapper;
        this.paymentMapper = paymentMapper;
    }

    /**
     * 患者会员视图。{@code amount} 非空时一并给出该金额下的建议折扣金额，
     * 供开单页「按会员折扣填优惠」使用。
     */
    public record MemberProfile(Long clinicPatientId, String levelCode, String levelName,
                                BigDecimal discountRate, BigDecimal pointsRate,
                                BigDecimal totalSpent, LocalDateTime memberSince,
                                String nextLevelName, BigDecimal nextThreshold, BigDecimal amountToNext,
                                BigDecimal amount, BigDecimal suggestedDiscount) {
    }

    public List<MembershipRule> rules() {
        ensureDefaults();
        return ruleMapper.selectList(new LambdaQueryWrapper<MembershipRule>()
                .orderByAsc(MembershipRule::getThresholdAmount)
                .orderByAsc(MembershipRule::getSortNo)
                .orderByAsc(MembershipRule::getId));
    }

    /** 首次进入会员页时按门店初始化默认三档；重复调用不会覆盖门店已改过的规则。 */
    @Transactional
    public void ensureDefaults() {
        Long tenantId = TenantContext.require();
        Long count = ruleMapper.selectCount(new LambdaQueryWrapper<MembershipRule>()
                .eq(MembershipRule::getTenantId, tenantId));
        if (count != null && count > 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < DEFAULTS.size(); i++) {
            Object[] row = DEFAULTS.get(i);
            MembershipRule r = new MembershipRule();
            r.setTenantId(tenantId);
            r.setLevelCode((String) row[0]);
            r.setLevelName((String) row[1]);
            r.setThresholdAmount((BigDecimal) row[2]);
            r.setDiscountRate((BigDecimal) row[3]);
            r.setPointsRate((BigDecimal) row[4]);
            r.setStatus(1);
            r.setSortNo(i * 10);
            r.setCreatedAt(now);
            r.setUpdatedAt(now);
            ruleMapper.insert(r);
        }
    }

    @Transactional
    public MembershipRule createRule(RuleCommand cmd) {
        return save(null, cmd);
    }

    @Transactional
    public MembershipRule updateRule(Long id, RuleCommand cmd) {
        return save(id, cmd);
    }

    /** 停用只改状态，历史患者的等级快照与已固化折扣不受影响。 */
    @Transactional
    public MembershipRule disableRule(Long id) {
        MembershipRule rule = mustRule(id);
        rule.setStatus(0);
        rule.setUpdatedAt(LocalDateTime.now());
        ruleMapper.updateById(rule);
        return rule;
    }

    public MemberProfile profile(Long clinicPatientId, BigDecimal amount) {
        ClinicPatient p = mustPatient(clinicPatientId);
        BigDecimal spent = totalSpent(clinicPatientId);
        List<MembershipRule> active = activeRules();
        MembershipRule current = pick(active, spent);
        // 只升不降：退费让累计实收回落时，已入会等级仍然生效，权益不跟着金额抖动
        MembershipRule stored = p.getMemberLevel() == null ? null : active.stream()
                .filter(r -> r.getLevelCode().equals(p.getMemberLevel()))
                .findFirst().orElse(null);
        if (stored != null && (current == null
                || money(stored.getThresholdAmount()).compareTo(money(current.getThresholdAmount())) > 0)) {
            current = stored;
        }
        BigDecimal currentThreshold = current == null ? BigDecimal.ZERO : money(current.getThresholdAmount());
        MembershipRule next = active.stream()
                .filter(r -> money(r.getThresholdAmount()).compareTo(currentThreshold) > 0)
                .min(Comparator.comparing(r -> money(r.getThresholdAmount())))
                .orElse(null);

        BigDecimal rate = current == null ? BigDecimal.ONE.setScale(4) : money(rate(current));
        BigDecimal amountValue = amount == null ? null : money(amount);
        BigDecimal suggested = amountValue == null ? null : suggestedDiscount(amountValue, rate);

        return new MemberProfile(p.getId(),
                current == null ? null : current.getLevelCode(),
                current == null ? "未评级" : current.getLevelName(),
                rate,
                current == null ? BigDecimal.ONE : current.getPointsRate(),
                spent,
                p.getMemberSince(),
                next == null ? null : next.getLevelName(),
                next == null ? null : money(next.getThresholdAmount()),
                next == null ? null : money(next.getThresholdAmount()).subtract(spent).max(BigDecimal.ZERO),
                amountValue, suggested);
    }

    /**
     * 按流水重算累计实收并尝试升级。供收款、退款成功后调用；
     * 只写 total_spent 与「更高的」等级，不会因为退费降级。
     */
    @Transactional
    public MemberProfile recalc(Long clinicPatientId) {
        ClinicPatient p = mustPatient(clinicPatientId);
        BigDecimal spent = totalSpent(clinicPatientId);
        List<MembershipRule> active = activeRules();
        MembershipRule target = pick(active, spent);

        p.setTotalSpent(spent);
        if (target != null) {
            MembershipRule currentRule = active.stream()
                    .filter(r -> r.getLevelCode().equals(p.getMemberLevel()))
                    .findFirst().orElse(null);
            boolean lowerThanCurrent = currentRule != null
                    && money(currentRule.getThresholdAmount()).compareTo(money(target.getThresholdAmount())) > 0;
            if (!lowerThanCurrent && !target.getLevelCode().equals(p.getMemberLevel())) {
                p.setMemberLevel(target.getLevelCode());
                p.setMemberSince(LocalDateTime.now());
            }
        }
        p.setUpdatedAt(LocalDateTime.now());
        patientMapper.updateById(p);
        return profile(clinicPatientId, null);
    }

    /** 收款链路专用：会员计算失败不能影响已完成的收款。 */
    public void recalcQuietly(Long clinicPatientId) {
        if (clinicPatientId == null) {
            return;
        }
        try {
            recalc(clinicPatientId);
        } catch (RuntimeException e) {
            log.warn("会员等级重算失败（不影响收款）：患者 {}，{}", clinicPatientId, e.getMessage());
        }
    }

    // ------------------------------------------------------------------ 内部

    private MembershipRule save(Long id, RuleCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "会员规则内容不能为空");
        }
        String code = ClinicSupport.requireText(cmd.levelCode(), "等级编码", 32).trim().toUpperCase();
        if (!CODE.matcher(code).matches()) {
            throw new BizException(400, "等级编码只能由大写字母、数字、下划线组成，长度 2-32");
        }
        String name = ClinicSupport.requireText(cmd.levelName(), "等级名称", 64);
        BigDecimal threshold = ClinicSupport.money(cmd.thresholdAmount(), "门槛金额");
        if (threshold.signum() < 0) {
            throw new BizException(400, "门槛金额不能为负数");
        }
        BigDecimal rate = cmd.discountRate() == null ? BigDecimal.ONE : cmd.discountRate();
        if (rate.signum() <= 0 || rate.compareTo(BigDecimal.ONE) > 0) {
            throw new BizException(400, "折扣率必须在 (0, 1] 之间，如 0.9 表示 9 折");
        }
        BigDecimal pointsRate = cmd.pointsRate() == null ? BigDecimal.ONE : cmd.pointsRate();
        if (pointsRate.signum() <= 0) {
            throw new BizException(400, "积分倍率必须大于 0");
        }

        MembershipRule rule = id == null ? new MembershipRule() : mustRule(id);
        if (id == null) {
            rule.setTenantId(TenantContext.require());
            rule.setStatus(1);
            rule.setCreatedAt(LocalDateTime.now());
        }
        Long duplicated = ruleMapper.selectCount(new LambdaQueryWrapper<MembershipRule>()
                .eq(MembershipRule::getLevelCode, code)
                .ne(id != null, MembershipRule::getId, id));
        if (duplicated != null && duplicated > 0) {
            throw new BizException(400, "等级编码 " + code + " 已存在");
        }
        rule.setLevelCode(code);
        rule.setLevelName(name);
        rule.setThresholdAmount(threshold);
        rule.setDiscountRate(rate.setScale(4, RoundingMode.HALF_UP));
        rule.setPointsRate(pointsRate.setScale(2, RoundingMode.HALF_UP));
        rule.setSortNo(cmd.sortNo() == null ? 0 : cmd.sortNo());
        rule.setRemark(ClinicSupport.trimToNull(cmd.remark()));
        rule.setUpdatedAt(LocalDateTime.now());
        if (id == null) {
            ruleMapper.insert(rule);
            // 规则变了，按新门槛重算所有已有会员，避免等级与门槛长期不一致
            recalcAll();
        } else {
            ruleMapper.updateById(rule);
            recalcAll();
        }
        return rule;
    }

    private void recalcAll() {
        List<ClinicPatient> patients = patientMapper.selectList(new LambdaQueryWrapper<ClinicPatient>()
                .and(w -> w.isNotNull(ClinicPatient::getMemberLevel)
                        .or().gt(ClinicPatient::getTotalSpent, BigDecimal.ZERO)));
        for (ClinicPatient p : patients) {
            try {
                recalc(p.getId());
            } catch (RuntimeException e) {
                log.warn("会员重算跳过患者 {}：{}", p.getId(), e.getMessage());
            }
        }
    }

    private List<MembershipRule> activeRules() {
        ensureDefaults();
        return ruleMapper.selectList(new LambdaQueryWrapper<MembershipRule>()
                .eq(MembershipRule::getStatus, 1)
                .orderByAsc(MembershipRule::getThresholdAmount));
    }

    private MembershipRule pick(List<MembershipRule> rules, BigDecimal spent) {
        return rules.stream()
                .filter(r -> money(r.getThresholdAmount()).compareTo(spent) <= 0)
                .max(Comparator.comparing(r -> money(r.getThresholdAmount())))
                .orElse(null);
    }

    /**
     * 累计实收：有效账单上的收款减退款；作废账单不计。
     * <p>
     * 资金唯一真相源是 Payment 流水，与 FinanceService 的实收口径一致：
     * 只有明确 IN 计入收款、明确 OUT 计入退款，未知 direction 一律忽略。
     * 患者档案详情在读取时调用本方法回算，避免 total_spent 历史脏值停留在 0。
     */
    public BigDecimal totalSpent(Long clinicPatientId) {
        List<Bill> bills = billMapper.selectList(new LambdaQueryWrapper<Bill>()
                .eq(Bill::getClinicPatientId, clinicPatientId)
                .ne(Bill::getStatus, "VOID"));
        if (bills.isEmpty()) {
            return BigDecimal.ZERO.setScale(2);
        }
        List<Long> ids = bills.stream().map(Bill::getId).toList();
        List<Payment> payments = paymentMapper.selectList(new LambdaQueryWrapper<Payment>()
                .in(Payment::getBillId, ids));
        BigDecimal net = BigDecimal.ZERO;
        for (Payment pay : payments) {
            BigDecimal amount = money(pay.getAmount());
            if ("IN".equals(pay.getDirection())) {
                net = net.add(amount);
            } else if ("OUT".equals(pay.getDirection())) {
                net = net.subtract(amount);
            }
        }
        return net.setScale(2, RoundingMode.HALF_UP);
    }

    /** 折扣金额 = 金额 × (1 - 折扣率)，向下取到分，避免多收患者一分钱。 */
    private BigDecimal suggestedDiscount(BigDecimal amount, BigDecimal rate) {
        BigDecimal discount = amount.multiply(BigDecimal.ONE.subtract(rate)).setScale(2, RoundingMode.DOWN);
        return discount.min(amount);
    }

    private BigDecimal rate(MembershipRule rule) {
        return rule.getDiscountRate() == null ? BigDecimal.ONE : rule.getDiscountRate();
    }

    private static BigDecimal money(BigDecimal v) {
        return v == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : v.setScale(2, RoundingMode.HALF_UP);
    }

    private MembershipRule mustRule(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少规则 ID");
        }
        MembershipRule rule = ruleMapper.selectById(id);
        if (rule == null) {
            throw new BizException(404, "会员规则不存在");
        }
        return rule;
    }

    private ClinicPatient mustPatient(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少患者档案");
        }
        ClinicPatient p = patientMapper.selectById(id);
        if (p == null || (p.getDeleted() != null && p.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
        return p;
    }
}
