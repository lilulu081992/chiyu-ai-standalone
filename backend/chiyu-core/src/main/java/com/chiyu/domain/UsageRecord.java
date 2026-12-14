package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 按月用量统计，账单依据。
 * <p>
 * 服务模式按月/店收费，{@code monthlyFee} 在门店表；本表只记用量，
 * 用于核对"这家店这个月到底用掉多少"，以及续费谈判时的事实基础。
 */
@Data
@TableName("usage_record")
public class UsageRecord {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** yyyy-MM */
    private String statMonth;

    private Integer callCount;

    private Integer aiHandledCount;

    private Integer appointmentCount;

    private Integer transferCount;

    private Long durationSec;

    private LocalDateTime updatedAt;
}
