package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 对话槽位。原始表达与标准化值分开存，便于回溯与纠错。
 */
@Data
@TableName("call_slot")
public class CallSlot {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long sessionId;

    /** service / doctor / date / time / name / phone */
    private String slotName;

    /** 用户原始表达，如「下周三上午」 */
    private String slotValue;

    /** 标准化值，如 2026-12-09 / 09:30 */
    private String normalizedValue;

    private BigDecimal confidence;

    /** 是否已向用户复述确认 */
    private Integer confirmed;

    private LocalDateTime updatedAt;
}
