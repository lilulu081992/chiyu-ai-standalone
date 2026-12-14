package com.chiyu.his;

import java.time.LocalDate;

/**
 * 单个号源。
 */
public record AvailableSlot(String doctorId, LocalDate date, String time, boolean available) {
}
