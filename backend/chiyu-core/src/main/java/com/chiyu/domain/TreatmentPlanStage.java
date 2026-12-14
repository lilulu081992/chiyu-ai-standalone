package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 治疗阶段：种植的一期手术 / 二期修复，正畸的每月复诊，都在此表达。
 */
@Data
@TableName("treatment_plan_stage")
public class TreatmentPlanStage {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long planId;

    /** 服务端按提交顺序从 1 开始编号，不采信前端传来的序号 */
    private Integer seq;

    private String name;

    private LocalDate plannedDate;

    /** PENDING / IN_PROGRESS / DONE / SKIPPED */
    private String status;

    private String remark;

    private LocalDateTime completedAt;

    private LocalDateTime createdAt;
}
