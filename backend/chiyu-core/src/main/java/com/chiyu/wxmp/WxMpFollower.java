package com.chiyu.wxmp;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 公众号关注者与门店的绑定。
 * <p>
 * {@code lastInteractAt} 是这个表最有业务含义的字段：客服消息只能在用户最近 48 小时
 * 与公众号交互过时下发，过了窗口就发不出去。跑定时任务前先看它，能提前判断"今晚推得到吗"。
 */
@Data
@TableName("wx_mp_follower")
public class WxMpFollower {

    @TableId
    private Long id;

    private Long tenantId;

    /** 绑定时使用的后台账号，可为空（只绑门店、不绑人） */
    private Long userId;

    private String openid;

    private String nickname;

    /** 1 仍关注 / 0 已取关 */
    private Integer subscribed;

    private LocalDateTime boundAt;

    private LocalDateTime lastInteractAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
