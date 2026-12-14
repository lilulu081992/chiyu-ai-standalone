package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 咨询会话消息：患者原话、员工回复、系统流转说明都留痕。 */
@Data
@TableName("consult_message")
public class ConsultMessage {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long sessionId;

    /** PATIENT / STAFF / SYSTEM */
    private String senderRole;

    private String content;

    private String createdBy;

    private LocalDateTime createdAt;
}
