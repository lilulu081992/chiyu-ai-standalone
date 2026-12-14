package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 消息发送记录（迁移自「智齿云」sms_history / wechat_notifications / patient_messages）。
 * <p>
 * 记录里保存患者姓名与脱敏手机号快照：患者改号或删除档案后，
 * 历史发送记录仍然能追溯「当时发给了谁」。
 */
@Data
@TableName("message_record")
public class MessageRecord {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long clinicPatientId;

    private String patientName;

    private String phone;

    private String channel;

    private String scene;

    private Long templateId;

    private String title;

    private String content;

    /** PENDING / SENT / FAILED / READ */
    private String status;

    private String remark;

    private String batchNo;

    private LocalDateTime sentAt;

    private LocalDateTime readAt;

    private String createdBy;

    private LocalDateTime createdAt;
}
