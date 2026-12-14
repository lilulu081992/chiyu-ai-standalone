package com.chiyu.notify;

/**
 * 通知通道抽象。
 * <p>
 * v2 没有 HIS 回写，预约成功与否全靠"前台有没有真的收到"来证明。
 * 所以通知不是辅助功能，是服务交付的最后一环，也是 {@code appointment.notified} 的来源。
 */
public interface Notifier {

    /** 预约成功通知前台 */
    void notifyAppointment(AppointmentNotice notice);

    /** 每日日报，推给门店负责人 */
    void notifyDailyReport(DailyReport report);

    /**
     * 告警，发给你自己（运营者）。
     * L3 熔断必须立刻知道，否则客户电话断了你还不知道。
     */
    void alert(String level, String message);
}
