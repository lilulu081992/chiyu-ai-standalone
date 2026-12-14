package com.chiyu.merchant;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.domain.AiUsageMonthly;
import com.chiyu.domain.Merchant;
import com.chiyu.domain.Tenant;
import com.chiyu.domain.TenantSubscription;
import com.chiyu.dto.MerchantSubscriptionsView;
import com.chiyu.dto.StoreFinanceView;
import com.chiyu.dto.StoreSubscriptionCommand;
import com.chiyu.metering.AiUsageService;
import com.chiyu.module.ModuleCatalog;
import com.chiyu.module.TenantModuleService;
import com.chiyu.repository.MerchantMapper;
import com.chiyu.repository.TenantMapper;
import com.chiyu.repository.TenantSubscriptionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 平台维护门店订阅：套餐、服务期、模块与 AI 额度。
 * <p>
 * 套餐决定价格与 AI 分钟数，模块决定菜单与接口。两者分开保存：
 * 平台可以给门店买「增长包」但临时关掉营销菜单，价格仍按增长包收。
 */
@Service
public class TenantSubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(TenantSubscriptionService.class);

    private final MerchantMapper merchantMapper;
    private final TenantMapper tenantMapper;
    private final TenantSubscriptionMapper subscriptionMapper;
    private final TenantModuleService moduleService;
    private final AiUsageService aiUsageService;
    private final ServiceGuard serviceGuard;

    public TenantSubscriptionService(MerchantMapper merchantMapper,
                                     TenantMapper tenantMapper,
                                     TenantSubscriptionMapper subscriptionMapper,
                                     TenantModuleService moduleService,
                                     AiUsageService aiUsageService,
                                     ServiceGuard serviceGuard) {
        this.merchantMapper = merchantMapper;
        this.tenantMapper = tenantMapper;
        this.subscriptionMapper = subscriptionMapper;
        this.moduleService = moduleService;
        this.aiUsageService = aiUsageService;
        this.serviceGuard = serviceGuard;
    }

    public MerchantSubscriptionsView view(Long merchantId) {
        Merchant merchant = mustExist(merchantId);
        List<Tenant> stores = storesOf(merchantId);
        List<MerchantSubscriptionsView.StoreSubscription> rows = new ArrayList<>();
        for (Tenant store : stores) {
            rows.add(toView(store, merchant));
        }
        List<MerchantSubscriptionsView.Sku> skus = ModuleCatalog.skus().stream()
                .map(s -> new MerchantSubscriptionsView.Sku(s.code(), s.name(), s.description(),
                        s.monthlyFee(), s.moduleCodes(), s.aiMinutesIncluded(),
                        s.aiOveragePrice(), s.aiMinutesCap(), s.outboundMinutesCap()))
                .toList();
        return new MerchantSubscriptionsView(merchantId, rows, skus);
    }

    @Transactional
    public MerchantSubscriptionsView apply(Long merchantId, StoreSubscriptionCommand cmd) {
        Merchant merchant = mustExist(merchantId);
        String skuCode = cmd.skuCode().trim().toUpperCase(Locale.ROOT);
        ModuleCatalog.SkuDef sku = ModuleCatalog.sku(skuCode)
                .orElseThrow(() -> new BizException("套餐不存在：" + cmd.skuCode()));

        List<Tenant> targets = resolveTargets(merchantId, cmd.tenantIds());
        if (targets.isEmpty()) {
            throw new BizException("没有可应用的门店");
        }
        LocalDate start = cmd.serviceStart();
        LocalDate end = cmd.serviceEnd();
        if (start != null && end.isBefore(start)) {
            throw new BizException("服务到期日不能早于起始日");
        }

        Set<String> selected = new LinkedHashSet<>(ModuleCatalog.mandatoryModules());
        if (cmd.moduleCodes() == null || cmd.moduleCodes().isEmpty()) {
            selected.addAll(sku.moduleCodes());
        } else {
            for (String code : cmd.moduleCodes()) {
                if (!ModuleCatalog.knownModule(code)) {
                    throw new BizException("存在无效模块：" + code);
                }
                selected.add(code);
            }
        }
        List<String> missing = ModuleCatalog.missingDependencies(selected);
        if (!missing.isEmpty()) {
            throw new BizException(String.join("；", missing));
        }

        LocalDateTime now = LocalDateTime.now();
        boolean aiRemoved = false;
        for (Tenant store : targets) {
            TenantSubscription sub = subscriptionMapper.selectOne(
                    new LambdaQueryWrapper<TenantSubscription>()
                            .eq(TenantSubscription::getTenantId, store.getId())
                            .last("LIMIT 1"));
            boolean insert = sub == null;
            if (insert) {
                sub = new TenantSubscription();
                sub.setTenantId(store.getId());
                sub.setCreatedAt(now);
            }
            boolean hadAi = moduleService.isEnabled(store.getId(), ModuleCatalog.AI_INBOUND);
            sub.setSkuCode(sku.code());
            sub.setMonthlyFee(sku.monthlyFee());
            sub.setAiMinutesIncluded(sku.aiMinutesIncluded());
            sub.setAiOveragePrice(sku.aiOveragePrice());
            sub.setAiMinutesCap(sku.aiMinutesCap());
            sub.setOutboundMinutesCap(sku.outboundMinutesCap());
            sub.setServiceStart(start);
            sub.setServiceEnd(end);
            sub.setStatus(1);
            sub.setAutoRenew(Boolean.FALSE.equals(cmd.autoRenew()) ? 0 : 1);
            sub.setUpdatedAt(now);
            if (insert) {
                subscriptionMapper.insert(sub);
            } else {
                subscriptionMapper.updateById(sub);
            }
            moduleService.replaceModules(store.getId(), selected);
            if (hadAi && !selected.contains(ModuleCatalog.AI_INBOUND)) {
                aiRemoved = true;
            }
        }
        if (aiRemoved) {
            for (Tenant store : targets) {
                if (!moduleService.isEnabled(store.getId(), ModuleCatalog.AI_INBOUND)) {
                    serviceGuard.fallbackToOwnPhone(serviceGuard.state(store.getId()));
                }
            }
        }
        log.info("商户 {} 的 {} 家门店订阅已更新：套餐 {}，模块 {}", merchant.getId(),
                targets.size(), sku.code(), selected);
        return view(merchantId);
    }

    private List<Tenant> resolveTargets(Long merchantId, List<Long> tenantIds) {
        List<Tenant> all = storesOf(merchantId);
        if (tenantIds == null || tenantIds.isEmpty()) {
            return all;
        }
        Set<Long> ids = new LinkedHashSet<>(tenantIds);
        List<Tenant> targets = all.stream().filter(t -> ids.contains(t.getId())).toList();
        if (targets.size() != ids.size()) {
            throw new BizException("所选门店不属于该商户");
        }
        return targets;
    }

    /**
     * 门店自助视角：只看本店套餐与额度（门店概览的「套餐与额度」卡片）。
     * <p>
     * 复用 {@link #toView} 保证与平台侧数字一致；商户缺失时降级为空对象，
     * 不能让一条脏数据把整个概览页打挂。
     */
    public StoreFinanceView.Subscription storeFinance(Long tenantId) {
        Tenant store = tenantId == null ? null : tenantMapper.selectById(tenantId);
        if (store == null) {
            throw new BizException(404, "门店不存在");
        }
        Merchant merchant = store.getMerchantId() == null
                ? null : merchantMapper.selectById(store.getMerchantId());
        if (merchant == null) {
            merchant = new Merchant();
        }
        MerchantSubscriptionsView.StoreSubscription v = toView(store, merchant);
        TenantSubscription sub = moduleService.subscriptionOf(tenantId);
        boolean autoRenew = sub != null && sub.getAutoRenew() != null && sub.getAutoRenew() == 1;
        return new StoreFinanceView.Subscription(
                v.skuCode(), v.skuName(), v.monthlyFee(),
                v.aiMinutesIncluded(), v.aiMinutesCap(), v.aiOveragePrice(), v.outboundMinutesCap(),
                v.aiUsedMinutes(), v.aiOverageMinutes(), v.aiOverageAmount(), v.outboundUsedMinutes(),
                v.serviceStart(), v.serviceEnd(), v.statusText(), v.active(), autoRenew);
    }

    private MerchantSubscriptionsView.StoreSubscription toView(Tenant store, Merchant merchant) {
        TenantSubscription sub = moduleService.subscriptionOf(store.getId());
        Set<String> subscribed = moduleService.subscribedModules(store.getId());
        Set<String> enabled = moduleService.enabledModules(store.getId());
        List<MerchantSubscriptionsView.ModuleView> modules = ModuleCatalog.modules().stream()
                .map(m -> new MerchantSubscriptionsView.ModuleView(m.code(), m.name(), m.group(),
                        m.description(), m.mandatory(), subscribed.contains(m.code())))
                .toList();

        String month = YearMonth.now().toString();
        AiUsageMonthly usage = aiUsageService.monthly(store.getId(), month);
        long includedSeconds = usage.getIncludedSeconds() == null ? 0 : usage.getIncludedSeconds();
        long usedSeconds = usage.getBillableSeconds() == null ? 0 : usage.getBillableSeconds();
        long overageSeconds = usage.getOverageSeconds() == null ? 0 : usage.getOverageSeconds();

        ServiceGuard.ServiceState state = serviceGuard.state(store.getId());
        return new MerchantSubscriptionsView.StoreSubscription(
                store.getId(), store.getName(), store.getPublicPhone(),
                sub == null ? ModuleCatalog.SKU_FREE : sub.getSkuCode(),
                ModuleCatalog.skuName(sub == null ? ModuleCatalog.SKU_FREE : sub.getSkuCode()),
                sub == null ? BigDecimal.ZERO : sub.getMonthlyFee(),
                sub == null ? BigDecimal.ZERO : sub.getAiOveragePrice(),
                sub == null ? 0 : sub.getAiMinutesIncluded(),
                sub == null ? 0 : sub.getAiMinutesCap(),
                sub == null ? 0 : sub.getOutboundMinutesCap(),
                text(sub == null ? null : sub.getServiceStart()),
                text(sub == null ? merchant.getServiceEnd() : sub.getServiceEnd()),
                statusText(state),
                state.usable(),
                enabled.contains(ModuleCatalog.MINIAPP),
                enabled.contains(ModuleCatalog.MARKETING),
                enabled.contains(ModuleCatalog.AI_INBOUND),
                secondsToMinutes(includedSeconds),
                secondsToMinutes(usedSeconds),
                secondsToMinutes(overageSeconds),
                usage.getOverageAmount() == null ? BigDecimal.ZERO : usage.getOverageAmount(),
                secondsToMinutes(usage.getOutboundSeconds() == null ? 0 : usage.getOutboundSeconds()),
                modules);
    }

    private long secondsToMinutes(long seconds) {
        return (seconds + 59) / 60;
    }

    private String text(LocalDate date) {
        return date == null ? null : date.toString();
    }

    private Merchant mustExist(Long merchantId) {
        Merchant merchant = merchantId == null ? null : merchantMapper.selectById(merchantId);
        if (merchant == null) {
            throw new BizException(404, "商户不存在");
        }
        return merchant;
    }

    private List<Tenant> storesOf(Long merchantId) {
        return tenantMapper.selectList(new LambdaQueryWrapper<Tenant>()
                .eq(Tenant::getMerchantId, merchantId)
                .orderByAsc(Tenant::getId));
    }

    private String statusText(ServiceGuard.ServiceState state) {
        return switch (state.status()) {
            case VALID -> "服务中";
            case EXPIRING -> "即将到期（" + state.serviceEnd() + "）";
            case EXPIRED -> "已到期（" + state.serviceEnd() + "）";
            case DISABLED -> "已停用";
            case AI_DISABLED -> "AI 接听未订阅";
            case AI_QUOTA_EXCEEDED -> "AI 分钟已达封顶";
            case AI_OVERDUE -> "账单逾期，AI 已暂停";
            case UNKNOWN -> "未配置服务期";
        };
    }
}
