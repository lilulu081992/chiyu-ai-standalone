package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 耗材批次：同一 SKU 可以多批号、多效期，出库按效期 FIFO。 */
@Data
@TableName("inventory_batch")
public class InventoryBatch {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;
    private Long itemId;
    private String batchNo;
    private BigDecimal quantity;
    private BigDecimal unitCost;
    private LocalDate expiryDate;
    private LocalDateTime createdAt;
}
