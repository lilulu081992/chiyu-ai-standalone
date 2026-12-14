package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 回访任务。
 * <p>sourceKey 是幂等键：同一就诊 + 同一规则只会生成一条，重复点击"生成回访"不会刷屏。
 */
@Data
@TableName("follow_up_task")
public class FollowUpTask {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;
    private Long clinicPatientId;
    private String patientName;
    private String phoneMasked;
    private Long visitId;
    private String projectName;
    private LocalDate dueDate;
    /** POSTOP / RECALL / PROJECT */
    private String type;
    /** PHONE / AI_CALL / WECHAT */
    private String channel;
    private String assignee;
    /** PENDING / DONE / CANCELLED */
    private String status;
    private String result;
    private String remark;
    private LocalDateTime completedAt;
    private String sourceKey;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
