package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 影像诊断报告（迁移自「智齿云」ai_reports）。
 * <p>
 * 一份影像一份报告：草稿可反复修改，定稿后记录医生与时间；
 * 定稿即把检查单状态推进到 REPORTED，列表上直接能看出「哪些片子还没人看」。
 */
@Data
@TableName("imaging_report")
public class ImagingReport {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long studyId;

    private Long clinicPatientId;

    /** 检查所见 */
    private String findings;

    /** 诊断意见 */
    private String conclusion;

    /** 处理建议 */
    private String suggestion;

    private String reportDoctor;

    /** DRAFT 草稿 / FINAL 已定稿 */
    private String status;

    private LocalDateTime reportedAt;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
