package com.chiyu.dto;

import java.time.LocalDate;

/**
 * 预约指令（内部使用）。
 * <p>
 * v41 增 {@code source}：电话/对话预约由对话引擎传 {@code AI_CALL}，小程序自助预约传
 * {@code MINIAPP}。该字段只用于落库前区分来源与写日志，不参与幂等键构成——
 * 幂等键仍由「会话/患者 + 医生 + 日期 + 时段」决定，新增来源不会改变既有去重行为。
 * <p>
 * 为了避免逐个改动既有调用点，保留了 7 参数构造器（来源默认 {@code AI_CALL}）。
 */
public record BookCommand(
        Long sessionId,
        Long doctorId,
        Long serviceItemId,
        LocalDate date,
        String time,
        String patientName,
        String patientPhone,
        String source
) {

    /** 来源：AI 电话/在线对话 */
    public static final String SOURCE_AI_CALL = "AI_CALL";
    /** 来源：患者小程序自助 */
    public static final String SOURCE_MINIAPP = "MINIAPP";

    /** 兼容 v40 及以前的调用：不传来源时按电话预约处理 */
    public BookCommand(Long sessionId, Long doctorId, Long serviceItemId, LocalDate date,
                       String time, String patientName, String patientPhone) {
        this(sessionId, doctorId, serviceItemId, date, time, patientName, patientPhone, SOURCE_AI_CALL);
    }
}
