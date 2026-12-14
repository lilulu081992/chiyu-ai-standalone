package com.chiyu.auth;

/** 角色编码常量，与 sys_role.code 对应。 */
public final class RoleCode {

    /** 平台管理员：跨全部商户 */
    public static final String PLATFORM_ADMIN = "PLATFORM_ADMIN";
    /** 商户管理员：管授权给它的门店，可开通门店内账号 */
    public static final String TENANT_ADMIN = "TENANT_ADMIN";
    /** 门店员工：只读来电、预约、日报 */
    public static final String STAFF = "STAFF";

    private RoleCode() {
    }

    /** 角色中文名，用于接口返回与界面展示 */
    public static String nameOf(String roleCode) {
        if (PLATFORM_ADMIN.equals(roleCode)) {
            return "平台管理员";
        }
        if (TENANT_ADMIN.equals(roleCode)) {
            return "商户管理员";
        }
        if (STAFF.equals(roleCode)) {
            return "门店员工";
        }
        return "未知角色";
    }

    /** 商户侧可开通的角色：平台管理员只能由系统初始化产生，不允许界面开通 */
    public static boolean isTenantRole(String roleCode) {
        return TENANT_ADMIN.equals(roleCode) || STAFF.equals(roleCode);
    }
}
