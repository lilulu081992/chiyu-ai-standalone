package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 医保价目（迁移自「智齿云」tech_items）。门店内编码唯一，停用不删除，历史收费可追溯。 */
@Data
@TableName("charge_item")
public class ChargeItem {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String code;

    private String name;

    private String category;

    /** 技术 / 耗材 */
    private String techFlag;

    private String feeGroup;

    /** 甲类 / 乙类 / 自费 */
    private String medicalInsurance;

    private String billingUnit;

    private BigDecimal outpatientPrice;

    /** SERVICE 诊疗 / TECH 技工 / MATERIAL 耗材，为空按 SERVICE 处理 */
    private String itemKind;

    /** 单位技术费；与 materialFee 都为 0 时按「全额计入技术费」处理 */
    private BigDecimal techFee;

    /** 单位材料费；与 techFee 之和必须等于门诊价，否则拒绝开单 */
    private BigDecimal materialFee;

    @com.baomidou.mybatisplus.annotation.TableField("insurance_price_1")
    private BigDecimal insurancePrice1;

    @com.baomidou.mybatisplus.annotation.TableField("insurance_price_2")
    private BigDecimal insurancePrice2;

    @com.baomidou.mybatisplus.annotation.TableField("insurance_price_3")
    private BigDecimal insurancePrice3;

    private BigDecimal limitPrice;

    private String pricingMethod;

    private String calcMethod;

    private String pricingNote;

    /** 服务产出与价格构成说明 */
    private String serviceContent;

    private String chargeItemType;

    private String chargeLevel;

    private String approvalFlag;

    private Integer enabled;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
