package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 收费单明细。source=RECORD 表示由病历划价生成，MANUAL 表示前台手工开单。 */
@Data
@TableName("bill_item")
public class BillItem {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long billId;

    /** 价目表 charge_item.id，为空表示未引用价目的手工项 */
    private Long chargeItemId;

    /** 价目编码快照，便于医保对账与报表按编码汇总 */
    private String itemCode;

    private String category;

    private String billingUnit;

    /** 医保类别快照：甲类 / 乙类 / 自费 */
    private String insuranceType;

    /** 价目标准价快照：下单时的价目表价格，后续调价不影响历史单据 */
    private BigDecimal standardPrice;

    /** 1 = 手工项（未引用价目），改价与退费需走审批 */
    private Integer manualItem;

    private String itemName;

    private BigDecimal quantity;

    private BigDecimal unitPrice;

    private BigDecimal amount;

    /** SERVICE / TECH / MATERIAL；v42 之前的明细为空 */
    private String itemKind;

    /** 本行技术费，v42 之前的历史行为 0 */
    private BigDecimal techFee;

    /** 本行材料费，v42 之前的历史行为 0 */
    private BigDecimal materialFee;

    private String source;

    private LocalDateTime createdAt;
}
