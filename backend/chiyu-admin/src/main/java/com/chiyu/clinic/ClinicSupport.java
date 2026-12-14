package com.chiyu.clinic;

import com.chiyu.auth.AuthContext;
import com.chiyu.common.BizException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 门诊模块共享的轻量校验与脱敏工具。 */
final class ClinicSupport {

    private ClinicSupport() {
    }

    static String currentOperator() {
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

    /** 金额必须非负、最多两位小数，统一 HALF_UP 后返回；null 视为 0。 */
    static BigDecimal money(BigDecimal value, String label) {
        BigDecimal v = value == null ? BigDecimal.ZERO : value;
        if (v.signum() < 0) {
            throw new BizException(400, label + "不能为负数");
        }
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    /** 严格正数金额（收款/退款）。 */
    static BigDecimal positiveMoney(BigDecimal value, String label) {
        BigDecimal v = money(value, label);
        if (v.signum() <= 0) {
            throw new BizException(400, label + "必须大于 0");
        }
        return v;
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

    static String maskIdCard(String idCard) {
        String t = trimToNull(idCard);
        if (t == null) {
            return null;
        }
        if (t.length() < 8) {
            return "*".repeat(t.length());
        }
        return t.substring(0, 4) + "**********" + t.substring(t.length() - 4);
    }
}
