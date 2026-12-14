package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 患者标签字典（门店自定义）。 */
@Data
@TableName("clinic_tag")
public class ClinicTag {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String name;

    private String color;

    private Integer sortNo;

    private Integer status;

    private LocalDateTime createdAt;
}
