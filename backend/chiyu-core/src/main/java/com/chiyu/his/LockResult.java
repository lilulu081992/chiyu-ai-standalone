package com.chiyu.his;

/**
 * 锁号结果。
 */
public record LockResult(boolean success, String hisAppointmentId, String failCode, String failMsg) {

    public static LockResult ok(String hisAppointmentId) {
        return new LockResult(true, hisAppointmentId, null, null);
    }

    public static LockResult fail(String failCode, String failMsg) {
        return new LockResult(false, null, failCode, failMsg);
    }
}
