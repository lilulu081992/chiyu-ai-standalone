package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 回访生成规则：治疗项目关键字命中后，按就诊后 N 天生成任务。 */
@Data
@TableName("follow_up_rule")
public class FollowUpRule {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;
    private String projectKeyword;
    private Integer offsetDays;
    /** PHONE / AI_CALL / WECHAT */
    private String channel;
    private String template;
    private Integer status;
    private LocalDateTime createdAt;
}
