package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 收费单。
 * <p>
 * receivable = totalAmount - discountAmount；已收/已退均由 payment 流水汇总回写，
 * Service 层不直接信任请求里的金额字段。status 由已收金额推导，避免手工维护状态漂移。
 */
@Data
@TableName("bill")
public class Bill {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String billNo;

    private Long clinicPatientId;

    private Long recordId;

    /** 来源处置单；v42 之前的历史账单为空，报表据此区分新旧口径 */
    private Long orderId;

    private BigDecimal totalAmount;

    private BigDecimal discountAmount;

    /** 代金券抵扣金额，已包含在 discountAmount 中 */
    private BigDecimal couponDiscount;

    /** 使用的券实例；账单作废时释放 */
    private Long couponClaimId;

    /** 抵扣使用的积分；账单作废时返还 */
    private Integer pointsUsed;

    /** 积分抵扣金额，已包含在 discountAmount 中 */
    private BigDecimal pointsDiscount;

    private BigDecimal receivable;

    private BigDecimal paidAmount;

    private BigDecimal refundedAmount;

    /** UNPAID / PARTIAL / PAID / REFUNDED / VOID */
    private String status;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
