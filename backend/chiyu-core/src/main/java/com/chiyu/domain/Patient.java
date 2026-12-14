package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 患者（微信小程序用户）。
 * <p>
 * 患者是跨门店的全局身份，因此本表不带 tenant_id，不参与租户插件过滤。
 * 手机号同时保留脱敏值与明文：脱敏值对外展示，明文仅供后台关联档案、建档使用，
 * 患者端接口不得返回明文。
 */
@Data
@TableName("patient")
public class Patient {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 微信 openid，同一小程序内唯一 */
    private String openId;

    /** 微信 unionid，绑定开放平台后可用于跨应用识别 */
    private String unionId;

    /** 脱敏手机号，如 138****5678 */
    private String phoneMasked;

    /** 小程序登录手机号（明文），仅后台授权接口使用 */
    private String phone;

    private String nickname;

    private String avatarUrl;

    /** 1 正常 / 0 停用 */
    private Integer status;

    private LocalDateTime lastLoginAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
