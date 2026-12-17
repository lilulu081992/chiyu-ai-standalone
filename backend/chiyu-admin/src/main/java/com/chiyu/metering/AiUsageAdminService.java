package com.chiyu.metering;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.domain.AiUsageMonthly;
import com.chiyu.domain.Merchant;
import com.chiyu.domain.Tenant;
import com.chiyu.domain.TenantSubscription;
import com.chiyu.dto.AiUsageView;
import com.chiyu.repository.MerchantMapper;
import com.chiyu.repository.TenantMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 平台 AI 用量页：跨门店查看当月分钟、超量与预计费用。
 */
@Service
public class AiUsageAdminService {

    private final TenantMapper tenantMapper;
    private final MerchantMapper merchantMapper;
    private final AiUsageService aiUsageService;

    public AiUsageAdminService(TenantMapper tenantMapper,
                               MerchantMapper merchantMapper,
                               AiUsageService aiUsageService) {
        this.tenantMapper = tenantMapper;
        this.merchantMapper = merchantMapper;
        this.aiUsageService = aiUsageService;
    }

    public List<AiUsageView> list(String month) {
        String statMonth = month == null || month.isBlank() ? YearMonth.now().toString() : month;
        List<Tenant> stores = tenantMapper.selectList(new LambdaQueryWrapper<Tenant>()
                .orderByAsc(Tenant::getMerchantId)
                .orderByAsc(Tenant::getId));
        Map<Long, Merchant> merchants = merchantMapper.selectList(null).stream()
                .collect(Collectors.toMap(Merchant::getId, Function.identity()));
        List<AiUsageView> result = new ArrayList<>();
        for (Tenant store : stores) {
            result.add(toView(store, merchants.get(store.getMerchantId()), statMonth));
        }
        return result;
    }

    public AiUsageView settle(Long tenantId, String month) {
        String statMonth = month == null || month.isBlank() ? YearMonth.now().toString() : month;
        Tenant store = tenantMapper.selectById(tenantId);
        if (store == null) {
            return null;
        }
        Merchant merchant = store.getMerchantId() == null ? null : merchantMapper.selectById(store.getMerchantId());
        return toView(store, merchant, statMonth);
    }

    private AiUsageView toView(Tenant store, Merchant merchant, String month) {
        TenantSubscription sub = aiUsageService.subscriptionOf(store.getId());
        AiUsageMonthly usage = aiUsageService.monthly(store.getId(), month);
        long includedSeconds = usage.getIncludedSeconds() == null ? 0 : usage.getIncludedSeconds();
        // R6-P1-12：includedMinutes 统一取套餐版本的固定额度（tenant_subscription.ai_minutes_included），
        // 不再使用首月按天折算后的秒数换算，避免同一套餐出现 500/388/371 三种值；
        // 首月折算只参与超量计算（overageSeconds）。
        long usedSeconds = usage.getBillableSeconds() == null ? 0 : usage.getBillableSeconds();
        long inboundSeconds = usage.getInboundSeconds() == null ? 0 : usage.getInboundSeconds();
        long outboundSeconds = usage.getOutboundSeconds() == null ? 0 : usage.getOutboundSeconds();
        long overageSeconds = usage.getOverageSeconds() == null ? 0 : usage.getOverageSeconds();
        BigDecimal overageAmount = usage.getOverageAmount() == null ? BigDecimal.ZERO : usage.getOverageAmount();
        BigDecimal monthlyFee = sub == null || sub.getMonthlyFee() == null ? BigDecimal.ZERO : sub.getMonthlyFee();
        return new AiUsageView(
                store.getId(),
                store.getMerchantId(),
                merchant == null ? null : merchant.getName(),
                store.getName(),
                sub == null ? null : sub.getSkuCode(),
                sub == null ? "未订阅" : com.chiyu.module.ModuleCatalog.skuName(sub.getSkuCode()),
                month,
                sub == null || sub.getAiMinutesIncluded() == null ? 0 : sub.getAiMinutesIncluded(),
                minutes(inboundSeconds),
                minutes(outboundSeconds),
                minutes(usedSeconds),
                minutes(overageSeconds),
                overageAmount,
                sub == null || sub.getAiMinutesCap() == null ? 0 : sub.getAiMinutesCap(),
                sub == null || sub.getOutboundMinutesCap() == null ? 0 : sub.getOutboundMinutesCap(),
                usage.getStatus(),
                statusText(usage.getStatus()),
                monthlyFee,
                monthlyFee.add(overageAmount));
    }

    private long minutes(long seconds) {
        return (seconds + 59) / 60;
    }

    private String statusText(String status) {
        if (status == null) {
            return "正常";
        }
        return switch (status) {
            case "WARN_80" -> "已用 80%";
            case "WARN_100" -> "已用满包含额度";
            case "WARN_150" -> "超量 50%";
            case "CAPPED" -> "已达封顶，AI 已停";
            default -> "正常";
        };
    }
}
