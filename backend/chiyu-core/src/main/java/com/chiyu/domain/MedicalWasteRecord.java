package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 医疗废物记录（迁移自「智齿云」medical_waste_records）。
 * <p>
 * 按「日期 + 类别」记账，重量用于与回收单位对账，联单号用于环保核查追溯。
 */
@Data
@TableName("medical_waste_record")
public class MedicalWasteRecord {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private LocalDate recordDate;

    /** INFECTIOUS / INJURIOUS / PATHOLOGICAL / PHARMACEUTICAL / CHEMICAL */
    private String category;

    private BigDecimal weightKg;

    private Integer bagCount;

    private Integer boxCount;

    private String handoverPerson;

    private String receiverOrg;

    private String manifestNo;

    private String disposalMethod;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;
}
