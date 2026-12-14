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
     */
    public record OrderCommand(Long clinicPatientId, Long recordId, Long vendorId, String vendorName,
                               String productType, String toothCodes, String shade, String material,
                               Integer quantity, BigDecimal unitPrice, LocalDate orderDate,
                               LocalDate expectedDate, String note) {
    }

    public record OrderStatusCommand(String status, LocalDate tryInDate, String note) {
    }
}
