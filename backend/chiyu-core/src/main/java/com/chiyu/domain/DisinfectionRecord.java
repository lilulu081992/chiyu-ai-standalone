package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 消毒灭菌记录（迁移自「智齿云」disinfection_records）。
 * <p>
 * 生物监测结果单独存 PENDING/PASS/FAIL：只有判读合格才能放行器械，
 * 把「已灭菌」和「监测合格」合成一个状态会让不合格批次被当成可用。
 */
@Data
@TableName("disinfection_record")
public class DisinfectionRecord {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String batchNo;

    /** STEAM / PLASMA / CHEMICAL / UV */
    private String method;

    private String equipmentName;

    private LocalDateTime startedAt;

    private LocalDateTime endedAt;

    private BigDecimal temperature;

    private Integer durationMin;

    private Integer packCount;

    /** PENDING 待判读 / PASS 合格 / FAIL 不合格 */
    private String monitorResult;

    private String operator;

    private String reviewer;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;
}
