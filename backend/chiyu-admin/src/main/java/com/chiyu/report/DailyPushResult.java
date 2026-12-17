package com.chiyu.report;

import java.time.LocalDateTime;

/**
 * 日报推送的真实送达回执（v50）。
 * <p>
 * status: NO_CHANNEL 未接入公众号 / NOBIND 没有负责人绑定 / NEED_INTERACT 48 小时窗口过期 /
 * OK 至少送达 1 人 / FAIL 全部失败。只有 status=OK 才能对用户说「已送达」。
 */
public record DailyPushResult(String status, boolean delivered, String title, String detail,
                              int followers, int sent, int expired, int failed,
                              String reportText, LocalDateTime pushedAt) {
}
