package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 逐轮对话记录。用于留痕、效果统计与评测集回流。
 */
@Data
@TableName("call_turn")
public class CallTurn {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long sessionId;

    /** 轮次序号，从 1 开始 */
    private Integer seq;

    /** 1 用户 / 2 机器人 */
    private Integer role;

    private String asrText;

    private BigDecimal asrConfidence;

    private String intent;

    private BigDecimal intentConfidence;

    private String ttsText;

    /** LLM / RAG / STRUCTURED / FALLBACK */
    private String replySource;

    /** 本轮端到端耗时，毫秒 */
    private Integer latencyMs;

    private LocalDateTime createdAt;
}
