package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 降级事件。每次 L2/L3 都留痕。
 * <p>
 * L3（回退原号）触发即为事故，必须有记录可回溯；L2 比例是服务质量的核心指标。
 */
@Data
@TableName("fallback_event")
public class FallbackEvent {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** L2 / L3 */
    private String level;

    /** ASR / TTS / LLM / CALL_CONTROL */
    private String dependency;

    private String reason;

    /** 采取的动作，如 DISABLE_TRANSFER |
     * FIXED_SCRIPT_TRANSFER */
    private String action;

    private LocalDateTime createdAt;
}
