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
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
