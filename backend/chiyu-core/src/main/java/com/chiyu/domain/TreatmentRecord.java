package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 处置明细：一行 = 一颗牙上做的一个项目。
 * <p>
 * 金额口径只有一条：{@code techFee + materialFee = amount}，三者都由服务端计算。
 * 引用价目时按价目的技耗拆分 × 数量；手工项没有拆分时全部计入技术费。
 * 价目快照（编码/分类/单位/医保类别/标准价）一并落库，价目停用或调价后
 * 这条处置记录仍能独立出账，也能按当时的医保类别对账。
 */
@Data
@TableName("treatment_record")
public class TreatmentRecord {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long orderId;

    /** 服务端按提交顺序编号 */
    private Integer seq;

    /** FDI 牙位，空 = 不针对具体牙（麻醉、检查、洁牙） */
    private String toothCode;

    private Long chargeItemId;

    private String itemCode;

    private String itemName;

    /** SERVICE 诊疗 / TECH 技工 / MATERIAL 耗材 */
    private String itemKind;

    private String category;

    private String billingUnit;

    /** 医保类别快照：甲类 / 乙类 / 自费 */
    private String insuranceType;

    private BigDecimal standardPrice;

    private BigDecimal quantity;

    private BigDecimal unitPrice;

    /** 本行技术费 = 单位技术费 × 数量 */
    private BigDecimal techFee;

    /** 本行材料费 = 单位材料费 × 数量 */
    private BigDecimal materialFee;

    /** 本行合计，等于 techFee + materialFee */
    private BigDecimal amount;

    private Long executorId;

    private String executorName;

    /** 执行时间，处置单完成时回填 */
    private LocalDateTime executedAt;

    private String remark;

    private LocalDateTime createdAt;
}
