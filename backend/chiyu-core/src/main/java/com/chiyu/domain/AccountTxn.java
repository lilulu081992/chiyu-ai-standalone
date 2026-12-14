package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 预交款流水：RECHARGE 充值 / PAY 消费 / REFUND 退款。 */
@Data
@TableName("account_txn")
public class AccountTxn {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;
    private Long accountId;
    private Long clinicPatientId;
    private String type;
    private BigDecimal amount;
    private BigDecimal balanceAfter;
    private Long billId;
    private String method;
    private String operator;
    private String remark;
    private LocalDateTime createdAt;
}
