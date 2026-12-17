package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 会员等级规则：门店自己配门槛与折扣。
 * <p>
 * 折扣率是「折后价 / 原价」，0.9000 表示 9 折；折扣金额 = 金额 × (1 - 折扣率)。
 * 等级只升不降：累计实收跨过门槛自动升级，患者退费导致金额回落时不自动降级，
 * 避免同一患者一天内权益来回切换。
 */
@Data
@TableName("membership_rule")
public class MembershipRule {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 等级编码，门店内唯一，如 NORMAL / SILVER / GOLD */
    private String levelCode;

    private String levelName;

    /** 累计实收门槛，含本数 */
    private BigDecimal thresholdAmount;

    /** 折后价 / 原价，0.9000 = 9 折 */
    private BigDecimal discountRate;

    /** 积分倍率，1.00 = 1 元 1 分 */
    private BigDecimal pointsRate;

    /** 1 启用 / 0 停用 */
    private Integer status;

    private Integer sortNo;

    private String remark;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
