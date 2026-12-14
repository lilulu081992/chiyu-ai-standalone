package com.chiyu.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记"不依赖具体门店"的接口。
 * <p>
 * 典型场景：{@code /auth/me} 用来告诉前端"你有哪些门店"，此时用户还没选门店，
 * 若要求必须带门店头就会死锁；平台侧的商户管理接口也只操作商户维度数据。
 * <p>
 * 标注后：仍会解析门店（带了就校验授权），但不强制要求必须有。
 * 未标注的接口在"可管多家门店却没指定门店"时返回 403，避免拿错门店的数据。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface TenantOptional {
}
