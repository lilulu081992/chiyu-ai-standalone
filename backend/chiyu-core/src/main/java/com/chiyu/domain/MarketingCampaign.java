package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 门店营销活动：到店礼、分享有礼等。
 * <p>
 * 奖励只有两种：积分（POINTS）与代金券（COUPON），由 rewardType 决定，
 * 前端按 rewardUnit 展示单位，不再为每种奖励单独建表。
 */
@Data
@TableName("marketing_campaign")
public class MarketingCampaign {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 门店内唯一的活动编码 */
    private String code;

    private String title;

    private String subtitle;

    private String description;

    /** POINTS / COUPON */
    private String rewardType;

    /** 奖励名称，如「50 元代金券」 */
    private String rewardName;

    /** 积分数量或代金券面额 */
    private Integer rewardValue;

    /** 使用门槛说明 */
    private String rewardThreshold;

    /** 代金券最低消费金额，0 表示无门槛 */
    private BigDecimal minSpend;

    /** 领取后的有效天数，默认 30 天 */
    private Integer validDays;

    private Integer totalStock;

    private Integer claimedCount;

    private LocalDateTime startAt;

    private LocalDateTime endAt;

    /** 1 进行中 / 0 已下线 */
    private Integer status;

    private LocalDateTime createdAt;
}
