package com.chiyu.dto;

import java.util.List;

/** 登录响应。{@code mustChangePassword} 为 true 时前端必须先弹改密框。 */
public record LoginResponse(String token, long expiresIn, UserBrief user,
                            List<TenantBrief> tenants, boolean mustChangePassword) {
}
