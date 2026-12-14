package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 考勤记录（迁移自「智齿云」attendance）。
 * <p>
 * 迟到/早退/工时由当天排班推算，补录单独标记 source=MANUAL，
 * 这样统计口径能区分「真实打卡」和「事后补登」。
 */
@Data
@TableName("attendance_record")
public class AttendanceRecord {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long employeeId;

    private LocalDate workDate;

    private LocalDateTime clockIn;

    private LocalDateTime clockOut;

    /** NORMAL / LATE / EARLY / LATE_EARLY / ABSENT / LEAVE / MANUAL */
    private String status;

    private Integer lateMinutes;

    private Integer earlyMinutes;

    private Integer workMinutes;

    /** WEB / MANUAL / IMPORT */
    private String source;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
