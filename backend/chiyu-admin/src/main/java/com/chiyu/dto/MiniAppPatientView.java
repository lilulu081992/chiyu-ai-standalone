package com.chiyu.dto;

import java.time.LocalDateTime;

/**
 * 患者档案关联的小程序身份。
 * <p>
 * 小程序患者是全局身份，门店档案通过 {@code clinic_patient.patient_id} 关联；
 * 这里额外带上门店积分余额与当前门店内已绑定的档案，便于后台判断是否可绑定。
 */
public record MiniAppPatientView(
        Long id,
        String nickname,
        String phoneMasked,
        String phone,
        String avatarUrl,
        Integer status,
        LocalDateTime lastLoginAt,
        Integer pointsBalance,
        Long boundClinicPatientId,
        String boundPatientName) {
}
