package com.chiyu.dto;

/**
 * 可操作的门店。连锁客户会有多条。
 *
 * @param serviceUsable 服务期是否可用，前端据此显示"已到期"标签并禁用相关按钮
 * @param statusText    VALID / EXPIRING / EXPIRED / DISABLED 的中文说明
 */
public record TenantBrief(Long id, String name, String roleCode, String roleName,
                          boolean serviceUsable, String statusText, String serviceEnd) {
}
