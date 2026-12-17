package com.chiyu.report;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.catalog.CatalogService;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.CallSession;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.DailyReportArchive;
import com.chiyu.domain.Tenant;
import com.chiyu.notify.DailyReport;
import com.chiyu.notify.Notifier;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.CallSessionMapper;
import com.chiyu.repository.ClinicVisitMapper;
import com.chiyu.repository.DailyReportArchiveMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 每日日报。
 * <p>
 * 为什么日报是 P1 里优先级最高的一项：门店老板无法从后台看数据，
 * 他只会在微信里收到一条消息。这条消息的质量直接决定续费。
 * <p>
 * R6-P0-3 口径：
 * <ul>
 *   <li>{@code appointments} = 当日<b>新建预约总数</b>，不随之后的状态（到店/完成/取消）回退；</li>
 *   <li>{@code arrivedAppointments} = 其中当日已产生有效到诊记录（非 CANCELLED）的预约数；</li>
 *   <li>{@code notArrivedAppointments} = 新建预约 − 已到店；{@code arrivalRate} = 已到店 / 新建预约。</li>
 * </ul>
 * 推送前生成预览可编辑，推送时归档「系统生成」与「最终发送」两个版本，之后可查历史。
 */
@Service
public class DailyReportService {

    private final CallSessionMapper callSessionMapper;
    private final AppointmentMapper appointmentMapper;
    private final ClinicVisitMapper visitMapper;
    private final CatalogService catalogService;
    private final Notifier notifier;
    private final DailyReportArchiveMapper archiveMapper;

    public DailyReportService(CallSessionMapper callSessionMapper,
                              AppointmentMapper appointmentMapper,
                              ClinicVisitMapper visitMapper,
                              CatalogService catalogService,
                              Notifier notifier,
                              DailyReportArchiveMapper archiveMapper) {
        this.callSessionMapper = callSessionMapper;
        this.appointmentMapper = appointmentMapper;
        this.visitMapper = visitMapper;
        this.catalogService = catalogService;
        this.notifier = notifier;
        this.archiveMapper = archiveMapper;
    }

    /** 生成指定日期的日报（默认今天） */
    public DailyReport build(LocalDate date) {
        Tenant store = catalogService.currentStore();
        LocalDate day = date == null ? LocalDate.now() : date;
        LocalDateTime from = day.atStartOfDay();
        LocalDateTime to = day.plusDays(1).atStartOfDay();

        List<CallSession> sessions = callSessionMapper.selectList(
                new LambdaQueryWrapper<CallSession>()
                        .ge(CallSession::getStartTime, from)
                        .lt(CallSession::getStartTime, to));

        int total = sessions.size();
        // P1-3：AI 独立处理 = 终态(ENDED) + 未转人工 + 未降级(L1)。
        // 原来只看「未转人工」，把 INTENT_DETECT 这类中间态也算成 AI 处理，
        // 导致日报 aiHandledCalls=3 而月报 aiHandledCount=0 互相矛盾。
        int aiHandled = (int) sessions.stream().filter(this::isAiHandled).count();
        int transfers = (int) sessions.stream().filter(this::isTransferred).count();
        int fallback = (int) sessions.stream()
                .filter(s -> s.getFallbackLevel() != null && !"L1".equals(s.getFallbackLevel()))
                .count();

        // R6-P0-3 / R7-P0-1：口径与预约板、store-monthly.appointmentCount 一致——
        // 按预约日期归当天，排除已取消与改约原单。
        // （上一版按 createdAt 取数，把当天建了又取消的测试单也算进去，日报虚报 14 个并附带假告警。）
        List<Appointment> appts = appointmentMapper.selectList(
                new LambdaQueryWrapper<Appointment>()
                        .eq(Appointment::getAppointDate, day)
                        .notIn(Appointment::getStatus, List.of("CANCELLED", "RESCHEDULED")));
        int appointments = appts.size();
        int arrived = countArrived(appts);
        int notArrived = Math.max(0, appointments - arrived);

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
                day.toString(),
                total, aiHandled, appointments, arrived, notArrived, transfers, fallback, highlights);
    }

    /** 已到店：当日新建预约中，存在未取消到诊记录的预约数（按预约去重） */
    private int countArrived(List<Appointment> appts) {
        if (appts.isEmpty()) {
            return 0;
        }
        List<Long> ids = appts.stream().map(Appointment::getId).toList();
        List<ClinicVisit> visits = visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .select(ClinicVisit::getAppointmentId)
                .in(ClinicVisit::getAppointmentId, ids)
                .ne(ClinicVisit::getStatus, "CANCELLED"));
        Set<Long> arrived = new HashSet<>();
        for (ClinicVisit v : visits) {
            if (v.getAppointmentId() != null) {
                arrived.add(v.getAppointmentId());
            }
        }
        return arrived.size();
    }

    /** 生成并推送 */
    public DailyReport send(LocalDate date) {
        DailyReport report = build(date);
        notifier.notifyDailyReport(report);
        return report;
    }

    /**
     * 生成并推送，同时返回真实送达回执（v50）：未接入 / 无接收人 / 窗口过期 / 失败
     * 都必须如实返回给界面，前端据此禁用或改写「已推送」这类完成时态文案。
     */
    public DailyPushResult sendWithResult(LocalDate date) {
        return sendWithResult(date, null);
    }

    /**
     * 推送日报（R6-P0-3）：
     * {@code editedText} 非空时以运营编辑后的文本发送（预览→编辑→推送），
     * 同时归档「系统生成原文」与「最终发送文本」，之后可按日期查询历史版本。
     */
    public DailyPushResult sendWithResult(LocalDate date, String editedText) {
        LocalDate day = date == null ? LocalDate.now() : date;
        DailyReport report = build(day);
        String builtText = report.toText();
        String finalText = editedText != null && !editedText.isBlank() ? editedText : builtText;
        DailyPushResult result;
        if (notifier instanceof com.chiyu.notify.WxMpNotifier wx) {
            com.chiyu.notify.WxMpNotifier.PushOutcome out = wx.deliver(report, finalText);
            String status = out.status();
            boolean ok = "OK".equals(status);
            String title = switch (status) {
                case "OK" -> "日报已送达 " + out.sent() + " 人";
                case "NOBIND" -> "还没有负责人绑定，日报未发出";
                case "NEED_INTERACT" -> "接收人 48 小时窗口已过期，日报未发出";
                case "NO_CHANNEL" -> "公众号未接入，日报仅记录在服务器日志";
                default -> "日报推送失败，未送达";
            };
            result = new DailyPushResult(status, ok, title, out.detail(), out.followers(),
                    out.sent(), out.expired(), out.failed(), finalText, LocalDateTime.now());
        } else {
            notifier.notifyDailyReport(report);
            result = new DailyPushResult("NO_CHANNEL", false, "通知通道未接入，日报仅记录在服务器日志",
                    "当前通知实现未接入公众号或其它真实通道", 0, 0, 0, 0,
                    finalText, LocalDateTime.now());
        }
        archive(day, builtText, finalText, editedText != null && !editedText.isBlank(), result);
        return result;
    }

    private void archive(LocalDate day, String builtText, String finalText, boolean edited, DailyPushResult result) {
        try {
            DailyReportArchive row = new DailyReportArchive();
            row.setTenantId(result == null ? null : com.chiyu.common.tenant.TenantContext.require());
            row.setReportDate(day);
            row.setBuiltText(builtText);
            row.setFinalText(finalText);
            row.setEdited(edited ? 1 : 0);
            row.setPushStatus(result.status());
            row.setPushDetail(result.detail());
            row.setPushedAt(result.pushedAt());
            row.setCreatedAt(LocalDateTime.now());
            archiveMapper.insert(row);
        } catch (RuntimeException e) {
            // 归档失败不影响推送结果，但不能静默：日志留痕便于排查
            org.slf4j.LoggerFactory.getLogger(DailyReportService.class)
                    .warn("[日报归档] 日期 {} 归档失败：{}", day, e.getMessage());
        }
    }

    /** 日报历史版本（推送留档），按时间倒序 */
    public List<DailyReportArchive> history(LocalDate date) {
        return archiveMapper.selectList(new LambdaQueryWrapper<DailyReportArchive>()
                .eq(date != null, DailyReportArchive::getReportDate, date)
                .orderByDesc(DailyReportArchive::getId)
                .last("LIMIT 50"));
    }

    private boolean isTransferred(CallSession s) {
        return "TRANSFERRED".equals(s.getStatus()) || s.getTransferReason() != null;
    }

    /**
     * P1-3：AI 独立处理的统一判定——必须与计费 {@code meteringService.onAiHandled} 口径一致：
     * 通话到达终态、未转人工，且没有降级（fallbackLevel 为 L1 或空）。
     * <p>
     * 终态兼容两代数据：现网 {@code end()} 写 "ENDED"，历史/测试写入过 "EXECUTE"；
     * 而 "GREETING / INTENT_DETECT" 等中间态一律不计入，避免日报把一个还没处理完的通话
     * 算成 AI 已独立处理（清单里 8 条 INTENT_DETECT 却被日报记成 aiHandled=3 的根因）。
     */
    private static final java.util.Set<String> AI_HANDLED_TERMINAL =
            java.util.Set.of("ENDED", "EXECUTE");

    private boolean isAiHandled(CallSession s) {
        if (s.getStatus() == null || !AI_HANDLED_TERMINAL.contains(s.getStatus())) {
            return false;
        }
        if (isTransferred(s)) {
            return false;
        }
        String fb = s.getFallbackLevel();
        return fb == null || "L1".equals(fb);
    }
}
