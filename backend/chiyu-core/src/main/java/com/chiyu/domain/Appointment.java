package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 预约单。
 * <p>
 * {@code idempotencyKey} 上有唯一索引，是"同一会话同一号源只锁一次"的最后一道防线。
 * v2 不写 HIS，{@code notified} 标记是否已推送给前台，它同时是服务交付凭据与计费依据。
 */
@Data
@TableName("appointment")
public class Appointment {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long sessionId;

    /** 来源患者（小程序自助预约）。电话预约为空 */
    private Long patientId;

    /** 患者姓名快照 */
    private String patientName;

    /** 患者电话脱敏快照 */
    private String patientPhoneMasked;

    private Long doctorId;

    private Long serviceItemId;

    /** 项目名称：手工预约自由录入，列表直接展示，不依赖服务项目档案 */
    private String serviceName;

    private LocalDate appointDate;

    /** HH:mm */
    private String appointTime;

    /** SHA256(tenantId|sessionId|doctorId|date|time) */
    private String idempotencyKey;

    /** CONFIRMED / CANCELLED / FAILED */
    private String status;

    private String failReason;

    /** 是否已推送给前台（短信/企微），0 未推送 / 1 已推送 */
    private Integer notified;

    /** v41 初诊/复诊：FIRST / REVISIT，旧行读出为 FIRST */
    private String visitType;

    /** v41 预计诊疗时长（分钟），可空 */
    private Integer estMinutes;

    /** v41 椅位，可空；为空表示未指定 */
    private Long chairId;

    /**
     * v41 当日排队号，叫号时分配。
     * <p>
     * 为 {@code NULL} 时不参与唯一索引（MySQL/H2 唯一索引允许多个 NULL），
     * 因此存量预约不受影响；并发重号由 {@code uk_appointment_queue} 兜底。
     */
    private Integer queueNo;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
