package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 设备维护记录（迁移自「智齿云」equipment_maintenance）。
 * <p>
 * next_due_date 是提醒的依据：保养登记时填下次到期，首页才能算出「本月待保养」。
 */
@Data
@TableName("equipment_maintenance")
public class EquipmentMaintenance {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long equipmentId;

    /** MAINTENANCE 保养 / REPAIR 维修 / CALIBRATION 校准 */
    private String maintType;

    private LocalDate doneDate;

    private LocalDate nextDueDate;

    private BigDecimal cost;

    private String vendor;

    private String content;

    /** OK 合格 / NG 不合格 */
    private String result;

    private String operator;

    private LocalDateTime createdAt;
}
