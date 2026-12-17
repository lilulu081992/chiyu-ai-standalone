package com.chiyu.ops;

import com.chiyu.common.BizException;
import com.chiyu.common.Operators;
import com.chiyu.common.Texts;
import com.chiyu.common.tenant.TenantContext;

import java.math.BigDecimal;

/** 运营模块共享的租户、金额与文本校验；纯文本/金额规则统一走 {@link Texts}。 */
final class OpsSupport {

    private OpsSupport() {
    }

    static Long tenant() {
        return TenantContext.require();
    }

    static String operator() {
        return Operators.currentOperator();
    }

    static String trimToNull(String s) {
        return Texts.trimToNull(s);
    }

    static String requireText(String value, String label, int maxLen) {
        return Texts.requireText(value, label, maxLen);
    }

    static BigDecimal money(BigDecimal value, String label) {
        return Texts.money(value, label);
    }

    static BigDecimal positiveMoney(BigDecimal value, String label) {
        return Texts.positiveMoney(value, label);
    }

    static String requireTime(String value, String label) {
        String t = requireText(value, label, 5);
        if (!t.matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            throw new BizException(400, label + "格式应为 HH:mm");
        }
        return t;
    }

    static String maskPhone(String phone) {
        String t = trimToNull(phone);
        if (t == null) {
            return null;
        }
        String digits = t.replaceAll("\\D", "");
        if (digits.length() < 7) {
            return "*".repeat(digits.length());
        }
        return digits.substring(0, 3) + "****" + digits.substring(digits.length() - 4);
    }

    static String digits(String phone) {
        String t = trimToNull(phone);
        return t == null ? "" : t.replaceAll("\\D", "");
    }
}
