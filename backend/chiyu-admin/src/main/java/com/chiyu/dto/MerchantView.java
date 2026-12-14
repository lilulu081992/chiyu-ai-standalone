package com.chiyu.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 商户列表项。{@code statusText} 与 {@code daysLeft} 由服务端算好，
 * 前端不再自己比较日期——到期口径只能有一处定义。
 */
public record MerchantView(
        Long id,
        String code,
        String name,
        String contactName,
        String contactPhone,
        Integer status,
        LocalDate serviceStart,
        LocalDate serviceEnd,
        Integer storeQuota,
        int storeCount,
        int activeStoreCount,
        BigDecimal monthlyFeeTotal,
        String statusText,
        long daysLeft) {
}
