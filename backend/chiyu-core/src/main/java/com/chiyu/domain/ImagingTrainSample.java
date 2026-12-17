package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 训练集快照：导出那一刻的影像属性 + AI 结论 + 医生纠正。
 * append-only，导出动作本身可追溯，后续纠正不会改动历史快照。
 */
@Data
@TableName("imaging_train_sample")
public class ImagingTrainSample {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long studyId;

    private Long inferenceId;

    private Long correctionId;

    private String snapshotJson;

    private String note;

    private String exportedBy;

    private LocalDateTime exportedAt;
}
