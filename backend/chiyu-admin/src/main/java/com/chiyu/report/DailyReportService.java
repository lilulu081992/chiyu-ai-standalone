package com.chiyu.report;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.catalog.CatalogService;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.CallSession;
import com.chiyu.domain.Tenant;
import com.chiyu.notify.DailyReport;
import com.chiyu.notify.Notifier;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.CallSessionMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 每日日报。
 * <p>
 * 为什么日报是 P1 里优先级最高的一项：门店老板无法从后台看数据，
 * 他只会在微信里收到一条消息。这条消息的质量直接决定续费。
 */
@Service
public class DailyReportService {

    private final CallSessionMapper callSessionMapper;
    private final AppointmentMapper appointmentMapper;
    private final CatalogService catalogService;
    private final Notifier notifier;

    public DailyReportService(CallSessionMapper callSessionMapper,
                              AppointmentMapper appointmentMapper,
                              CatalogService catalogService,
                              Notifier notifier) {
        this.callSessionMapper = callSessionMapper;
        this.appointmentMapper = appointmentMapper;
        this.catalogService = catalogService;
        this.notifier = notifier;
    }

    /** 生成指定日期的日报（默认今天） */
    public DailyReport build(LocalDate date) {
        Tenant store = catalogService.currentStore();
        LocalDateTime from = date.atStartOfDay();
        LocalDateTime to = date.plusDays(1).atStartOfDay();

        List<CallSession> sessions = callSessionMapper.selectList(
                new LambdaQueryWrapper<CallSession>()
                        .ge(CallSession::getStartTime, from)
                        .lt(CallSession::getStartTime, to));

        int total = sessions.size();
        int aiHandled = (int) sessions.stream()
                .filter(s -> !isTransferred(s))
                .count();
        int transfers = (int) sessions.stream().filter(this::isTransferred).count();
        int fallback = (int) sessions.stream()
                .filter(s -> s.getFallbackLevel() != null && !"L1".equals(s.getFallbackLevel()))
                .count();

        // 统计"今天约上的"，不是"约在今天就诊的"——老板关心的是今天的转化
        List<Appointment> appts = appointmentMapper.selectList(
                new LambdaQueryWrapper<Appointment>()
                        .ge(Appointment::getCreatedAt, from)
                        .lt(Appointment::getCreatedAt, to)
                        .eq(Appointment::getStatus, "CONFIRMED"));
        int appointments = appts.size();

        // 无预约成功的 BOOK 意图通话：最值得老板关注的一类，说明号源或话术有问题
        List<String> highlights = new ArrayList<>();
        if (total > 0 && appointments == 0) {
            highlights.add("今日有 " + total + " 通来电但 0 个预约成功，建议核对号源与话术");
        }
        if (fallback > 0) {
            highlights.add("发生 " + fallback + " 次降级，请检查语音服务状态");
        }
        if (transfers > 0) {
            highlights.add(transfers + " 通转人工，需前台跟进");
        }
        long unnotified = appts.stream().filter(a -> a.getNotified() == null || a.getNotified() == 0).count();
        if (unnotified > 0) {
            highlights.add(unnotified + " 个预约未能成功推送前台，请手动补推");
        }

        return new DailyReport(
                store.getId(),
                store.getName(),
                date.toString(),
                total, aiHandled, appointments, transfers, fallback, highlights);
    }

    /** 生成并推送 */
    public DailyReport send(LocalDate date) {
        DailyReport report = build(date);
        notifier.notifyDailyReport(report);
        return report;
    }

    private boolean isTransferred(CallSession s) {
        return "TRANSFERRED".equals(s.getStatus()) || s.getTransferReason() != null;
    }
}
