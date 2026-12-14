package com.chiyu.common;

import java.util.Set;

/**
 * FDI 牙位编码的共用校验。
 * <p>
 * 病历牙位图与治疗计划都按 FDI 标记患牙。规则必须只有一份：
 * 一旦两处各写一套，改了其中一处就会出现「病历合法的牙位在治疗计划里保存不了」。
 * 编码规则：第一位是象限（1-4 恒牙、5-8 乳牙），第二位是牙位序号
 * （恒牙 1-8、乳牙 1-5）。
 */
public final class ToothCodes {

    /** 牙位状况枚举。空值表示只标记牙位、不指定状况。 */
    public static final Set<String> CONDITIONS = Set.of(
            "正常", "龋齿", "已充填", "缺失", "残根", "冠修复", "根管治疗后",
            "种植牙", "阻生", "松动", "待治疗");

    private ToothCodes() {
    }

    /**
     * @return 规范化后的两位编码；入参为空返回 null 表示「未指定」。格式非法直接拒绝。
     */
    public static String normalizeOrNull(String raw) {
        String code = raw == null ? "" : raw.trim();
        if (code.isEmpty()) {
            return null;
        }
        if (!code.matches("\\d{2}")) {
            throw new BizException(400, "牙位编码必须是两位 FDI 数字，如 36");
        }
        int quad = code.charAt(0) - '0';
        int idx = code.charAt(1) - '0';
        boolean permanent = quad >= 1 && quad <= 4;
        boolean primary = quad >= 5 && quad <= 8;
        if (!permanent && !primary) {
            throw new BizException(400, "牙位「" + code + "」象限不合法：恒牙 1-4，乳牙 5-8");
        }
        if (permanent && (idx < 1 || idx > 8)) {
            throw new BizException(400, "恒牙牙位「" + code + "」序号应为 1-8");
        }
        if (primary && (idx < 1 || idx > 5)) {
            throw new BizException(400, "乳牙牙位「" + code + "」序号应为 1-5");
        }
        return code;
    }
}
