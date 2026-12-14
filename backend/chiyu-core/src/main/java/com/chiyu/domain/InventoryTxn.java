package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 库存流水：IN 入库 / OUT 领用 / ADJUST 盘点。 */
@Data
@TableName("inventory_txn")
public class InventoryTxn {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;
    private Long itemId;
    private Long batchId;
    private String type;
    private BigDecimal quantity;
    private BigDecimal beforeQty;
    private BigDecimal afterQty;
    private String operator;
    private String remark;
    private LocalDateTime createdAt;
}
