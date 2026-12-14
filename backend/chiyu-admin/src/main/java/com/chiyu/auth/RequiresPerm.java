package com.chiyu.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口所需权限点。标注在方法或类上，由 {@link AuthInterceptor} 校验。
 * <p>
 * 校验顺序：先解析登录主体 → 再解析门店 → 最后按"当前门店下的角色"匹配权限点。
 * 因此同一接口在不同门店下可以有不同结果，这对连锁客户是必需行为。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresPerm {

    /** 权限点编码，见 {@link Perm} */
    String value();
}
