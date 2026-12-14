package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 电子病历。
 * <p>
 * DRAFT 可改；FINAL 定稿后锁定（医疗文书不留无痕修改）；作废走 VOID 而不是物理删除。
 * 定稿时可由 BillingService 依据处置明细生成收费单，形成「病历 → 划价 → 收费」闭环。
 */
@Data
@TableName("medical_record")
public class MedicalRecord {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long clinicPatientId;

    private Long visitId;

    private String recordNo;

    private LocalDate visitDate;

    private Long doctorId;

    private String doctorName;

    private String chiefComplaint;

    private String presentIllness;

    private String oralExam;

    private String diagnosis;

    private String treatment;

    private String advice;

    /** 涉及牙位（FDI，逗号分隔）。由 medical_record_tooth 子表派生，仅用于列表展示。 */
    private String toothPositions;

    /** DRAFT / FINAL / VOID */
    private String status;

    private LocalDateTime finalizedAt;

    private String finalizedBy;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
