package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 一次影像 AI 推理。
 * <p>
 * 只存业务索引与结论，原始影像仍在 record_attachment。边车不可用时状态为
 * UNAVAILABLE 并带 error_code，医生照常手工阅片——系统不会伪造 AI 结论。
 */
@Data
@TableName("imaging_ai_inference")
public class ImagingAiInference {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long studyId;

    private Long modelId;

    private String modelCode;

    /** 模型版本，用于回放「当时是哪个版本给出的结论」 */
    private String modelVersion;

    /** PENDING / SUCCESS / FAILED / UNAVAILABLE */
    private String status;

    /** AI 结论 JSON 原文，UNAVAILABLE 时为空 */
    private String findingsJson;

    /** 整体置信度 0-1 */
    private BigDecimal confidence;

    private Integer latencyMs;

    /** SIDECAR_DISABLED / SIDECAR_ERROR / TIMEOUT / NO_MODEL / IMAGE_TOO_LARGE / BAD_RESPONSE */
    private String errorCode;

    private String errorMessage;

    private String operator;

    private LocalDateTime createdAt;

    private LocalDateTime finishedAt;
}
