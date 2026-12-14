package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 分期收款计划。
 * <p>
 * 每一期必须核销到真实收费单（bill），金额立场与资金单一真相源一致：
 * payment 流水决定 bill.paidAmount，bill 决定本期的已收金额，计划只是排期视图。
 */
@Data
@TableName("treatment_plan_payment")
public class TreatmentPlanPayment {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long planId;

    /** 服务端按提交顺序从 1 开始编号 */
    private Integer seq;

    private String name;

    private LocalDate dueDate;

    private BigDecimal amount;

    /** PENDING / PAID / WAIVED */
    private String status;

    private BigDecimal paidAmount;

    private LocalDateTime paidAt;

    /** 核销到的收费单；退款后可用 unpay 解绑再重新核销 */
    private Long billId;

    private String remark;

    private LocalDateTime createdAt;
}
