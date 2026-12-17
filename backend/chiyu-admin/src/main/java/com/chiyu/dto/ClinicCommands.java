package com.chiyu.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 门诊诊疗模块的写入命令。
 * <p>
 * 用 record 而不是 Map：字段拼错在编译期就能发现；金额一律 BigDecimal，
 * 由 Service 重算并校验，前端传来的汇总金额一律不采信。
 */
public final class ClinicCommands {

    private ClinicCommands() {
    }

    public record PatientCommand(
            Long patientId,
            String name,
            String phone,
            String sex,
            LocalDate birthday,
            String idCard,
            String address,
            String allergyHistory,
            String medicationHistory,
            String pastHistory,
            String source,
            String referrer,
            String tags,
            String patientGroup,
            String remark) {
    }

    public record TagCommand(String name, String color, Integer sortNo) {
    }

    public record VisitCommand(
            Long clinicPatientId,
            Long appointmentId,
            LocalDate visitDate,
            Long doctorId,
            String doctorName,
            String room,
            String remark) {
    }

    public record VisitStatusCommand(String status) {
    }

    /** 撤销到诊（R6-P0-1）：原因必填，仅管理员可操作 */
    public record UndoCheckInCommand(String reason) {
    }

    /**
     * 病历划价项。{@code chargeItemId} 指向价目表，名称与单价以服务端价目为准，
     * 前端传的 itemName / unitPrice 仅在未引用价目（手工项）时使用。
     */
    public record RecordItemCommand(
            Long chargeItemId,
            Long serviceItemId,
            String itemName,
            BigDecimal quantity,
            BigDecimal unitPrice,
            String remark) {

        /** 兼容未引用价目的旧调用 */
        public RecordItemCommand(Long serviceItemId, String itemName, BigDecimal quantity,
                                 BigDecimal unitPrice, String remark) {
            this(null, serviceItemId, itemName, quantity, unitPrice, remark);
        }
    }

    public record RecordCommand(
            Long clinicPatientId,
            Long visitId,
            LocalDate visitDate,
            Long doctorId,
            String doctorName,
            String chiefComplaint,
            String presentIllness,
            String oralExam,
            String diagnosis,
            String treatment,
            String advice,
            List<RecordItemCommand> items,
            List<RecordToothCommand> teeth) {

        /** 兼容旧调用（不含牙位）：牙位为空表示本次未标记患牙。 */
        public RecordCommand(Long clinicPatientId, Long visitId, LocalDate visitDate, Long doctorId,
                             String doctorName, String chiefComplaint, String presentIllness, String oralExam,
                             String diagnosis, String treatment, String advice, List<RecordItemCommand> items) {
            this(clinicPatientId, visitId, visitDate, doctorId, doctorName, chiefComplaint, presentIllness,
                    oralExam, diagnosis, treatment, advice, items, null);
        }
    }

    /** FDI 牙位：36 号牙（左下第一磨牙）这种编码，状况可为空（仅标记患牙位置）。 */
    public record RecordToothCommand(
            String toothCode,
            String toothCondition,
            String note) {
    }

    /**
     * 收费明细。{@code chargeItemId} 指向价目表时，名称、单价、单位、医保类别
     * 全部由服务端按价目快照写入，前端传的 unitPrice 被忽略；
     * 为空表示手工项，落库标记 manual=1。
     */
    public record BillItemCommand(
            Long chargeItemId,
            String itemName,
            BigDecimal quantity,
            BigDecimal unitPrice) {

        /** 兼容未引用价目的旧调用 */
        public BillItemCommand(String itemName, BigDecimal quantity, BigDecimal unitPrice) {
            this(null, itemName, quantity, unitPrice);
        }
    }

    /** 手工开单；recordId 为空表示与病历无关 */
    public record BillCommand(
            Long clinicPatientId,
            Long recordId,
            BigDecimal discountAmount,
            String remark,
            List<BillItemCommand> items,
            String couponCode,
            Integer pointsUsed) {
        /** 兼容内部旧调用；couponCode 为空表示不使用代金券。 */
        public BillCommand(Long clinicPatientId, Long recordId, BigDecimal discountAmount,
                           String remark, List<BillItemCommand> items) {
            this(clinicPatientId, recordId, discountAmount, remark, items, null, null);
        }

        /** 兼容只使用代金券的旧调用；pointsUsed 为空表示不使用积分。 */
        public BillCommand(Long clinicPatientId, Long recordId, BigDecimal discountAmount,
                           String remark, List<BillItemCommand> items, String couponCode) {
            this(clinicPatientId, recordId, discountAmount, remark, items, couponCode, null);
        }
    }

    public record PayCommand(
            BigDecimal amount,
            String method,
            String tradeNo,
            String remark) {
    }

    public record RefundCommand(
            BigDecimal amount,
            String method,
            String remark) {
    }

    // ---- v22 口腔专科增强 ----

    /** 口腔检查写入命令：一条检查内允许 0..N 条逐牙发现。 */
    public record OralExamCommand(
            LocalDate examDate,
            Long doctorId,
            String doctorName,
            String healthLevel,
            LocalDate nextFollowup,
            String note,
            List<OralExamFindingCommand> findings) {
    }

    public record OralExamFindingCommand(
            String toothCode,
            String symptom,
            String severity,
            String suggestTime,
            String note,
            Integer pocketDepth,
            Integer mobility,
            Integer bleeding,
            Integer attachmentLoss,
            Integer furcation) {

        /** 兼容 v40 及以前：不带牙周指标 */
        public OralExamFindingCommand(String toothCode, String symptom, String severity,
                                      String suggestTime, String note) {
            this(toothCode, symptom, severity, suggestTime, note, null, null, null, null, null);
        }
    }

    /** 新建知情同意书模板；内置模板不通过此命令创建。 */
    public record ConsentTemplateCommand(
            String name,
            String category,
            String content,
            Integer sortNo) {
    }

    /** 签署：模板正文在服务端快照，客户端不能篡改内容；signatureUrl 存签名图片地址。 */
    public record ConsentSignCommand(
            Long templateId,
            Long clinicPatientId,
            Long visitId,
            String signer,
            String signMethod,
            String signatureUrl,
            String remark,
            /** R8-E10：签署时带入文书的信息，自动回填模板里的空白 */
            String diagnosis,
            String teeth,
            String doctorName) {

        /** 兼容旧调用（不带入诊断 / 牙位 / 医师） */
        public ConsentSignCommand(Long templateId, Long clinicPatientId, Long visitId, String signer,
                                  String signMethod, String signatureUrl, String remark) {
            this(templateId, clinicPatientId, visitId, signer, signMethod, signatureUrl, remark, null, null, null);
        }
    }

    public record ConsentVoidCommand(String reason) {
    }
}
