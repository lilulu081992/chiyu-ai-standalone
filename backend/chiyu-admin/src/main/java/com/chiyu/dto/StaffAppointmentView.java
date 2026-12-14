package com.chiyu.dto;

import java.time.LocalDate;

/**
 * 员工端预约看板行。
 * <p>
 * 比原始 appointment 多带医生与项目名称：前台在移动端看到的是"李主任 · 超声波洁牙"，
 * 而不是两个内部 ID。原始列表接口保持不动，避免影响现有管理后台。
 */
public record StaffAppointmentView(
        Long id,
        String patientName,
        String patientPhoneMasked,
        Long doctorId,
        String doctorName,
        Long serviceItemId,
        String serviceName,
        LocalDate appointDate,
        String appointTime,
        String status,
        Integer notified
) {
}
