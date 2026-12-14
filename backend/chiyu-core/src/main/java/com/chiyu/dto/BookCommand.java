package com.chiyu.dto;

import java.time.LocalDate;

/**
 * 预约指令（内部使用）。
 */
public record BookCommand(
        Long sessionId,
        Long doctorId,
        Long serviceItemId,
        LocalDate date,
        String time,
        String patientName,
        String patientPhone
) {
}
