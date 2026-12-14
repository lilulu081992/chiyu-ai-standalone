package com.chiyu.ops;

import com.chiyu.auth.AuthContext;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 运营模块共享的租户、金额与文本校验。 */
final class OpsSupport {

    private OpsSupport() {
    }

    static Long tenant() {
        return TenantContext.require();
    }

    static String operator() {
        try {
            return AuthContext.require().username();
        } catch (RuntimeException e) {
            return "system";
        }
    }

    static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    static String requireText(String value, String label, int maxLen) {
        String t = trimToNull(value);
        if (t == null) {
            throw new BizException(400, label + "不能为空");
        }
        if (t.length() > maxLen) {
            throw new BizException(400, label + "不能超过 " + maxLen + " 字");
        }
        return t;
    }

    static BigDecimal money(BigDecimal value, String label) {
        BigDecimal v = value == null ? BigDecimal.ZERO : value;
        if (v.signum() < 0) {
            throw new BizException(400, label + "不能为负数");
        }
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    static BigDecimal positiveMoney(BigDecimal value, String label) {
        BigDecimal v = money(value, label);
        if (v.signum() <= 0) {
            throw new BizException(400, label + "必须大于 0");
        }
        return v;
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
