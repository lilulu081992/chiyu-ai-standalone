package com.chiyu.dto;

import java.math.BigDecimal;

/** 订阅账单视图。 */
public record InvoiceView(
        Long id,
        Long tenantId,
        Long merchantId,
        String merchantName,
        String storeName,
        String invoiceMonth,
        BigDecimal monthlyFee,
        BigDecimal aiFee,
        BigDecimal totalAmount,
        String status,
        String statusText,
        String dueDate,
        String paidAt) {
}
