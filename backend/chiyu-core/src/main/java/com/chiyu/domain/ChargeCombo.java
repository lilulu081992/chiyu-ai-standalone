package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 收费组合（迁移自「智齿云」tech_combos）：明细以 JSON 保存，合计由服务端重算。 */
@Data
@TableName("charge_combo")
public class ChargeCombo {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String code;

    private String name;

    private String category;

    private String remark;

    /** 明细数组：[{name,code,category,unit,price,quantity,note}] */
    private String itemsJson;

    private BigDecimal totalTechFee;

    private BigDecimal totalConsumableFee;

    private BigDecimal totalFee;

    private Integer enabled;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
