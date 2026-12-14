package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 治疗计划（种植 / 正畸 / 多阶段修复的「方案」）。
 * <p>
 * 一份计划 = 若干阶段 × 若干处置项目 + 若干期收款。总价由项目明细在服务端重算，
 * 已收金额由收款计划汇总回写；不采信前端传来的汇总数字。
 * DRAFT 可整体改写；ACTIVE 后结构锁定，只能推进阶段与核销收款。
 */
@Data
@TableName("treatment_plan")
public class TreatmentPlan {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long clinicPatientId;

    private String planNo;

    /** 方案名称，如「左下 36 种植修复」「全口正畸」 */
    private String title;

    private String diagnosis;

    private Long doctorId;

    private String doctorName;

    private LocalDate startDate;

    private LocalDate endDate;

    /** 由项目明细的 FDI 牙位派生，仅用于列表展示 */
    private String toothPositions;

    /** DRAFT / ACTIVE / COMPLETED / CANCELLED */
    private String status;

    /** 项目明细金额合计，服务端计算 */
    private BigDecimal totalAmount;

    /** 已核销收款合计，由 treatment_plan_payment 汇总 */
    private BigDecimal paidAmount;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
