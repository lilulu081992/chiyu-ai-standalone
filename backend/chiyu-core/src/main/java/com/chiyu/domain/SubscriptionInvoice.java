package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 门店月度订阅账单：月费 + AI 超量费。
 * 逾期未付超过 7 天会暂停该店 AI 电话（其他功能不受影响）。
 */
@Data
@TableName("subscription_invoice")
public class SubscriptionInvoice {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** yyyy-MM */
    private String invoiceMonth;

    private BigDecimal monthlyFee;

    private BigDecimal aiFee;

    private BigDecimal totalAmount;

    /** UNPAID / PAID / VOID */
    private String status;

    private LocalDate dueDate;

    private LocalDateTime paidAt;

    private LocalDateTime createdAt;
}
