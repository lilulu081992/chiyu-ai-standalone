package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 积分流水：GRANT 发放 / DEDUCT 手工扣减 / REDEEM 收费抵扣 / RELEASE 作废返还。
 * <p>
 * amount 始终为正数，方向由 type 决定；idempotency_key 唯一，保证收费核销与返还不会重复记账。
 */
@Data
@TableName("points_txn")
public class PointsTxn {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;
    private Long patientId;
    private String type;
    private Integer amount;
    private Integer balanceAfter;
    private Long billId;
    private String operator;
    private String idempotencyKey;
    private String remark;
    private LocalDateTime createdAt;
}
