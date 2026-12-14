package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 预约提醒流水（幂等凭据）。
 * <p>
 * 与 {@code appointment.notified} 的分工必须分清，二者不能互相替代：
 * <ul>
 *   <li>{@code notified}：这张预约<b>有没有成功通知过前台</b>，是服务交付凭据；</li>
 *   <li>本表：<b>哪一类提醒、哪一天推过</b>，是定时任务的幂等流水。</li>
 * </ul>
 * (appointment_id, notice_type) 唯一，定时任务重复执行（或双实例同时触发）
 * 也只会有一条记录，从机制上避免重复骚扰患者。
 */
@Data
@TableName("appointment_notice")
public class AppointmentNoticeLog {

    /** 次日提醒：今天推明天的预约 */
    public static final String TYPE_DAY_BEFORE = "DAY_BEFORE";
    /** 当日提醒：早上推当天下午/晚上的预约 */
    public static final String TYPE_SAME_DAY = "SAME_DAY";

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long appointmentId;

    /** DAY_BEFORE / SAME_DAY */
    private String noticeType;

    private LocalDate noticeDate;

    /** 通道快照，如 CONSOLE / WXMP */
    private String channel;

    /** OK / FAIL / SKIP */
    private String status;

    private String detail;

    private LocalDateTime createdAt;
}
