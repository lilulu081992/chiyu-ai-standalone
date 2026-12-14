package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 运营账号。不带 tenant_id，一个账号可管多家门店：
 * 能管哪些门店、在其中担任什么角色，记在 {@link SysUserTenant}。
 * <p>
 * {@code userType} 区分平台侧与商户侧：
 * PLATFORM 可跨全部商户（运维支持场景），MERCHANT 只能管 sys_user_tenant 里授权过的门店。
 * <p>
 * 安全相关字段说明：
 * <ul>
 *   <li>{@code passwordHash} 为 PBKDF2-HMAC-SHA256 摘要，永不返回给前端</li>
 *   <li>{@code failCount / lockedUntil} 用于连续登录失败锁定，防暴力破解</li>
 *   <li>{@code mustChangePassword} 为 1 时前端强制跳转改密页（初始密码交付场景）</li>
 * </ul>
 */
@Data
@TableName("sys_user")
public class SysUser {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private String username;

    private String passwordHash;

    private String displayName;

    private String phone;

    /** PLATFORM / MERCHANT */
    private String userType;

    /** 1 启用 / 0 停用 */
    private Integer status;

    /** 1 需要强制改密 */
    private Integer mustChangePassword;

    private Integer failCount;

    private LocalDateTime lockedUntil;

    private LocalDateTime lastLoginAt;

    /** 当前有效会话号（单点登录）。每次登录覆盖，令牌里的 sid 必须与之一致 */
    private String sessionId;

    private LocalDateTime createdAt;
}
