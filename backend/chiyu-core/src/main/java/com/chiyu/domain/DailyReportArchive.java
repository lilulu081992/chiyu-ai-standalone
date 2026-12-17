package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 日报推送历史归档（R6-P0-3）。
 * <p>
 * 每次推送留存「系统生成原文」与「最终发送文本」两个版本，支持推送前预览编辑、
 * 推送后按日期回看历史，避免"发出去的内容和系统里看到的不一样"无从追溯。
 */
@Data
@TableName("daily_report_archive")
public class DailyReportArchive {

    @TableId
    private Long id;

    private Long tenantId;

    private LocalDate reportDate;

    /** 系统聚合生成原文 */
    private String builtText;

    /** 最终发送文本（未编辑时与 builtText 相同） */
    private String finalText;

    /** 1 = 运营编辑后发送，0 = 原文发送 */
    private Integer edited;

    private String pushStatus;

    private String pushDetail;

    private LocalDateTime pushedAt;

    private LocalDateTime createdAt;
}
