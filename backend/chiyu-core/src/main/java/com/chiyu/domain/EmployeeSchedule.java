package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** 员工排班（迁移自「智齿云」employee_schedules）。同一天允许早/中/晚多个班次。 */
@Data
@TableName("employee_schedule")
public class EmployeeSchedule {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long employeeId;

    private LocalDate workDate;

    private String shift;

    private LocalTime startTime;

    private LocalTime endTime;

    private String department;

    private String remark;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
