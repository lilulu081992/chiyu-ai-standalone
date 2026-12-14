package com.chiyu.dto;

import java.time.LocalDateTime;

/**
 * 营销奖励领取记录（租户后台）。
 * <p>
 * 手机号在落库时已脱敏，后台只展示脱敏值；兑换码用于到店核销。
 */
public record CampaignClaimView(
        Long id,
        String patientName,
        String phoneMasked,
        String source,
        String referrer,
        String rewardName,
        Integer rewardValue,
        String rewardUnit,
        String rewardCode,
        String status,
        LocalDateTime createdAt) {
}
