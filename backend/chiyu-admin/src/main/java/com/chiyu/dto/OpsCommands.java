package com.chiyu.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** v7 门诊运营增强的请求体；金额与服务端口径一致，服务端一律重算。 */
public final class OpsCommands {

    private OpsCommands() {
    }

    public record ShiftCommand(Long doctorId, String doctorName, LocalDate date, String startTime,
                               String endTime, Integer slotMinutes, String status, String reason,
                               Long chairId) {
        /** 兼容 v40：不传椅位时按「未指定」处理 */
        public ShiftCommand(Long doctorId, String doctorName, LocalDate date, String startTime,
                            String endTime, Integer slotMinutes, String status, String reason) {
            this(doctorId, doctorName, date, startTime, endTime, slotMinutes, status, reason, null);
        }
    }

    /**
     * 医生档案维护。code 留空时由后端按门店内序号自动生成；
     * scheduleDays 为 ISO 星期几逗号串（1=周一..7=周日），scheduleSlots 为 HH:mm 逗号串。
     */
    public record DoctorCommand(String code, String name, String title, String specialty,
                                String scheduleDays, String scheduleSlots, Integer status) {
    }

    /**
     * 手工预约。
     * <p>
     * v41 增 {@code visitType / estMinutes / chairId}：初诊复诊标记用于初诊转化率，
     * 预计时长与椅位用于按椅位排程。三者都可空，未传时行为与 v40 完全一致
     * （{@code visit_type} 库默认 FIRST）。
     */
    public record AppointmentCommand(Long doctorId, String patientName, String phone,
                                     @com.fasterxml.jackson.databind.annotation.JsonDeserialize(
                                             using = com.chiyu.common.StrictLocalDateDeserializer.class)
                                     LocalDate date, String time, String serviceName,
                                     String source, String remark,
                                     String visitType, Integer estMinutes, Long chairId,
                                     String idempotencyKey) {
        /** 兼容 v40：不传新字段 */
        public AppointmentCommand(Long doctorId, String patientName, String phone,
                                  LocalDate date, String time, String serviceName,
                                  String source, String remark) {
            this(doctorId, patientName, phone, date, time, serviceName, source, remark, null, null, null, null);
        }

        /** 兼容 v41：不传幂等键 */
        public AppointmentCommand(Long doctorId, String patientName, String phone,
                                  LocalDate date, String time, String serviceName,
                                  String source, String remark,
                                  String visitType, Integer estMinutes, Long chairId) {
            this(doctorId, patientName, phone, date, time, serviceName, source, remark,
                    visitType, estMinutes, chairId, null);
        }
    }

    public record RescheduleCommand(
            @com.fasterxml.jackson.databind.annotation.JsonDeserialize(
                    using = com.chiyu.common.StrictLocalDateDeserializer.class)
            LocalDate date, String time, String reason) {
    }

    public record AppointmentStatusCommand(String status, String reason) {
    }

    /**
     * 预约就诊属性（v41）：初诊/复诊标记、预计时长、椅位。
     * 到诊时前台常需要把电话预约标记为复诊，或临时改椅位，因此单独开放一个轻量接口，
     * 不复用创建接口（避免因改属性而重跑号源校验与幂等键）。
     */
    public record VisitProfileCommand(String visitType, Integer estMinutes, Long chairId) {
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

    // ---- v41 椅位与排班模板 ----

    /**
     * 椅位维护。{@code code} 门店内唯一，{@code status=0} 为停用而非删除——
     * 历史排班与预约仍需解析出椅位名称。
     */
    public record ChairCommand(String code, String name, String room, Integer status, Integer sortNo) {
        /** 兼容只提交编号的极简调用 */
        public ChairCommand(String code) {
            this(code, null, null, null, null);
        }
    }

    /**
     * 排班模板。weekday 为 ISO 星期（1=周一..7=周日），与医生档案的出诊日口径一致。
     * 同一医生同一星期同一开始时间视为同一条模板，保存即更新。
     */
    public record ShiftTemplateCommand(Long id, Long doctorId, String doctorName, Integer weekday,
                                       String startTime, String endTime, Integer slotMinutes,
                                       Long chairId, String status, java.time.LocalDate effectiveFrom,
                                       java.time.LocalDate effectiveTo, String remark) {
    }
}
