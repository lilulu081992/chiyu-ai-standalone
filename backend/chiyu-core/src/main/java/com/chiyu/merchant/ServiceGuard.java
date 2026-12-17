package com.chiyu.merchant;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.callcontrol.CallControlProvider;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.PrivateMode;
import com.chiyu.domain.FallbackEvent;
import com.chiyu.domain.Merchant;
import com.chiyu.domain.SubscriptionInvoice;
import com.chiyu.domain.Tenant;
import com.chiyu.domain.TenantSubscription;
import com.chiyu.metering.AiUsageService;
import com.chiyu.module.ModuleCatalog;
import com.chiyu.module.TenantModuleService;
import com.chiyu.repository.FallbackEventMapper;
import com.chiyu.repository.MerchantMapper;
import com.chiyu.repository.SubscriptionInvoiceMapper;
import com.chiyu.repository.TenantMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * 服务期、模块与 AI 额度守卫。
 * <p>
 * 核心原则：<b>服务到期、模块关闭或 AI 分钟用尽后，绝不能把诊所的电话弄丢</b>。
 * 因此这里不只做"拒绝服务"，还会主动把该门店的呼叫转移关掉——
 * 患者拨原号码直接进诊所座机，业务连续性不受影响。
 * <p>
 * 这一步比单纯返回 403 值钱：它把"我没续费 / 用量超了"从事故变成了降级。
 */
@Service
public class ServiceGuard {

    private static final Logger log = LoggerFactory.getLogger(ServiceGuard.class);

    /** 到期前多少天开始提醒运营去续费 */
    private static final int EXPIRING_DAYS = 30;

    private final TenantMapper tenantMapper;
    private final MerchantMapper merchantMapper;
    private final CallControlProvider callControl;
    private final FallbackEventMapper fallbackEventMapper;
    private final TenantModuleService moduleService;
    private final AiUsageService aiUsageService;
    private final SubscriptionInvoiceMapper invoiceMapper;
    private final PrivateMode privateMode;

    public ServiceGuard(TenantMapper tenantMapper,
                        MerchantMapper merchantMapper,
                        CallControlProvider callControl,
                        FallbackEventMapper fallbackEventMapper,
                        TenantModuleService moduleService,
                        AiUsageService aiUsageService,
                        SubscriptionInvoiceMapper invoiceMapper,
                        PrivateMode privateMode) {
        this.tenantMapper = tenantMapper;
        this.merchantMapper = merchantMapper;
        this.callControl = callControl;
        this.fallbackEventMapper = fallbackEventMapper;
        this.moduleService = moduleService;
        this.aiUsageService = aiUsageService;
        this.invoiceMapper = invoiceMapper;
        this.privateMode = privateMode;
    }

    public enum Status {
        /** 服务期内且启用 */
        VALID,
        /** 服务期内但 30 天内到期，可正常使用，运营端要提醒续费 */
        EXPIRING,
        /** 已过服务期 */
        EXPIRED,
        /** 商户或门店被停用 */
        DISABLED,
        /** 未订阅 AI 电话接听模块 */
        AI_DISABLED,
        /** 本月 AI 分钟达到封顶（200%），停 AI 回落门店号码 */
        AI_QUOTA_EXCEEDED,
        /** 订阅账单逾期超过 7 天，暂停 AI */
        AI_OVERDUE,
        /** 门店未关联商户（历史数据），按可用处理，避免误伤 */
        UNKNOWN
    }

    public record ServiceState(Long tenantId, Long merchantId, String merchantName,
                               Status status, LocalDate serviceStart, LocalDate serviceEnd) {

        public boolean usable() {
            return status == Status.VALID || status == Status.EXPIRING || status == Status.UNKNOWN;
        }
    }

    /** 服务状态的展示文案，后台/运营端统一口径。 */
    public static String statusText(ServiceState state) {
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

    public ServiceState state(Long tenantId) {
        return computeState(tenantId, true);
    }

    /**
     * 电话链路专用：除服务期外，还要求已订阅 AI 接听且额度未用尽。
     * 在线咨询走 {@link #assertAvailable(Long)}，不会被电话模块关闭误伤。
     */
    public ServiceState assertCallAvailable(Long tenantId) {
        return assertCallAvailable(tenantId, 1);
    }

    /**
     * @param direction 1 呼入 / 2 外呼。外呼额外校验外呼分钟上限。
     */
    public ServiceState assertCallAvailable(Long tenantId, Integer direction) {
        ServiceState state = state(tenantId);
        if (state.usable()) {
            if (!privateMode.skipBillingGates() && direction != null && direction == 2
                    && aiUsageService.outboundCapped(tenantId)) {
                TenantSubscription sub = aiUsageService.subscriptionOf(tenantId);
                int cap = sub == null || sub.getOutboundMinutesCap() == null
                        ? 300 : sub.getOutboundMinutesCap();
                throw new BizException(40302,
                        "本月 AI 外呼已达 " + cap + " 分钟上限，请调整套餐或下月再用");
            }
            return state;
        }
        fallbackToOwnPhone(state);
        String reason = switch (state.status()) {
            case DISABLED -> "商户已停用";
            case AI_DISABLED -> "AI 电话接听未订阅";
            case AI_QUOTA_EXCEEDED -> "本月 AI 通话分钟已达封顶";
            case AI_OVERDUE -> "订阅账单逾期未付，AI 电话已暂停";
            default -> "服务已到期";
        };
        String advice = switch (state.status()) {
            case DISABLED -> "请联系服务商恢复服务";
            case AI_DISABLED -> "请联系服务商开通 AI 电话接听模块";
            case AI_QUOTA_EXCEEDED -> "请调整套餐或等待下月额度重置";
            case AI_OVERDUE -> "请尽快结清账单，付款后自动恢复";
            default -> "请联系服务商续费";
        };
        throw new BizException(40301,
                reason + "，来电已自动回落到门店原号码。" + advice + "后恢复智能接听");
    }

    private ServiceState computeState(Long tenantId, boolean includeAi) {
        Tenant tenant = tenantId == null ? null : tenantMapper.selectById(tenantId);
        if (tenant == null || tenant.getMerchantId() == null) {
            return new ServiceState(tenantId, null, null, Status.UNKNOWN, null, null);
        }
        Merchant merchant = merchantMapper.selectById(tenant.getMerchantId());
        if (merchant == null) {
            return new ServiceState(tenantId, tenant.getMerchantId(), null, Status.UNKNOWN, null, null);
        }
        LocalDate today = LocalDate.now();
        TenantSubscription sub = moduleService.subscriptionOf(tenantId);
        LocalDate end = moduleService.effectiveEnd(tenant, sub);
        Status status;
        if ((tenant.getStatus() != null && tenant.getStatus() == 0)
                || (merchant.getStatus() != null && merchant.getStatus() == 0)) {
            // 显式停用在任何模式下都生效：这是运维主动降级，不是计费治理。
            status = Status.DISABLED;
        } else if (privateMode.skipBillingGates()) {
            // 私有化单机：无合同/订阅/额度概念，服务恒为可用。
            // 管理员想停 AI 时，直接停用门店记录即可走上面的 DISABLED 分支。
            status = Status.VALID;
        } else if (end == null) {
            status = Status.UNKNOWN;
        } else if (end.isBefore(today)) {
            status = Status.EXPIRED;
        } else if (ChronoUnit.DAYS.between(today, end) <= EXPIRING_DAYS) {
            status = Status.EXPIRING;
        } else {
            status = Status.VALID;
        }
        // 服务期正常时，再检查 AI 模块、额度与账单。
        // 私有化模式跳过额度与账单检查（模块检查已由 enabledModules 全放行）。
        if (includeAi && !privateMode.skipBillingGates()
                && (status == Status.VALID || status == Status.EXPIRING)) {
            if (!moduleService.isEnabled(tenantId, ModuleCatalog.AI_INBOUND)) {
                status = Status.AI_DISABLED;
            } else if (invoiceOverdue(tenantId)) {
                status = Status.AI_OVERDUE;
            } else if (aiUsageService.totalCapped(tenantId)) {
                status = Status.AI_QUOTA_EXCEEDED;
            }
        }
        return new ServiceState(tenantId, merchant.getId(), merchant.getName(), status,
                sub == null ? merchant.getServiceStart() : sub.getServiceStart(), end);
    }

    /** 未付账单逾期超过 7 天 */
    private boolean invoiceOverdue(Long tenantId) {
        Long count = invoiceMapper.selectCount(new LambdaQueryWrapper<SubscriptionInvoice>()
                .eq(SubscriptionInvoice::getTenantId, tenantId)
                .eq(SubscriptionInvoice::getStatus, "UNPAID")
                .lt(SubscriptionInvoice::getDueDate, LocalDate.now().minusDays(7)));
        return count != null && count > 0;
    }

    /**
     * 校验门店基础服务可用（在线咨询等非电话能力）；不可用时关闭呼叫转移并抛业务异常。
     * 幂等：转移已关闭时不会重复调用下游。
     */
    public ServiceState assertAvailable(Long tenantId) {
        ServiceState state = computeState(tenantId, false);
        if (state.usable()) {
            return state;
        }
        fallbackToOwnPhone(state);
        String reason = state.status() == Status.DISABLED ? "商户已停用" : "服务已到期";
        String advice = state.status() == Status.DISABLED
                ? "请联系服务商恢复服务"
                : "请联系服务商续费";
        throw new BizException(40301, reason + "，" + advice);
    }

    /**
     * 把电话还给门店。任何拒绝服务前都先做这件事。
     */
    public void fallbackToOwnPhone(ServiceState state) {
        Long tenantId = state.tenantId();
        if (tenantId == null) {
            return;
        }
        callControl.disableTransfer(tenantId);
        tenantMapper.update(null, new LambdaUpdateWrapper<Tenant>()
                .eq(Tenant::getId, tenantId)
                .set(Tenant::getTransferEnabled, 0));

        FallbackEvent event = new FallbackEvent();
        event.setTenantId(tenantId);
        event.setLevel("L3");
        event.setDependency("SERVICE");
        event.setReason(switch (state.status()) {
            case DISABLED -> "商户停用";
            case AI_DISABLED -> "AI 接听未订阅";
            case AI_QUOTA_EXCEEDED -> "AI 分钟达封顶";
            case AI_OVERDUE -> "账单逾期";
            default -> "服务到期";
        });
        event.setAction("关闭呼叫转移，来电回落到门店原号码");
        event.setCreatedAt(LocalDateTime.now());
        fallbackEventMapper.insert(event);
        log.warn("门店 {} 服务不可用（{}），已关闭呼叫转移，电话回到原号码", tenantId, state.status());
    }
}
