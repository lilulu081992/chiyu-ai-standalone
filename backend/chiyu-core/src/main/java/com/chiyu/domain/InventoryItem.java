package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 耗材档案；安全库存用于低量预警。 */
@Data
@TableName("inventory_item")
public class InventoryItem {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;
    private String sku;
    private String name;
    private String category;
    private String spec;
    private String unit;
    private BigDecimal safetyStock;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
