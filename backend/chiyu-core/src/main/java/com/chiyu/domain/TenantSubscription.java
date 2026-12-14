package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 门店订阅。计费单位是门店（tenant），不是商户：
 * 同一份合同下 A 店买增长包、B 店只买 AI 电话是常见组合。
 * <p>
 * 金额与 AI 分钟数在这里快照，避免以后调价把历史账单一起改掉。
 */
@Data
@TableName("tenant_subscription")
public class TenantSubscription {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 套餐编码，见 {@code com.chiyu.module.ModuleCatalog} */
    private String skuCode;

    /** 月费快照 */
    private BigDecimal monthlyFee;

    /** 每月包含的 AI 分钟数 */
    private Integer aiMinutesIncluded;

    /** 超量单价（元/分钟） */
    private BigDecimal aiOveragePrice;

    /** 每月 AI 分钟封顶（= 200% 阈值），达到后停 AI */
    private Integer aiMinutesCap;

    /** 每月外呼分钟上限 */
    private Integer outboundMinutesCap;

    private LocalDate serviceStart;

    private LocalDate serviceEnd;

    /** 1 启用 / 0 停用 */
    private Integer status;

    /** 1 自动续费 / 0 到期停用 */
    private Integer autoRenew;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
