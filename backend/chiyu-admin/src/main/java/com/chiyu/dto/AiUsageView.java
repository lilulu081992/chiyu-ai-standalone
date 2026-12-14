package com.chiyu.dto;

import java.math.BigDecimal;

/** 平台 AI 用量页：按门店展示当月分钟、超量与预计费用。 */
public record AiUsageView(
        Long tenantId,
        Long merchantId,
        String merchantName,
        String storeName,
        String skuCode,
        String skuName,
        String month,
        long includedMinutes,
        long inboundMinutes,
        long outboundMinutes,
        long usedMinutes,
        long overageMinutes,
        BigDecimal overageAmount,
        int capMinutes,
        int outboundCapMinutes,
        String status,
        String statusText,
        BigDecimal monthlyFee,
        BigDecimal projectedBill) {
}
