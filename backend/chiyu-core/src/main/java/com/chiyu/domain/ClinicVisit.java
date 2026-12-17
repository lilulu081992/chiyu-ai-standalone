package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 就诊 / 候诊队列。
 * <p>
 * 「今日工作」的核心数据源：前台登记到诊 → 医生接诊 → 完成，状态机由
 * WorkbenchService 统一校验，避免直接 update 把 DONE 改回 WAITING。
 */
@Data
@TableName("clinic_visit")
public class ClinicVisit {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long clinicPatientId;

    private Long appointmentId;

    private LocalDate visitDate;

    private Long doctorId;

    private String doctorName;

    private String room;

    /** 分诊号，同店同日递增；为空表示尚未入队（v43 之前的存量记录） */
    private Integer queueNo;

    /** NORMAL / URGENT / VIP，叫号时优先级高于号码大小 */
    private String priority;

    /** 最近一次叫号时间 */
    private LocalDateTime calledAt;

    private String calledBy;

    /** 过号次数；重呼成功后保留，用于识别反复错过的患者 */
    private Integer skipCount;

    /** WAITING / CALLED / IN_TREATMENT / SKIPPED / DONE / CANCELLED */
    private String status;

    private LocalDateTime checkInAt;

    private LocalDateTime startAt;

    private LocalDateTime endAt;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
