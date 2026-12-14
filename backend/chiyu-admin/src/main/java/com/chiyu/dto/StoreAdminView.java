package com.chiyu.dto;

import java.math.BigDecimal;

/**
 * 门店管理列表视图：在门店信息之外补上所属商户，
 * 供平台“门店管理”页跨商户查看与维护。
 */
public record StoreAdminView(
        Long id,
        Long merchantId,
        String merchantName,
        String name,
        String publicPhone,
        String transferNumber,
        Integer transferEnabled,
        Integer status,
        String contactName,
        String contactPhone,
        String businessHours,
        String address,
        String parking,
        BigDecimal monthlyFee,
        String serviceStatusText,
        boolean serviceUsable) {
}
