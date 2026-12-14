package com.chiyu.common.tenant;

/**
 * 当前请求的租户（门店）上下文。
 * <p>
 * 由 {@code AuthInterceptor} 在校验登录态与门店授权之后写入，请求结束时清理。
 * MyBatis-Plus 租户插件从这里取值，为所有带 tenant_id 的表自动追加 tenant_id 条件。
 * <p>
 * 注意：这里的值<b>不再来自明文请求头</b>。请求头 X-Tenant-Id 只表达"客户端想访问哪家门店"，
 * 是否允许由 AuthInterceptor 依据 sys_user_tenant 授权表判定。
 */
public final class TenantContext {

    private static final ThreadLocal<Long> HOLDER = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(Long tenantId) {
        HOLDER.set(tenantId);
    }

    public static Long get() {
        return HOLDER.get();
    }

    /**
     * 取当前租户，缺失时抛异常，防止漏带租户导致跨租户查询。
     */
    public static Long require() {
        Long id = HOLDER.get();
        if (id == null) {
            throw new IllegalStateException("缺少租户上下文，请在请求头携带 X-Tenant-Id");
        }
        return id;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
