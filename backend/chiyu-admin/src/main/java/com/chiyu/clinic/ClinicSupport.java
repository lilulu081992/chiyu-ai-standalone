package com.chiyu.clinic;

import com.chiyu.common.BizException;
import com.chiyu.common.Operators;
import com.chiyu.common.Texts;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.repository.ClinicPatientMapper;

import java.math.BigDecimal;

/** 门诊模块共享的轻量校验与脱敏工具；纯文本/金额规则统一走 {@link Texts}。 */
final class ClinicSupport {

    private ClinicSupport() {
    }

    /** 患者档案必须存在且未进回收站，否则 404。 */
    static ClinicPatient requirePatient(ClinicPatientMapper mapper, Long patientId) {
        if (patientId == null) {
            throw new BizException(400, "缺少患者档案");
        }
        ClinicPatient p = mapper.selectById(patientId);
        if (p == null || (p.getDeleted() != null && p.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
        return p;
    }

    static String currentOperator() {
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
