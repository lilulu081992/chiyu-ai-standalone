package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.AppointmentNoticeLog;
import com.chiyu.domain.ServiceItem;
import com.chiyu.domain.Tenant;
import com.chiyu.notify.AppointmentNotice;
import com.chiyu.notify.Notifier;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.AppointmentNoticeMapper;
import com.chiyu.repository.DoctorMapper;
import com.chiyu.repository.ServiceItemMapper;
import com.chiyu.repository.TenantMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 预约提醒定时任务。
 * <p>
 * 默认每天 09:00 与 18:00 各扫一次：把「次日」与「当日剩余时段」的已确认预约经
 * {@link Notifier} 推送出去。爽约率通常有 10%–20% 靠前台逐个打电话挽回，
 * 这条链路的价值是把「提醒」从人工动作变成系统动作，而 {@code notified} 字段早已备位。
 * <p>
 * <b>幂等设计（这是本类最关键的约束）</b>：
 * <ol>
 *   <li>先往 {@code appointment_notice} 插一条 PENDING 记录，唯一键
 *       {@code (appointment_id, notice_type)} 由数据库保证只有一个人能插入成功；</li>
 *   <li>插入失败 = 已经推过，直接跳过，绝不重复骚扰患者；</li>
 *   <li>推送成功把状态改为 OK，并把 {@code appointment.notified} 置 1；
 *       推送失败则删除占位记录，下一轮还能重试（失败不该永久丢提醒）。</li>
 * </ol>
 * 这样即使多实例同时触发，或一天两次 cron 叠加，患者最多收到一条同类提醒。
 */
@Component
public class ReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReminderScheduler.class);

    private final AppointmentMapper appointmentMapper;
    private final AppointmentNoticeMapper noticeMapper;
    private final TenantMapper tenantMapper;
    private final DoctorMapper doctorMapper;
    private final ServiceItemMapper serviceItemMapper;
    private final Notifier notifier;
    private final boolean enabled;

    public ReminderScheduler(AppointmentMapper appointmentMapper,
                             AppointmentNoticeMapper noticeMapper,
                             TenantMapper tenantMapper,
                             DoctorMapper doctorMapper,
                             ServiceItemMapper serviceItemMapper,
                             Notifier notifier,
                             @Value("${chiyu.reminder.enabled:true}") boolean enabled) {
        this.appointmentMapper = appointmentMapper;
        this.noticeMapper = noticeMapper;
        this.tenantMapper = tenantMapper;
        this.doctorMapper = doctorMapper;
        this.serviceItemMapper = serviceItemMapper;
        this.notifier = notifier;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${chiyu.reminder.cron:0 0 9,18 * * ?}")
    public void scheduledRun() {
        if (!enabled) {
            return;
        }
        try {
            Map<String, Object> result = run(LocalDate.now(), LocalTime.now());
            log.info("预约提醒完成：{}", result);
        } catch (RuntimeException e) {
            // 定时任务异常不能影响进程，只留日志；下一次 cron 会继续补
            log.error("预约提醒执行异常：{}", e.getMessage(), e);
        }
    }

    /**
     * 执行一次提醒扫描（测试直接调这个方法，不依赖时钟触发）。
     *
     * @param today 业务「今天」，用于判断次日/当日
     * @param now   当前时刻，用于跳过当日已过时段的预约
     */
    public Map<String, Object> run(LocalDate today, LocalTime now) {
        LocalDate tomorrow = today.plusDays(1);
        // 无租户上下文：租户插件对 appointment 不做过滤，因此这里一次能扫到全部门店，
        // 每条记录自带 tenant_id，后续按记录的门店取店名，不会串店。
        List<Appointment> candidates = appointmentMapper.selectList(new LambdaQueryWrapper<Appointment>()
                .in(Appointment::getAppointDate, List.of(today, tomorrow))
                .eq(Appointment::getStatus, "CONFIRMED")
                .eq(Appointment::getNotified, 0)
                .orderByAsc(Appointment::getAppointDate)
                .orderByAsc(Appointment::getAppointTime));

        int sent = 0, skipped = 0, failed = 0, expired = 0;
        for (Appointment appointment : candidates) {
            boolean isTomorrow = tomorrow.equals(appointment.getAppointDate());
            if (!isTomorrow && appointment.getAppointTime() != null) {
                LocalTime slot = parseTime(appointment.getAppointTime());
                if (slot != null && !slot.isAfter(now)) {
                    // 当日已过时段不必再提醒：推了患者也来不及，只会造成困扰
                    expired++;
                    continue;
                }
            }
            String type = isTomorrow
                    ? AppointmentNoticeLog.TYPE_DAY_BEFORE : AppointmentNoticeLog.TYPE_SAME_DAY;
            AppointmentNoticeLog row = reserve(appointment, type, today);
            if (row == null) {
                skipped++;
                continue;
            }
            try {
                notifier.notifyAppointment(noticeOf(appointment));
                row.setStatus("OK");
                row.setDetail("已推送");
                noticeMapper.updateById(row);
                markNotified(appointment);
                sent++;
            } catch (RuntimeException e) {
                // 失败就放开占位，让下一轮 cron 重试；否则一次通道抖动会永久丢掉这条提醒
                noticeMapper.deleteById(row.getId());
                failed++;
                log.warn("预约提醒推送失败，预约 {}：{}", appointment.getId(), e.getMessage());
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("date", today.toString());
        result.put("candidates", candidates.size());
        result.put("sent", sent);
        result.put("skipped", skipped);
        result.put("failed", failed);
        result.put("expired", expired);
        return result;
    }

    /** 占位：唯一键冲突说明已经推过，返回 null */
    private AppointmentNoticeLog reserve(Appointment appointment, String type, LocalDate today) {
        AppointmentNoticeLog row = new AppointmentNoticeLog();
        row.setTenantId(appointment.getTenantId());
        row.setAppointmentId(appointment.getId());
        row.setNoticeType(type);
        row.setNoticeDate(today);
        row.setChannel("DEFAULT");
        row.setStatus("PENDING");
        row.setCreatedAt(LocalDateTime.now());
        try {
            noticeMapper.insert(row);
            return row;
        } catch (DuplicateKeyException e) {
            return null;
        }
    }

    private void markNotified(Appointment appointment) {
        Appointment update = new Appointment();
        update.setId(appointment.getId());
        update.setNotified(1);
        update.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(update);
        appointment.setNotified(1);
    }

    private AppointmentNotice noticeOf(Appointment appointment) {
        Tenant store = appointment.getTenantId() == null ? null
                : tenantMapper.selectById(appointment.getTenantId());
        String doctorName = null;
        if (appointment.getDoctorId() != null) {
            var doctor = doctorMapper.selectById(appointment.getDoctorId());
            doctorName = doctor == null ? null : doctor.getName();
        }
        String itemName = appointment.getServiceName();
        if (appointment.getServiceItemId() != null) {
            ServiceItem item = serviceItemMapper.selectById(appointment.getServiceItemId());
            if (item != null) {
                itemName = item.getName();
            }
        }
        return new AppointmentNotice(store == null ? "门店" : store.getName(),
                appointment.getPatientName(), appointment.getPatientPhoneMasked(),
                itemName, doctorName, appointment.getAppointDate(), appointment.getAppointTime());
    }

    private LocalTime parseTime(String raw) {
        try {
            return LocalTime.parse(raw);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
