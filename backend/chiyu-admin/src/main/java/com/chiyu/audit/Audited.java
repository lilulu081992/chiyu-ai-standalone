package com.chiyu.audit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注需要留痕的操作。
 * <p>
 * 覆盖原则：**凡是会改变客户数据或影响电话接听的动作都要留痕**。
 * 查询类接口不标——审计表长得太快会掩盖真正的关键操作。
 * <p>
 * {@code detail} 由切面自动从入参生成，密码类字段会被剔除，绝不落明文。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audited {

    /** 动作编码，如 ACCOUNT_CREATE、TRANSFER_DISABLE、KB_UPDATE */
    String action();

    /** 目标类型：ACCOUNT / MERCHANT / TENANT / KB / ROLE / MENU / CALL */
    String targetType();

    /** 目标 ID 取第几个参数（从 0 开始），-1 表示取返回对象里的 id */
    int targetIdArg() default -1;

    /** 额外说明，写进 detail 前缀 */
    String note() default "";
}
