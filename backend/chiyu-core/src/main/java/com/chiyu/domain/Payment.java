package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 收退款流水（只追加，不修改）。
 * <p>
 * 退费用 direction=OUT 记一笔正数金额，退款上限由 BillingService 依据
 * 「已收 - 已退」校验，杜绝超额退款。任何金额变更都必须有流水，便于日结对账。
 */
@Data
@TableName("payment")
public class Payment {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long billId;

    /** IN 收款 / OUT 退款 */
    private String direction;

    private BigDecimal amount;

    /** CASH / WECHAT / ALIPAY / CARD / OTHER */
    private String method;

    private String tradeNo;

    private String operator;

    private LocalDateTime occurredAt;

    private String remark;

    private LocalDateTime createdAt;
}
