package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 预约变更轨迹：改约不覆盖原单，轨迹单独留痕。 */
@Data
@TableName("appointment_log")
public class AppointmentLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;
    private Long appointmentId;
    /** CREATE / RESCHEDULE / CANCEL / STATUS */
    private String action;
    private LocalDate fromDate;
    private String fromTime;
    private LocalDate toDate;
    private String toTime;
    private String reason;
    private String operator;
    private LocalDateTime createdAt;
}
