package com.chiyu.dto;

import com.chiyu.metering.MeteringService;

import java.math.BigDecimal;

/**
 * 门店自助视角的「钱」：套餐额度 + 本期用量账单 + 最近一期结算单。
 * <p>
 * 与 {@link MerchantSubscriptionsView} 刻意分开：那份是平台视角，一个商户下所有门店一起返回，
 * 店长（TENANT_ADMIN）不该看到同商户其他门店的价格与账单。
 * <p>
 * 数字来源与平台侧完全同源（{@code TenantSubscriptionService.toView}），
 * 避免出现「店长看到的月费和运营看到的不一样」这种最难解释的问题。
 */
public record StoreFinanceView(
        Subscription subscription,
        MeteringService.Bill bill,
        InvoiceView invoice) {

    /**
     * 单店套餐与额度。
     * <p>
     * {@code aiMinutesIncluded} 是套餐里配置的额度，{@code aiUsedMinutes} 是本月实际计费分钟，
     * 两者相减得到余量；{@code aiMinutesCap} 达到后停 AI（= 200% 阈值）。
     */
    public record Subscription(
            String skuCode,
            String skuName,
            /** AI 套餐月费（tenant_subscription.monthly_fee，当前订阅出账口径）；保留旧字段名向后兼容 */
            BigDecimal monthlyFee,
            /** AI 套餐月费显式命名 */
            BigDecimal aiPlanMonthlyFee,
            /** 门店系统月费（tenant.monthly_fee，旧合同口径快照，不参与当前套餐出账） */
            BigDecimal systemMonthlyFee,
            int aiMinutesIncluded,
            int aiMinutesCap,
            BigDecimal aiOveragePrice,
            int outboundMinutesCap,
            long aiUsedMinutes,
            long aiOverageMinutes,
            BigDecimal aiOverageAmount,
            long outboundUsedMinutes,
            String serviceStart,
            String serviceEnd,
            String statusText,
            boolean usable,
            boolean autoRenew) {
    }
}
