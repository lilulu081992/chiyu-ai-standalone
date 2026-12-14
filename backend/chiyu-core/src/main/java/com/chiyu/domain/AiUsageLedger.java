package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 通话计量流水。一行一通电话，按 {@code providerCallId} 去重。
 * <p>
 * 只记"AI 服务的时长"：转人工后的时长不计费，因此转接时要先把这条流水落下来，
 * 挂机时看到已有记录就不再累计。
 */
@Data
@TableName("ai_usage_ledger")
public class AiUsageLedger {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 运营商话单号 / 会话号，用于幂等 */
    private String providerCallId;

    /** 1 呼入 / 2 外呼 */
    private Integer direction;

    private LocalDateTime answeredAt;

    private LocalDateTime endedAt;

    /** 计费秒数：6 秒取整后 */
    private Integer billableSeconds;

    /** 不计费原因：TOO_SHORT / 空表示正常计费 */
    private String excludedReason;

    private LocalDateTime createdAt;
}
