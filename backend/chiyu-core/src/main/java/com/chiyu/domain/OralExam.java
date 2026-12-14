package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 口腔专科检查主表。
 * <p>
 * 一次检查 = 一条主记录（日期、健康程度、医生、复查计划）+ 若干逐牙发现。
 * 逐牙发现拆到 {@link OralExamFinding}，按 FDI 牙位结构化存储，
 * 这样才能回答「36 号牙历次检查都记录了什么」。
 */
@Data
@TableName("oral_exam")
public class OralExam {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 门店患者档案 ID */
    private Long clinicPatientId;

    private LocalDate examDate;

    private Long doctorId;

    private String doctorName;

    /** 良好 / 健康 / 一般 / 不佳 */
    private String healthLevel;

    /** 下次复查日期 */
    private LocalDate nextFollowup;

    private String note;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
