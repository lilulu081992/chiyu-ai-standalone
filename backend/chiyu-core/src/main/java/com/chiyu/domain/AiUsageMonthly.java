package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 门店 AI 通话月度汇总。账单、阈值提醒与封顶判断都以这里为准。
 */
@Data
@TableName("ai_usage_monthly")
public class AiUsageMonthly {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** yyyy-MM */
    private String statMonth;

    private Long inboundSeconds;

    private Long outboundSeconds;

    /** 计费秒数合计（含超量部分） */
    private Long billableSeconds;

    /** 本月可用包含秒数（首月按天折算） */
    private Long includedSeconds;

    /** 超出包含额度的秒数 */
    private Long overageSeconds;

    private BigDecimal overageAmount;

    /** NORMAL / WARN_80 / WARN_100 / WARN_150 / CAPPED */
    private String status;

    private LocalDateTime updatedAt;
}
