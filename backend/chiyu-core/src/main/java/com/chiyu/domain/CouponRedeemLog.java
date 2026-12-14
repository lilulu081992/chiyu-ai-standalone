package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 代金券核销与释放记录；每次状态变化均保留操作人、账单和幂等键。 */
@Data
@TableName("coupon_redeem_log")
public class CouponRedeemLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long claimId;

    private Long billId;

    /** REDEEM 核销 / RELEASE 账单作废释放 */
    private String action;

    private BigDecimal amount;

    private String operator;

    private String idempotencyKey;

    private String remark;

    private LocalDateTime createdAt;
}
