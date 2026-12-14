package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 阶段内的处置项目。阶段可以跨牙位，项目也可以只针对一颗牙。
 */
@Data
@TableName("treatment_plan_item")
public class TreatmentPlanItem {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long planId;

    private Long stageId;

    private String itemName;

    /** FDI 牙位，可为空表示不针对具体牙（如麻醉、检查） */
    private String toothCode;

    private BigDecimal quantity;

    private BigDecimal unitPrice;

    /** quantity × unitPrice，服务端重算 */
    private BigDecimal amount;

    private String remark;

    private LocalDateTime createdAt;
}
