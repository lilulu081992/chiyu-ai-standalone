package com.chiyu.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * 文本取值、长度校验与金额规整。
 * <p>
 * 各 Service 原先各自复制了 trimToNull / requireText / text 等私有方法（实现完全一致），
 * 统一收敛到这里；调用方用 {@code import static} 引用，方法名与错误文案保持不变。
 */
public final class Texts {

    private Texts() {
    }

    /**
     * 去首尾空白；null 与全空白统一归一为 null。
     * <p>
     * 同时修复导入链路常见的 UTF-8→cp1252 二次编码乱码。放在公共入口而不是
     * 某个导入 Service，价目表、库存、患者档案、病历等所有走文本校验的写入都能受益。
     */
    public static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return TextRepair.repair(value.trim());
    }

    /** 必填文本：缺失报「X不能为空」，超长报「X不能超过 N 字」。 */
    public static String requireText(String value, String label, int maxLen) {
        String v = trimToNull(value);
        if (v == null) {
            throw new BizException(400, label + "不能为空");
        }
        return lengthChecked(v, label, maxLen);
    }

    /** 可选文本：为空返回 null，仅超长时报 400。 */
    public static String text(String value, String label, int maxLen) {
        String v = trimToNull(value);
        return v == null ? null : lengthChecked(v, label, maxLen);
    }

    /** 为空时取兜底值。 */
    public static String blankTo(String value, String fallback) {
        String v = trimToNull(value);
        return v == null ? fallback : v;
    }

    private static String lengthChecked(String v, String label, int maxLen) {
        if (v.length() > maxLen) {
            throw new BizException(400, label + "不能超过 " + maxLen + " 字");
        }
        return v;
    }

    /** 金额/数量上限：超过 10 亿视为误填，避免 DECIMAL 溢出变成 500（R4-19） */
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");

    /** 金额必须非负、两位小数 HALF_UP；null 视为 0。 */
    public static BigDecimal money(BigDecimal value, String label) {
        BigDecimal v = value == null ? BigDecimal.ZERO : value;
        if (v.signum() < 0) {
            throw new BizException(400, label + "不能为负数");
        }
        if (v.compareTo(MAX_AMOUNT) > 0) {
            throw new BizException(400, label + "超出允许范围（最大 " + MAX_AMOUNT + "），请核对后重试");
        }
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    /** 严格正数金额（收款/退款）。 */
    public static BigDecimal positiveMoney(BigDecimal value, String label) {
        BigDecimal v = money(value, label);
        if (v.signum() <= 0) {
            throw new BizException(400, label + "必须大于 0");
        }
        return v;
    }

    /**
     * P1-7：日期不得早于今天。用于预约、排班、回访到期日、入库效期等禁止补录历史数据的入口。
     * null 由调用方按业务决定默认值，这里只在有值时校验。
     */
    public static LocalDate notPast(LocalDate value, String label) {
        if (value != null && value.isBefore(LocalDate.now())) {
            throw new BizException(400, label + "不能早于今天");
        }
        return value;
    }

    /**
     * P1-6：生日不得晚于今天。为空合法（可选字段）。
     */
    public static LocalDate birthday(LocalDate value) {
        if (value != null && value.isAfter(LocalDate.now())) {
            throw new BizException(400, "出生日期不能晚于今天");
        }
        return value;
    }

    /**
     * P1-6：18 位身份证校验位校验。为空合法（可选字段）。
     * 前 17 位必须为数字，末位为数字或 X/x；校验位按 GB 11643-1999 权重计算。
     */
    public static String idCard(String value) {
        String v = trimToNull(value);
        if (v == null) {
            return null;
        }
        if (!v.matches("^\\d{17}[\\dXx]$")) {
            throw new BizException(400, "身份证号必须是 18 位且前 17 位为数字");
        }
        int[] weights = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
        char[] checks = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (v.charAt(i) - '0') * weights[i];
        }
        char expected = checks[sum % 11];
        char actual = Character.toUpperCase(v.charAt(17));
        if (actual != expected) {
            throw new BizException(400, "身份证号校验位不正确");
        }
        return v;
    }

    /**
     * 患者展示名（R6-P1-10）：已删除（软删）档案统一显示「已删除档案（病历号 X）」，
     * 不再暴露主键或在不同页面叫法不一；正常档案返回姓名。
     */
    public static String patientDisplay(com.chiyu.domain.ClinicPatient p) {
        if (p == null) {
            return "已删除档案";
        }
        if (p.getDeleted() != null && p.getDeleted() == 1) {
            return "已删除档案（病历号 " + (p.getChartNo() == null ? "-" : p.getChartNo()) + "）";
        }
        return p.getName();
    }
}
