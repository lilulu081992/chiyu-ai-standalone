package com.chiyu.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 租户后台的营销活动视图。
 * <p>
 * remainingStock / claimRate 由服务端算好，避免前端各自计算口径不一致。
 */
public record CampaignAdminView(
        Long id,
        String code,
        String title,
        String subtitle,
        String description,
        String rewardType,
        String rewardName,
        Integer rewardValue,
        String rewardUnit,
        String rewardThreshold,
        BigDecimal minSpend,
        Integer validDays,
        Integer totalStock,
        Integer claimedCount,
        Integer remainingStock,
        Integer claimRate,
        LocalDateTime startAt,
        LocalDateTime endAt,
        Integer status,
        String statusText,
        LocalDateTime createdAt) {
}
