package com.chiyu.auth;

import java.util.Map;
import java.util.Set;

/**
 * 当前登录主体（一次请求期间不变）。
 * <p>
 * {@code tenantRoles} 是"这人能管哪些门店、在其中什么角色"的快照，
 * 权限点按<b>当前门店的角色</b>实时计算：同一个人可以在国贸店是管理员、在望京店只是员工。
 *
 * @param userId       账号 ID
 * @param username     登录名
 * @param displayName  展示名
 * @param userType     PLATFORM / MERCHANT
 * @param tenantRoles  门店 → 角色编码
 * @param devFallback  是否来自开发期的 X-Tenant-Id 直通模式（生产必须为 false）
 */
public record AuthUser(long userId,
                       String username,
                       String displayName,
                       String userType,
                       Map<Long, String> tenantRoles,
                       boolean devFallback) {

    public static final String TYPE_PLATFORM = "PLATFORM";
    public static final String TYPE_MERCHANT = "MERCHANT";

    public boolean isPlatform() {
        return TYPE_PLATFORM.equals(userType);
    }

    /** 是否可访问指定门店：平台账号全部可访问，商户账号只限被授权的门店 */
    public boolean canAccessTenant(Long tenantId) {
        if (tenantId == null) {
            return false;
        }
        return isPlatform() || tenantRoles.containsKey(tenantId);
    }

    public String roleIn(Long tenantId) {
        return isPlatform() ? RoleCode.PLATFORM_ADMIN : tenantRoles.get(tenantId);
    }

    public Set<Long> tenantIds() {
        return tenantRoles.keySet();
    }
}
