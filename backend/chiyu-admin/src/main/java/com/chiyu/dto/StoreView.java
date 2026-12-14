package com.chiyu.dto;

import java.math.BigDecimal;

/** 门店视图。{@code transferEnabled} 为 0 表示电话已回落到门店原号码。 */
public record StoreView(
        Long id,
        String name,
        String publicPhone,
        String transferNumber,
        Integer transferEnabled,
        Integer status,
        String businessHours,
        String address,
        BigDecimal monthlyFee,
        String serviceStatusText,
        boolean serviceUsable) {
}
