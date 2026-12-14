package com.chiyu.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 商户详情里的"门店订阅"区块：一行一个门店。
 * 计费单位是门店，所以这里必须按门店列出，而不是给商户一个套餐了事。
 */
public record MerchantSubscriptionsView(
        Long merchantId,
        List<StoreSubscription> stores,
        List<Sku> skus) {

    /** 单个门店的订阅与本月 AI 用量 */
    public record StoreSubscription(
            Long tenantId,
            String storeName,
            String publicPhone,
            String skuCode,
            String skuName,
            BigDecimal monthlyFee,
            BigDecimal aiOveragePrice,
            int aiMinutesIncluded,
            int aiMinutesCap,
            int outboundMinutesCap,
            String serviceStart,
            String serviceEnd,
            String statusText,
            boolean active,
            boolean miniappEnabled,
            boolean marketingEnabled,
            boolean aiPhoneEnabled,
            long aiIncludedMinutes,
            long aiUsedMinutes,
            long aiOverageMinutes,
            BigDecimal aiOverageAmount,
            long outboundUsedMinutes,
            List<ModuleView> modules) {
    }

    /** 模块订阅状态 */
    public record ModuleView(String code, String name, String group, String description,
                             boolean mandatory, boolean enabled) {
    }

    /** 可售套餐，前端切换时用于展示价格与自动勾选模块 */
    public record Sku(String code, String name, String description, BigDecimal monthlyFee,
                      List<String> moduleCodes, int aiMinutesIncluded,
                      BigDecimal aiOveragePrice, int aiMinutesCap, int outboundMinutesCap) {
    }
}
