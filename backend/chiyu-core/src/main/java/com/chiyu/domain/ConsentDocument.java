package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 已签署的知情同意书。
 * <p>
 * 签署时把模板正文快照到 content：后续模板改版不能篡改历史签署内容。
 * 作废只改状态与原因，不物理删除，满足医疗文书留痕要求。
 */
@Data
@TableName("consent_document")
public class ConsentDocument {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long clinicPatientId;

    private Long visitId;

    private Long templateId;

    private String templateName;

    /** 签署时的模板正文快照 */
    private String content;

    /** 签署人：患者本人或家属 */
    private String signer;

    /** ELECTRONIC / PAPER */
    private String signMethod;

    private LocalDateTime signedAt;

    /** SIGNED / VOID */
    private String status;

    private String voidReason;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
