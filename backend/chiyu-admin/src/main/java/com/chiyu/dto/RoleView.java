package com.chiyu.dto;

import java.util.List;

/**
 * 角色视图。
 *
 * @param userCount 使用该角色的账号数，删除或改权限前用来判断影响面
 * @param builtin   内置角色（PLATFORM_ADMIN）不允许改权限，否则可能把自己锁在门外
 * @param perms     该角色当前拥有的权限点
 */
public record RoleView(String code, String name, String scope, long userCount,
                       boolean builtin, List<String> perms) {
}
