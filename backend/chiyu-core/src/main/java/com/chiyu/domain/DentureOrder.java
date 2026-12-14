package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 义齿 / 技工加工单（迁移自「智齿云」denture_orders + lab_orders）。
 * <p>
 * 状态机：ORDERED 已下单 → PROCESSING 制作中 → QC 质检中 → SHIPPING 物流中
 * → ARRIVED 已到货 → TRIED 已试戴 → COMPLETED 已完成；任意未完成状态可取消。
 * 到货、试戴、完成同时写入对应日期，报表按日期统计，而不是靠状态文本猜。
 */
@Data
@TableName("denture_order")
public class DentureOrder {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long clinicPatientId;

    private Long recordId;

    private String orderNo;

    private Long vendorId;

    /** 厂名快照 */
    private String vendorName;

    private String productType;

    /** FDI 牙位，逗号分隔 */
    private String toothCodes;

    private String shade;

    private String material;

    private Integer quantity;

    private BigDecimal unitPrice;

    private BigDecimal amount;

    private LocalDate orderDate;

    private LocalDate expectedDate;

    private LocalDate receivedDate;

    private LocalDate tryInDate;

    private LocalDate completedDate;

    private String status;

    // ---- v41 SLA 与成本 ----
    /** SLA 交期：超过该日期未到「完成」即视为超期，用于加工厂时效考核 */
    private LocalDate slaDue;
    /** 生产节点：ORDER_SENT / RETURNED / TRY_IN / REWORK / DONE（与 status 并存，语义不同） */
    private String stage;
    /** 材料成本（整单） */
    private BigDecimal costMaterial;
    /** 人工成本（整单） */
    private BigDecimal costLabor;

    private Integer deleted;

    private String note;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
