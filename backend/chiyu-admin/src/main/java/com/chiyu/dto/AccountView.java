package com.chiyu.dto;

import java.time.LocalDateTime;

/** 账号视图。不返回密码摘要，也不返回失败次数与锁定时间等内部字段。 */
public record AccountView(
        Long id,
        String username,
        String displayName,
        String phone,
        String userType,
        Integer status,
        String roleCode,
        String roleName,
        String tenantNames,
        LocalDateTime lastLoginAt,
        boolean mustChangePassword) {
}
