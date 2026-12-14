package com.chiyu.dto;

import java.util.List;
import java.util.Set;

/**
 * 当前登录态。前端只按 {@code permissions} 与 {@code menus} 渲染，不再自己判断角色。
 *
 * @param permissions 当前门店角色拥有的权限点，用于按钮级控制
 * @param menus       当前门店角色可见的菜单，由后端按同一套权限点算出
 */
public record MeResponse(UserBrief user, List<TenantBrief> tenants, Set<String> permissions,
                         Long currentTenantId, boolean mustChangePassword, List<MenuNode> menus) {
}
