package com.chiyu.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 技工加工模块的写入命令。 */
public final class DentureCommands {

    private DentureCommands() {
    }

    public record VendorCommand(String name, String contact, String phone, String address,
                                Integer cycleDays, String remark) {
    }

    public record VendorStatusCommand(Integer status) {
    }

    public record PresetCommand(String type, String value) {
    }

    /**
     * 加工单。
     * <p>
     * 金额一律服务端按「单价 × 数量」重算，不采信前端合计；
     * 预计交付不填时按加工厂默认周期推算，避免运营漏填后统计不到逾期单。
     * <p>
     * v41 增 {@code slaDue / costMaterial / costLabor}：SLA 交期决定是否预警，
     * 材料与人工成本用于算单件毛利。三者可空，未传时 slaDue 取预计交付日、成本按 0。
     */
    public record OrderCommand(Long clinicPatientId, Long recordId, Long vendorId, String vendorName,
                               String productType, String toothCodes, String shade, String material,
                               Integer quantity, BigDecimal unitPrice, LocalDate orderDate,
                               LocalDate expectedDate, String note,
                               LocalDate slaDue, BigDecimal costMaterial, BigDecimal costLabor) {

        /** 兼容 v40：不传 SLA 与成本 */
        public OrderCommand(Long clinicPatientId, Long recordId, Long vendorId, String vendorName,
                            String productType, String toothCodes, String shade, String material,
                            Integer quantity, BigDecimal unitPrice, LocalDate orderDate,
                            LocalDate expectedDate, String note) {
            this(clinicPatientId, recordId, vendorId, vendorName, productType, toothCodes, shade,
                    material, quantity, unitPrice, orderDate, expectedDate, note, null, null, null);
        }
    }

    public record OrderStatusCommand(String status, LocalDate tryInDate, String note) {
    }

    /**
     * 技工生产节点推进（v41）。
     * <p>
     * 与 {@code status} 是两条线：status 是物流/交付状态（不改历史语义），
     * stage 是加工厂内的生产节点，用于考核「回件用了几天、试戴是否超期」。
     * 节点只能按 ORDER_SENT → RETURNED → TRY_IN → DONE 顺序推进，
     * 返工（REWORK）后必须重新回件，不允许跳级。
     */
    public record StageCommand(String stage, LocalDate slaDue, BigDecimal costMaterial,
                               BigDecimal costLabor, String note) {
    }
}
