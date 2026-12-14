package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 设备台账（迁移自「智齿云」equipment）。
 * <p>
 * 状态与保修期分开存：设备停用不等于报废，保修到期也要单独提醒，
 * 二者混在一个字段里就没法回答「哪些设备该续保」。
 */
@Data
@TableName("equipment")
public class Equipment {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String name;

    private String category;

    private String brand;

    private String model;

    private String serialNo;

    private String location;

    private String owner;

    private LocalDate purchaseDate;

    private LocalDate warrantyUntil;

    /** NORMAL 正常 / REPAIR 维修中 / OFFLINE 停用 / SCRAPPED 报废 */
    private String status;

    private String remark;

    private Integer deleted;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
