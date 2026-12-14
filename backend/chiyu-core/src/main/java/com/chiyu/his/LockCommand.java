package com.chiyu.his;

import java.time.LocalDate;

/**
 * 锁号指令。
 * <p>
 * {@code idempotencyKey} 由调用方生成并保证唯一，适配层必须用它做幂等：
 * 同一个 key 重复调用要返回同一结果，而不是重复占用号源。
 */
public record LockCommand(
        String tenantId,
        String idempotencyKey,
        String hisDoctorId,
        LocalDate date,
        String time,
        String patientName,
        String patientPhone
) {
}
