package com.chiyu.metering;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.domain.AiUsageLedger;
import com.chiyu.domain.AiUsageMonthly;
import com.chiyu.domain.TenantSubscription;
import com.chiyu.repository.AiUsageLedgerMapper;
import com.chiyu.repository.AiUsageMonthlyMapper;
import com.chiyu.repository.TenantSubscriptionMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

/**
 * AI 电话计量与月度结算。
 * <p>
 * 计费规则（与合同一致）：
 * <ul>
 *   <li>按 6 秒取整；通话不足 5 秒不计费</li>
 *   <li>转人工即停止计费：转接时先落流水，挂机时看到已有记录不再累计</li>
 *   <li>按自然月统计；首月按天折算包含分钟</li>
 *   <li>超出包含额度按分钟计费，达到封顶（200%）后停 AI 回落门店号码</li>
 * </ul>
 */
@Service
public class AiUsageService {

    /** 计费最小单位：6 秒 */
    private static final int BILLING_UNIT_SECONDS = 6;
    /** 不足该秒数不计费 */
    private static final int FREE_SECONDS = 5;

    private static final int DEFAULT_INCLUDED_MINUTES = 500;
    private static final BigDecimal DEFAULT_OVERAGE_PRICE = new BigDecimal("0.35");
    private static final int DEFAULT_CAP_MINUTES = 1000;
    private static final int DEFAULT_OUTBOUND_CAP_MINUTES = 300;

    private final AiUsageLedgerMapper ledgerMapper;
    private final AiUsageMonthlyMapper monthlyMapper;
    private final TenantSubscriptionMapper subscriptionMapper;

    public AiUsageService(AiUsageLedgerMapper ledgerMapper,
                          AiUsageMonthlyMapper monthlyMapper,
                          TenantSubscriptionMapper subscriptionMapper) {
        this.ledgerMapper = ledgerMapper;
        this.monthlyMapper = monthlyMapper;
        this.subscriptionMapper = subscriptionMapper;
    }

    /**
     * 落一条计费流水。按 {@code providerCallId} 幂等：
     * 转人工已经落过，挂机再调用不会重复计费。
     */
    public AiUsageLedger recordCall(Long tenantId, String providerCallId, Integer direction,
                                    LocalDateTime answeredAt, LocalDateTime endedAt,
                                    String excludedReason) {
        if (tenantId == null || providerCallId == null || answeredAt == null) {
            return null;
        }
        AiUsageLedger exists = ledgerMapper.selectOne(new LambdaQueryWrapper<AiUsageLedger>()
                .eq(AiUsageLedger::getProviderCallId, providerCallId)
                .last("LIMIT 1"));
        if (exists != null) {
            return exists;
        }
        LocalDateTime end = endedAt == null ? LocalDateTime.now() : endedAt;
        long raw = Math.max(0, Duration.between(answeredAt, end).getSeconds());

        AiUsageLedger ledger = new AiUsageLedger();
        ledger.setTenantId(tenantId);
        ledger.setProviderCallId(providerCallId);
        ledger.setDirection(direction == null ? 1 : direction);
        ledger.setAnsweredAt(answeredAt);
        ledger.setEndedAt(end);
        if (raw < FREE_SECONDS) {
            ledger.setBillableSeconds(0);
            ledger.setExcludedReason(excludedReason == null ? "TOO_SHORT" : excludedReason);
        } else {
            long rounded = ((raw + BILLING_UNIT_SECONDS - 1) / BILLING_UNIT_SECONDS) * BILLING_UNIT_SECONDS;
            ledger.setBillableSeconds((int) rounded);
            ledger.setExcludedReason(excludedReason);
        }
        ledger.setCreatedAt(LocalDateTime.now());
        ledgerMapper.insert(ledger);
        return ledger;
    }

    /** 当月汇总（重算并落库） */
    public AiUsageMonthly currentMonth(Long tenantId) {
        return monthly(tenantId, YearMonth.now().toString());
    }

    /** 指定月份汇总：从流水重算，保证账单可追溯 */
    public AiUsageMonthly monthly(Long tenantId, String month) {
        YearMonth ym = YearMonth.parse(month);
        TenantSubscription sub = subscriptionOf(tenantId);

        long includedSeconds = includedSeconds(sub, ym);
        int capMinutes = capMinutes(sub);
        BigDecimal price = sub == null || sub.getAiOveragePrice() == null
                ? DEFAULT_OVERAGE_PRICE : sub.getAiOveragePrice();

        LocalDateTime start = ym.atDay(1).atStartOfDay();
        LocalDateTime end = ym.plusMonths(1).atDay(1).atStartOfDay();
        List<AiUsageLedger> rows = ledgerMapper.selectList(new LambdaQueryWrapper<AiUsageLedger>()
                .eq(AiUsageLedger::getTenantId, tenantId)
                .ge(AiUsageLedger::getAnsweredAt, start)
                .lt(AiUsageLedger::getAnsweredAt, end));

        long inbound = 0;
        long outbound = 0;
        long billable = 0;
        for (AiUsageLedger row : rows) {
            int seconds = row.getBillableSeconds() == null ? 0 : row.getBillableSeconds();
            billable += seconds;
            if (row.getDirection() != null && row.getDirection() == 2) {
                outbound += seconds;
            } else {
                inbound += seconds;
            }
        }

        long billableForOverage = capMinutes > 0
                ? Math.min(billable, (long) capMinutes * 60) : billable;
        long overage = Math.max(0, billableForOverage - includedSeconds);
        BigDecimal overageAmount = price.multiply(BigDecimal.valueOf(overage))
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);

        AiUsageMonthly monthly = monthlyMapper.selectOne(new LambdaQueryWrapper<AiUsageMonthly>()
                .eq(AiUsageMonthly::getTenantId, tenantId)
                .eq(AiUsageMonthly::getStatMonth, month)
                .last("LIMIT 1"));
        boolean insert = monthly == null;
        if (insert) {
            monthly = new AiUsageMonthly();
            monthly.setTenantId(tenantId);
            monthly.setStatMonth(month);
        }
        monthly.setInboundSeconds(inbound);
        monthly.setOutboundSeconds(outbound);
        monthly.setBillableSeconds(billable);
        monthly.setIncludedSeconds(includedSeconds);
        monthly.setOverageSeconds(overage);
        monthly.setOverageAmount(overageAmount);
        monthly.setStatus(statusOf(billable, includedSeconds, capMinutes));
        monthly.setUpdatedAt(LocalDateTime.now());
        if (insert) {
            monthlyMapper.insert(monthly);
        } else {
            monthlyMapper.updateById(monthly);
        }
        return monthly;
    }

    /** AI 总分钟是否已到封顶（200%），到达后不再接听 */
    public boolean totalCapped(Long tenantId) {
        TenantSubscription sub = subscriptionOf(tenantId);
        int cap = capMinutes(sub);
        if (cap <= 0) {
            return false;
        }
        return billableSecondsThisMonth(tenantId) >= (long) cap * 60;
    }

    /** 外呼分钟是否已到该店上限 */
    public boolean outboundCapped(Long tenantId) {
        TenantSubscription sub = subscriptionOf(tenantId);
        int cap = sub == null || sub.getOutboundMinutesCap() == null
                ? DEFAULT_OUTBOUND_CAP_MINUTES : sub.getOutboundMinutesCap();
        if (cap <= 0) {
            return false;
        }
        return outboundSecondsThisMonth(tenantId) >= (long) cap * 60;
    }

    /** 当月已用分钟（用于列表展示） */
    public long usedMinutes(Long tenantId) {
        long seconds = billableSecondsThisMonth(tenantId);
        return (seconds + 59) / 60;
    }

    /** 当月计费秒数合计；只读，不落月度表，供状态守卫高频调用 */
    public long billableSecondsThisMonth(Long tenantId) {
        return sumThisMonth(tenantId, null);
    }

    /** 当月外呼计费秒数；只读 */
    public long outboundSecondsThisMonth(Long tenantId) {
        return sumThisMonth(tenantId, 2);
    }

    private long sumThisMonth(Long tenantId, Integer direction) {
        if (tenantId == null) {
            return 0;
        }
        YearMonth ym = YearMonth.now();
        LambdaQueryWrapper<AiUsageLedger> query = new LambdaQueryWrapper<AiUsageLedger>()
                .eq(AiUsageLedger::getTenantId, tenantId)
                .ge(AiUsageLedger::getAnsweredAt, ym.atDay(1).atStartOfDay())
                .lt(AiUsageLedger::getAnsweredAt, ym.plusMonths(1).atDay(1).atStartOfDay());
        if (direction != null) {
            query.eq(AiUsageLedger::getDirection, direction);
        }
        long total = 0;
        for (AiUsageLedger row : ledgerMapper.selectList(query)) {
            total += row.getBillableSeconds() == null ? 0 : row.getBillableSeconds();
        }
        return total;
    }

    public TenantSubscription subscriptionOf(Long tenantId) {
        if (tenantId == null) {
            return null;
        }
        return subscriptionMapper.selectOne(new LambdaQueryWrapper<TenantSubscription>()
                .eq(TenantSubscription::getTenantId, tenantId)
                .last("LIMIT 1"));
    }

    private long includedSeconds(TenantSubscription sub, YearMonth ym) {
        int minutes = sub == null || sub.getAiMinutesIncluded() == null
                ? DEFAULT_INCLUDED_MINUTES : sub.getAiMinutesIncluded();
        LocalDate start = sub == null ? null : sub.getServiceStart();
        if (start == null || !YearMonth.from(start).equals(ym)) {
            return (long) minutes * 60;
        }
        int daysInMonth = ym.lengthOfMonth();
        int remaining = daysInMonth - start.getDayOfMonth() + 1;
        if (remaining >= daysInMonth) {
            return (long) minutes * 60;
        }
        // 首月按天折算
        return (long) minutes * 60 * remaining / daysInMonth;
    }

    private int capMinutes(TenantSubscription sub) {
        return sub == null || sub.getAiMinutesCap() == null
                ? DEFAULT_CAP_MINUTES : sub.getAiMinutesCap();
    }

    private String statusOf(long billable, long included, int cap) {
        if (cap > 0 && billable >= (long) cap * 60) {
            return "CAPPED";
        }
        if (included <= 0) {
            return "NORMAL";
        }
        double ratio = (double) billable / included;
        if (ratio >= 1.5) {
            return "WARN_150";
        }
        if (ratio >= 1.0) {
            return "WARN_100";
        }
        if (ratio >= 0.8) {
            return "WARN_80";
        }
        return "NORMAL";
    }
}
