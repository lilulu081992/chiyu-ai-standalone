package com.chiyu.notify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 通知的空实现（Stub）：写日志。
 * <p>
 * 接短信/企微时替换此实现，{@code ApplicationService} 不用改。
 * 注意：正式环境必须换成真实通道，否则前台收不到预约，{@code notified} 恒为 0。
 */
public class ConsoleNotifier implements Notifier {

    private static final Logger log = LoggerFactory.getLogger(ConsoleNotifier.class);

    @Override
    public void notifyAppointment(AppointmentNotice notice) {
        log.info("[NOTIFY-预约] {}", notice.toMessage());
    }

    @Override
    public void notifyDailyReport(DailyReport report) {
        log.info("[NOTIFY-日报]\n{}", report.toText());
    }

    @Override
    public void alert(String level, String message) {
        if ("CRITICAL".equalsIgnoreCase(level)) {
            log.error("[ALERT-{}] {}", level, message);
        } else {
            log.warn("[ALERT-{}] {}", level, message);
        }
    }
}
