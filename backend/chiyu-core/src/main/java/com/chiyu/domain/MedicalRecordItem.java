package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 病历处置明细（划价项）。金额由服务端按 quantity × unitPrice 重算，不信任前端传的 amount。 */
@Data
@TableName("medical_record_item")
public class MedicalRecordItem {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long recordId;

    private Long serviceItemId;

    /** 价目表 charge_item.id，划价时引用，生成账单时原样带入 */
    private Long chargeItemId;

    private String itemCode;

    private String billingUnit;

    private String insuranceType;

    /** 划价时的价目标准价快照 */
    private BigDecimal standardPrice;

    private String itemName;

    private BigDecimal quantity;

    private BigDecimal unitPrice;

    private BigDecimal amount;

    private String remark;

    private LocalDateTime createdAt;
}
