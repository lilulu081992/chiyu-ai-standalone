package com.chiyu.wxmp;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 一次性绑定码。
 * <p>
 * 为什么用「手输绑定码」而不是「带参二维码」：订阅号没有生成带参数二维码的接口权限，
 * 也没有网页授权，扫码绑定这条路在订阅号上直接走不通。手输一句话是唯一全类型通用的做法。
 */
@Data
@TableName("wx_mp_bind_code")
public class WxMpBindCode {

    @TableId
    private Long id;

    private Long tenantId;

    /** 生成绑定码的后台账号 */
    private Long userId;

    private String code;

    /** WAIT 待使用 / USED 已使用 / EXPIRED 已过期 */
    private String status;

    private LocalDateTime expireAt;

    private String usedOpenid;

    private LocalDateTime createdAt;
}
