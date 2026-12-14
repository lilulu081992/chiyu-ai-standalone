package com.chiyu.auth;

import java.util.Set;

/**
 * 登录上下文，由 {@link AuthInterceptor} 写入、请求结束时清理。
 * <p>
 * 与 {@code TenantContext} 的分工：TenantContext 只放"当前是哪家门店"，
 * 这里放"当前是谁、能做什么"。业务层取当前操作人审计时读这里。
 */
public final class AuthContext {

    private static final ThreadLocal<AuthUser> HOLDER = new ThreadLocal<>();

    private AuthContext() {
    }

    public static void set(AuthUser user) {
        HOLDER.set(user);
    }

    public static AuthUser get() {
        return HOLDER.get();
    }

    /**
     * 取当前登录主体，缺失直接抛异常。
     * 这里抛 {@link IllegalStateException} 而不是业务异常：正常请求经过拦截器一定有值，
     * 取不到说明是内部调用绕过了认证，属于代码缺陷，应当暴露出来。
     */
    public static AuthUser require() {
        AuthUser user = HOLDER.get();
        if (user == null) {
            throw new IllegalStateException("缺少登录上下文，请求未经认证拦截器");
        }
        return user;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
