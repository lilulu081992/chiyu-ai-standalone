package com.chiyu.common;

import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;

/**
 * 操作人取名。原先是各 Controller / Service 里逐份复制的 operator() / currentOperator()。
 */
public final class Operators {

    private Operators() {
    }

    /** 审计字段落库用：当前登录账号名；无登录态（定时任务、回调）记 system。 */
    public static String currentOperator() {
        try {
            return AuthContext.require().username();
        } catch (RuntimeException e) {
            return "system";
        }
    }

    /** 页面展示用：优先显示名，缺显示名回落账号名。 */
    public static String operator() {
        AuthUser me = AuthContext.require();
        return me.displayName() == null || me.displayName().isBlank() ? me.username() : me.displayName();
    }
}
