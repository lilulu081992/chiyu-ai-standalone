package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 分享邀请奖励记录。
 * <p>
 * 唯一键 (tenant_id, invitee_id) 是防刷闸门：同一个好友在同一门店
 * 无论扫多少次码、用多少条短链，最多只给一位推荐人发一次奖励。
 * 积分实际入账由 {@code points_txn} 的 SHARE 流水承载，两者用同一幂等键对齐。
 */
@Data
@TableName("share_reward")
public class ShareReward {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;
    /** 获得积分的推荐人 */
    private Long referrerId;
    /** 通过分享进入的好友 */
    private Long inviteeId;
    private String linkCode;
    private Integer points;
    private LocalDateTime createdAt;
}
