package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 报表助理的大模型调用流水（v25）。
 * <p>
 * 与 {@link AiUsageMonthly}（AI 电话通话分钟）完全分开：这里记的是意图分类调用，
 * 统计次数、成败与 token。表带 tenant_id 受租户插件保护。
 * <p>
 * <b>绝不存储</b>：API Key、请求原文、模型完整响应、错误详情字符串——
 * 只存固定枚举错误码，避免任何敏感信息经日志或查询泄漏。
 */
@Data
@TableName("ai_assistant_usage")
public class AiAssistantUsage {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 发起调用的用户 ID，来自登录态 */
    private Long userId;

    /** 调用类型：CLASSIFY（意图分类） */
    private String callType;

    /** SUCCESS / FAIL / FALLBACK */
    private String status;

    /** 失败时的固定错误码（NO_KEY / INVALID_KEY / TIMEOUT / HTTP_ERROR / BAD_RESPONSE） */
    private String errorCode;

    private Integer promptTokens;

    private Integer completionTokens;

    private Integer latencyMs;

    private LocalDateTime createdAt;
}
