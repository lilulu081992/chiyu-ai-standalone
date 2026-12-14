package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 营销活动领取记录。
 * <p>
 * 奖励信息做了冗余（活动标题、门店名、奖励名称与面额），
 * 这样活动改名或下线后，用户的历史领取记录仍然完整可读。
 * 唯一索引 (tenant_id, campaign_id, patient_id) 是防重复领取的最后一道闸门。
 */
@Data
@TableName("marketing_claim")
public class MarketingClaim {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long campaignId;

    private Long patientId;

    private String patientName;

    private String phoneMasked;

    /** SHARE / STORE / DIRECT */
    private String source;

    /** 分享人标识，仅用于归因，不参与权益发放 */
    private String referrer;

    private String campaignTitle;

    private String storeName;

    private String rewardType;

    private String rewardName;

    private Integer rewardValue;

    private String rewardUnit;

    /** 券码/权益码，展示给用户核销 */
    private String rewardCode;

    /** GRANTED 未使用 / LOCKED 账单占用 / USED 已核销 / VOID 已作废 */
    private String status;

    /** 领取时固化使用规则，活动后续修改不影响已发券 */
    private BigDecimal minSpend;

    private LocalDateTime validFrom;

    private LocalDateTime validTo;

    /** LOCKED / USED 时关联的收费单 */
    private Long billId;

    private BigDecimal redeemAmount;

    private String usedBy;

    private LocalDateTime usedAt;

    private LocalDateTime createdAt;
}
