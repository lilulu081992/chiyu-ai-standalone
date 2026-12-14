package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 医生班次：一天一个时段的排班，OFF 表示停诊。 */
@Data
@TableName("doctor_shift")
public class DoctorShift {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;
    private Long doctorId;
    private String doctorName;
    private LocalDate shiftDate;
    /** HH:mm */
    private String startTime;
    /** HH:mm */
    private String endTime;
    private Integer slotMinutes;
    /** NORMAL / OFF */
    private String status;
    private String reason;
    /**
     * 椅位（v41）。可为空：空表示「未指定」，椅位视图会归入「未指定」列。
     * <p>
     * 刻意不参与 {@code uk_shift_slot}：现有唯一键已保证「同医同时段唯一」，
     * 若把椅位纳入唯一键会放宽约束、引发同一医生双订；椅位冲突只在应用层提示。
     */
    private Long chairId;
    /** 由哪个排班模板生成（v41）；手工新增的班次为空 */
    private Long templateId;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
