package com.chiyu.notify;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 日报推送流水。
 * <p>
 * 唯一键 (tenant_id, report_date, channel) 是幂等闸门：定时任务重启、手动重复点「推送」，
 * 都不会让负责人同一天收到两条一样的日报。
 */
@Data
@TableName("report_push_log")
public class ReportPushLog {

    @TableId
    private Long id;

    private Long tenantId;

    private LocalDate reportDate;

    /** WXMP 公众号 / SMS 短信 / CONSOLE 仅日志 */
    private String channel;

    /**
     * OK 已送达 / NEED_INTERACT 需负责人先与公众号互动 / FAIL 发送失败 / NOBIND 无人绑定。
     * 只有 OK 才算"今天这条已经发过了"，NEED_INTERACT 允许晚上窗口恢复后补推。
     */
    private String status;

    private String detail;

    private LocalDateTime createdAt;
}
