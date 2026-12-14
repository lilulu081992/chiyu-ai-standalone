package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 影像检查单（迁移自「智齿云」medical_images）。
 * <p>
 * 一张片子 = 一条检查单，文件本身仍落在 {@code record_attachment}（统一走对象存储与鉴权取流），
 * 这里只承载「类型、拍摄日期、部位、设备、是否已出报告」这些业务属性。
 */
@Data
@TableName("imaging_study")
public class ImagingStudy {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 门店患者档案 ID */
    private Long clinicPatientId;

    /** 关联电子病历，可空 */
    private Long recordId;

    /** 片子文件（record_attachment） */
    private Long attachmentId;

    /** PANORAMIC / CEPH / INTRAORAL / PERIAPICAL / CBCT / OTHER */
    private String imageType;

    private LocalDate shotDate;

    private String bodyPart;

    private String device;

    private String remark;

    /** WAITING 待出报告 / REPORTED 已出报告 */
    private String status;

    private Integer deleted;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
