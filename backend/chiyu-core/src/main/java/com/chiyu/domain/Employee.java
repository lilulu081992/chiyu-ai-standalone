package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 员工档案（迁移自「智齿云」employees）。排班与考勤都以员工为准，不直接绑账号。 */
@Data
@TableName("employee")
public class Employee {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String empNo;

    private String name;

    private String role;

    private String department;

    /** 关联医生档案（可空）；设置后考勤排班会同步生成医生出诊班次 */
    private Long doctorId;

    private String phone;

    /** ACTIVE / LEFT */
    private String status;

    private LocalDate joinDate;

    private String remark;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
