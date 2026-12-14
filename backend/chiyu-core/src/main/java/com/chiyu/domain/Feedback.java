package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商户使用反馈。
 * <p>
 * 商户在后台提交问题或建议，平台运营查看后回复。反馈按门店隔离，
 * 商户只能看到自己门店提交的内容；平台侧可跨门店查看全部。
 * <p>
 * {@code tenantId} 在提交时写入，之后按租户插件自动过滤；平台查询时
 * 不带门店上下文，因此能看到全部。
 */
@Data
@TableName("feedback")
public class Feedback {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 提交人账号 ID */
    private Long userId;

    /** 提交人展示名，冗余存储：账号改名后历史反馈仍可读 */
    private String userName;

    /** 类型：功能建议 / 使用问题 / 数据错误 / 其他 */
    private String category;

    private String content;

    /** 可选联系方式，方便运营追问 */
    private String contact;

    /** PENDING 待处理 / REPLIED 已回复 */
    private String status;

    private String reply;

    private String repliedBy;

    private LocalDateTime repliedAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
