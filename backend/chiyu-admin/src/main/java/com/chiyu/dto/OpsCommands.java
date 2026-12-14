package com.chiyu.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** v7 门诊运营增强的请求体；金额与服务端口径一致，服务端一律重算。 */
public final class OpsCommands {

    private OpsCommands() {
    }

    public record ShiftCommand(Long doctorId, String doctorName, LocalDate date, String startTime,
                               String endTime, Integer slotMinutes, String status, String reason) {
    }

    /**
     * 医生档案维护。code 留空时由后端按门店内序号自动生成；
     * scheduleDays 为 ISO 星期几逗号串（1=周一..7=周日），scheduleSlots 为 HH:mm 逗号串。
     */
    public record DoctorCommand(String code, String name, String title, String specialty,
                                String scheduleDays, String scheduleSlots, Integer status) {
    }

    public record AppointmentCommand(Long doctorId, String patientName, String phone,
                                     LocalDate date, String time, String serviceName,
                                     String source, String remark) {
    }

    public record RescheduleCommand(LocalDate date, String time, String reason) {
    }

    public record AppointmentStatusCommand(String status, String reason) {
    }

    /** 手工预约关联门诊档案：前台在今日预约里把电话预约挂到已有患者档案上。 */
    public record LinkPatientCommand(Long clinicPatientId) {
    }

    public record FollowUpCommand(Long clinicPatientId, String projectName, LocalDate dueDate,
                                  String type, String channel, String assignee, String remark) {
    }

    public record CompleteFollowUpCommand(String result, String remark) {
    }

    public record RuleCommand(Long id, String projectKeyword, Integer offsetDays,
                              String channel, String template, Integer status) {
    }

    public record RechargeCommand(BigDecimal amount, String method, String remark) {
    }

    public record BalancePayCommand(Long billId, BigDecimal amount, String remark) {
    }

    public record ItemCommand(Long id, String sku, String name, String category, String spec,
                              String unit, BigDecimal safetyStock, Integer status) {
    }

    public record InboundCommand(Long itemId, String batchNo, BigDecimal quantity,
                                 BigDecimal unitCost, LocalDate expiryDate, String remark) {
    }

    /** doctorId/doctorName：领用医生，写入流水备注便于追溯谁领用了耗材 */
    public record ConsumeCommand(Long itemId, BigDecimal quantity, String remark,
                                 Long doctorId, String doctorName) {
        /** 兼容旧调用：不带医生信息 */
        public ConsumeCommand(Long itemId, BigDecimal quantity, String remark) {
            this(itemId, quantity, remark, null, null);
        }
    }

    public record AdjustCommand(Long batchId, BigDecimal quantity, String remark) {
    }
}
