package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 在线咨询会话（迁移自「智齿云」online_consults + patient_messages + consult_notes 三条链路）。
 * <p>
 * 把「患者留言 → 谁接待 → 回复了什么 → 有没有转成到店」串成一条线：
 * 只有 NEW / CLAIMED 算待办，CONVERTED 必须挂着到店档案，CLOSED 才算真正了结。
 */
@Data
@TableName("consult_session")
public class ConsultSession {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String sessionNo;

    /** 已建档患者，可空（未建档的潜在客户） */
    private Long patientId;

    private String patientName;

    private String phone;

    /** WECHAT / WEB / PHONE / INAPP */
    private String channel;

    /** 小程序 / 公众号 / 朋友圈 / 电话 / 到店 */
    private String source;

    private String intentItem;

    private String content;

    /** NEW / CLAIMED / CONVERTED / CLOSED / INVALID */
    private String status;

    private String assignedTo;

    private LocalDateTime firstReplyAt;

    private Long convertedPatientId;

    private LocalDateTime convertedAt;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
