package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 患者转介 / 门店转诊（迁移自「智齿云」patients.referrer_id + patient_referrals）。
 * <p>
 * 状态链路：PENDING（已登记）→ ARRIVED（被介绍人到店）→ CONVERTED（成交）。
 * 成交时按 reward_points 给介绍人发积分；介绍人未关联小程序或营销关闭时
 * 置为 PENDING 并写明原因，交给人工处理，绝不静默吞掉奖励。
 */
@Data
@TableName("patient_referral")
public class PatientReferral {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String referralNo;

    /** NEW=老带新 / BRANCH=门店转诊 */
    private String referralType;

    private Long referrerPatientId;

    private String referrerName;

    private String referrerPhone;

    private String referredName;

    private String referredPhone;

    private Long referredPatientId;

    /** PENDING / ARRIVED / CONVERTED / EXPIRED / CANCELLED */
    private String status;

    private Integer rewardPoints;

    /** NONE / PENDING / GRANTED */
    private String rewardStatus;

    private LocalDateTime rewardGrantedAt;

    private String rewardRemark;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
