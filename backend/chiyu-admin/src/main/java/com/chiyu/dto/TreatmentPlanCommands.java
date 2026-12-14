package com.chiyu.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 治疗计划的写入命令。
 * <p>
 * 与 ClinicCommands 同一约定：金额一律 BigDecimal；阶段序号、项目金额、方案总价
 * 和已收金额都不采信前端汇总，全部由服务端按顺序重算。
 */
public final class TreatmentPlanCommands {

    private TreatmentPlanCommands() {
    }

    public record ItemCommand(
            String itemName,
            String toothCode,
            BigDecimal quantity,
            BigDecimal unitPrice,
            String remark) {
    }

    public record StageCommand(
            String name,
            LocalDate plannedDate,
            String remark,
            List<ItemCommand> items) {
    }

    public record PaymentCommand(
            String name,
            LocalDate dueDate,
            BigDecimal amount,
            String remark) {
    }

    public record PlanCommand(
            Long clinicPatientId,
            String title,
            String diagnosis,
            Long doctorId,
            String doctorName,
            LocalDate startDate,
            LocalDate endDate,
            String remark,
            List<StageCommand> stages,
            List<PaymentCommand> payments) {
    }

    public record StatusCommand(String status) {
    }

    /** 分期核销到真实收费单；billId 必填，防止「计划说收了但账上没有」。 */
    public record BillLinkCommand(Long billId) {
    }

    public record WaiveCommand(String reason) {
    }
}
