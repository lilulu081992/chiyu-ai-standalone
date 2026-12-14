package com.chiyu.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 租户营销活动保存参数。
 * <p>
 * 奖励只支持积分（POINTS）与代金券（COUPON），
 * 与患者小程序 {@code /campaigns} 接口使用同一套字段，保存后即可被患者看到。
 */
public record CampaignCommand(
        @NotBlank(message = "活动名称不能为空") String title,
        String subtitle,
        String description,
        @NotBlank(message = "奖励类型不能为空") String rewardType,
        @NotBlank(message = "奖励名称不能为空") String rewardName,
        @NotNull(message = "奖励数值不能为空") @Min(value = 1, message = "奖励数值必须大于 0") Integer rewardValue,
        String rewardThreshold,
        BigDecimal minSpend,
        Integer validDays,
        @NotNull(message = "发放总量不能为空") @Min(value = 1, message = "发放总量必须大于 0") Integer totalStock,
        @NotNull(message = "开始时间不能为空") LocalDateTime startAt,
        @NotNull(message = "结束时间不能为空") LocalDateTime endAt,
        Integer status) {
}
