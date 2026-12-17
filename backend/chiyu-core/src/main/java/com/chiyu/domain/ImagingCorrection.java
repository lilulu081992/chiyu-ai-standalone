package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 医生对 AI 结论的纠正。append-only：不更新、不删除，每次纠正都留一条。
 * {@code beforeJson} 是纠正前的 AI 结论快照，便于回放「模型当时说了什么」。
 */
@Data
@TableName("imaging_correction")
public class ImagingCorrection {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long inferenceId;

    private Long studyId;

    private String beforeJson;

    private String afterJson;

    private String reason;

    private String operator;

    private LocalDateTime createdAt;
}
