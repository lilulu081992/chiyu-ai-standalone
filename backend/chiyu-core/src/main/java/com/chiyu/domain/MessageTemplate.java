package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 消息模板（迁移自「智齿云」短信/微信模板）。
 * <p>
 * 按「场景 + 渠道」唯一：同一个预约提醒，短信与微信文案可以不同，
 * 但同一场景同一渠道只保留一份，避免发的时候不知道用哪条。
 */
@Data
@TableName("message_template")
public class MessageTemplate {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** APPOINT_REMIND / RECALL / PAYMENT / BIRTHDAY / FOLLOWUP / CUSTOM */
    private String scene;

    /** SMS / WECHAT / INAPP */
    private String channel;

    private String title;

    /** 支持 {patient} {date} {time} 变量 */
    private String content;

    private Integer builtin;

    private Integer status;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
