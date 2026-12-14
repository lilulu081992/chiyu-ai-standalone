package com.chiyu.his;

import java.time.LocalDate;

/**
 * 号源查询参数。
 */
public record SlotQuery(String tenantId, String hisDoctorId, LocalDate date) {
}
