package com.chiyu.notify;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.repository.ReportPushLogMapper;
import com.chiyu.repository.WxMpFollowerMapper;
import com.chiyu.wxmp.WxMpClient;
import com.chiyu.wxmp.WxMpFollower;
import com.chiyu.wxmp.WxMpProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 公众号日报通道。
 * <p>
 * 只接管「每日日报」一件事，预约通知与告警仍交给原来的实现（默认 {@link ConsoleNotifier}）。
 * 这样即使公众号没配好、或者某天窗口过期，门店的预约通知也不会被连累。
 * <p>
 * 关于「能不能真送达」——这里如实写清楚，避免运营以为配了就每天必达：
 * <ul>
 *   <li>订阅号没有模板消息，只能用<b>客服消息</b>主动推；</li>
 *   <li>客服消息只在负责人最近 48 小时内与公众号互动过时可用；</li>
 *   <li>过了窗口不是故障，而是「等他下次发一句话再补推」，所以记为 NEED_INTERACT 而非 FAIL；</li>
 *   <li>真正的保底通道是「负责人发关键词 / 点菜单 → 被动回复」，那条路不受任何额度限制。</li>
 * </ul>
 */
public class WxMpNotifier implements Notifier {

    private static final Logger log = LoggerFactory.getLogger(WxMpNotifier.class);

    public static final String CHANNEL = "WXMP";

    private final Notifier fallback;
    private final WxMpProperties props;
    private final WxMpClient client;
    private final WxMpFollowerMapper followerMapper;
    private final ReportPushLogMapper pushLogMapper;

    public WxMpNotifier(Notifier fallback,
                        WxMpProperties props,
                        WxMpClient client,
                        WxMpFollowerMapper followerMapper,
                        ReportPushLogMapper pushLogMapper) {
        this.fallback = fallback;
        this.props = props;
        this.client = client;
        this.followerMapper = followerMapper;
        this.pushLogMapper = pushLogMapper;
    }

    @Override
    public void notifyAppointment(AppointmentNotice notice) {
        fallback.notifyAppointment(notice);
    }

    @Override
    public void alert(String level, String message) {
        fallback.alert(level, message);
    }

    @Override
    public void notifyDailyReport(DailyReport report) {
        deliver(report);
    }

    /**
     * 推送日报并返回真实送达结果。页面必须据此显示「已送达 / 无接收人 / 未接入」，
     * 不允许把"写了日志"当成"已推送"。
     */
    public PushOutcome deliver(DailyReport report) {
        return deliver(report, report == null ? null : report.toText());
    }

    /**
     * 推送日报（可指定最终发送文本）：运营在预览里编辑过的内容按编辑后文本发送，
     * 归档由调用方负责，这里只保证推送内容与回执一致。
     */
    public PushOutcome deliver(DailyReport report, String textOverride) {
        // 日志永远留一份：出了"负责人说没收到"的争议，先看日志时间点
        fallback.notifyDailyReport(report);
        if (!props.isEnabled() || !props.configured() || report.tenantId() == null) {
            return new PushOutcome("NO_CHANNEL", "未接入公众号，仅生成服务器日志", 0, 0, 0, 0);
        }
        PushOutcome outcome = push(report, textOverride);
        log.info("[WXMP-日报] 门店 {} {} 推送结果 {}：{}",
                report.tenantId(), report.date(), outcome.status(), outcome.detail());
        return outcome;
    }

    /**
     * 主动推一条日报给该门店所有已绑定的负责人。
     * <p>
     * 多个人绑同一门店是允许的（店长 + 老板），逐个发；只要有一个送达就算 OK。
     */
    public PushOutcome push(DailyReport report) {
        return push(report, report.toText());
    }

    public PushOutcome push(DailyReport report, String textOverride) {
        Long tenantId = report.tenantId();
        List<WxMpFollower> followers = followerMapper.selectList(
                new LambdaQueryWrapper<WxMpFollower>()
                        .eq(WxMpFollower::getTenantId, tenantId)
                        .eq(WxMpFollower::getSubscribed, 1));

        if (followers.isEmpty()) {
            save(tenantId, java.time.LocalDate.parse(report.date()), "NOBIND", "该门店还没有负责人绑定公众号");
            return new PushOutcome("NOBIND", "该门店还没有负责人绑定公众号", 0, 0, 0, 0);
        }

        String text = textOverride != null && !textOverride.isBlank() ? textOverride : report.toText();
        LocalDateTime windowFrom = LocalDateTime.now().minusSeconds(props.getInteractWindowSeconds());
        int sent = 0;
        int expired = 0;
        int failed = 0;
        String lastError = null;

        for (WxMpFollower f : followers) {
            // 先按本地记录判断窗口，省一次注定失败的调用；真正是否过期仍以微信返回为准
            LocalDateTime last = f.getLastInteractAt();
            if (last == null || last.isBefore(windowFrom)) {
                expired++;
                continue;
            }
            try {
                client.sendCustomText(f.getOpenid(), text);
                sent++;
            } catch (WxMpClient.WxWindowExpiredException e) {
                expired++;
            } catch (RuntimeException e) {
                failed++;
                lastError = e.getMessage();
                log.warn("[WXMP-日报] 向 {} 推送失败：{}", mask(f.getOpenid()), e.getMessage());
            }
        }

        String detail = "共 " + followers.size() + " 人，送达 " + sent
                + "，窗口过期 " + expired + "，失败 " + failed
                + (lastError == null ? "" : "（" + lastError + "）");
        String status;
        if (sent > 0) {
            status = "OK";
        } else if (expired > 0) {
            status = "NEED_INTERACT";
            detail = detail + "；请让负责人在公众号里发一句话或点「今日日报」，之后 48 小时内可正常推送";
        } else {
            status = "FAIL";
        }
        save(tenantId, java.time.LocalDate.parse(report.date()), status, detail);
        return new PushOutcome(status, detail, followers.size(), sent, expired, failed);
    }

    /** 是否今天已经成功送达过（避免定时任务与手动推送重复骚扰） */
    public boolean deliveredToday(Long tenantId, java.time.LocalDate date) {
        ReportPushLog existing = pushLogMapper.selectOne(
                new LambdaQueryWrapper<ReportPushLog>()
                        .eq(ReportPushLog::getTenantId, tenantId)
                        .eq(ReportPushLog::getReportDate, date)
                        .eq(ReportPushLog::getChannel, CHANNEL));
        return existing != null && "OK".equals(existing.getStatus());
    }

    private void save(Long tenantId, java.time.LocalDate date, String status, String detail) {
        try {
            ReportPushLog existing = pushLogMapper.selectOne(
                    new LambdaQueryWrapper<ReportPushLog>()
                            .eq(ReportPushLog::getTenantId, tenantId)
                            .eq(ReportPushLog::getReportDate, date)
                            .eq(ReportPushLog::getChannel, CHANNEL));
            if (existing == null) {
                ReportPushLog row = new ReportPushLog();
                row.setTenantId(tenantId);
                row.setReportDate(date);
                row.setChannel(CHANNEL);
                row.setStatus(status);
                row.setDetail(truncate(detail));
                row.setCreatedAt(LocalDateTime.now());
                pushLogMapper.insert(row);
            } else {
                existing.setStatus(status);
                existing.setDetail(truncate(detail));
                pushLogMapper.updateById(existing);
            }
        } catch (RuntimeException e) {
            // 流水写不进去不能影响推送本身
            log.warn("[WXMP-日报] 写推送流水失败：{}", e.getMessage());
        }
    }

    private static String truncate(String s) {
        if (s == null) {
            return null;
        }
        return s.length() <= 250 ? s : s.substring(0, 250);
    }

    private static String mask(String openid) {
        if (openid == null || openid.length() <= 8) {
            return "***";
        }
        return openid.substring(0, 4) + "***" + openid.substring(openid.length() - 4);
    }

    /** 推送结果，供接口直接回显给运营，避免"点了没反馈" */
    public record PushOutcome(String status, String detail, int followers, int sent, int expired, int failed) {
    }
}
