package com.chiyu.dto;

/** 登录主体信息（不含密码等敏感字段） */
public record UserBrief(Long id, String username, String displayName, String phone, String userType) {
}
