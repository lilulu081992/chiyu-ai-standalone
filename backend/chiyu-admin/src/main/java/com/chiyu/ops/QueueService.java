package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.clinic.TriageService;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.AppointmentLog;
import com.chiyu.domain.Chair;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.Doctor;
import com.chiyu.dto.MessageCommands.SendCommand;
import com.chiyu.message.MessageService;
import com.chiyu.repository.AppointmentLogMapper;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.ChairMapper;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.ClinicVisitMapper;
import com.chiyu.repository.DoctorMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 候诊叫号。
 * <p>
 * 号票规则：<b>同店同日递增</b>，跨日自动从 1 重新开始。
 * 分配方式为「取当日最大号 + 1」，并由 {@code uk_appointment_queue} 唯一索引兜底：
 * 并发叫号时后写者会撞唯一键，捕获后重试取新号，因此不会出现两张单同号。
 * 不引入 Redis：standalone 单机没有 Redis，DB 唯一键是唯一在所有部署形态下都成立的方案。
 * <p>
 * 叫号动作写 {@code appointment_log(action=CALL)} 留痕；候诊屏通过轮询
 * {@code GET /clinic/workbench/queue} 获取「当前叫到几号」，不依赖长连接。
 */
@Service
public class QueueService {

    private static final Logger log = LoggerFactory.getLogger(QueueService.class);

    /** 叫号只对「已确认 / 已到店」的单生效，已取消、已完成不再叫 */
    private static final Set<String> CALLABLE = Set.of("CONFIRMED", "ARRIVED");

    private final AppointmentMapper appointmentMapper;
    private final AppointmentLogMapper logMapper;
    private final ClinicPatientMapper patientMapper;
    private final ClinicVisitMapper visitMapper;
    private final DoctorMapper doctorMapper;
    private final ChairMapper chairMapper;
    private final MessageService messageService;
    private final TriageService triageService;

    public QueueService(AppointmentMapper appointmentMapper, AppointmentLogMapper logMapper,
                        ClinicPatientMapper patientMapper, ClinicVisitMapper visitMapper,
                        DoctorMapper doctorMapper, ChairMapper chairMapper,
                        MessageService messageService, TriageService triageService) {
        this.appointmentMapper = appointmentMapper;
        this.logMapper = logMapper;
        this.patientMapper = patientMapper;
        this.visitMapper = visitMapper;
        this.doctorMapper = doctorMapper;
        this.chairMapper = chairMapper;
        this.messageService = messageService;
        this.triageService = triageService;
    }

    /** 候诊屏条目 */
    public record QueueEntry(Long appointmentId, Integer queueNo, String patientName, String chartNo,
                             String doctorName, String chairLabel, String time, String status,
                             String visitStatus) {
    }

    /**
     * 叫号：首次叫号分配号票，重复叫号沿用原号（并再写一条 CALL 轨迹）。
     * <p>
     * 只允许叫「今天」的单：跨日叫号会让候诊屏上出现昨天/明天的号码，前台无法解释。
     */
    @Transactional
    public Map<String, Object> call(Long appointmentId) {
        if (appointmentId == null) {
            throw new BizException(400, "缺少预约 ID");
        }
        Appointment appointment = appointmentMapper.selectById(appointmentId);
        if (appointment == null) {
            throw new BizException(404, "预约不存在");
        }
        if (!CALLABLE.contains(appointment.getStatus())) {
            throw new BizException(400, "只有已确认或已到店的预约可以叫号");
        }
        LocalDate today = LocalDate.now();
        if (appointment.getAppointDate() == null || !appointment.getAppointDate().isEqual(today)) {
            throw new BizException(400, "只能叫当天的预约号");
        }
        // 已签到的患者走分诊队列叫号：号票只有一个来源，候诊屏与分诊页显示同一个号
        ClinicVisit visit = todayVisit(appointmentId);
        if (visit != null) {
            return callByVisit(appointment, visit);
        }
        int queueNo = appointment.getQueueNo() == null
                ? allocate(today) : appointment.getQueueNo();
        if (appointment.getQueueNo() == null) {
            appointment.setQueueNo(queueNo);
        }
        appointment.setUpdatedAt(LocalDateTime.now());
        try {
            appointmentMapper.updateById(appointment);
        } catch (DuplicateKeyException e) {
            // 极端并发下号票被抢：重新取号再写一次，仍失败才上抛
            appointment.setQueueNo(allocate(today));
            appointmentMapper.updateById(appointment);
            queueNo = appointment.getQueueNo();
            log.warn("叫号并发重号，已重新分配：预约 {} → {} 号", appointmentId, queueNo);
        }
        writeLog(appointment, "CALL", "叫号 " + queueNo + " 号");
        notifyQueue(appointment, queueNo);
        return view(appointment);
    }

    /**
     * 已签到患者：叫号动作改由分诊队列执行（状态、叫号时间、过号次数都在就诊记录上），
     * 这里只把号票回写到预约，保证候诊屏不出现「分诊页 5 号、屏幕上 3 号」。
     */
    private Map<String, Object> callByVisit(Appointment appointment, ClinicVisit visit) {
        TriageService.TriageItem item = triageService.call(visit.getId());
        int queueNo = item.queueNo() == null ? 0 : item.queueNo();
        if (appointment.getQueueNo() == null || appointment.getQueueNo() != queueNo) {
            appointment.setQueueNo(queueNo);
            appointment.setUpdatedAt(LocalDateTime.now());
            try {
                appointmentMapper.updateById(appointment);
            } catch (DuplicateKeyException e) {
                // 号票来自就诊表，预约表重号只可能是历史号占位；不因回写失败回滚已完成的叫号
                log.warn("叫号号票回写预约失败（不影响叫号）：预约 {}，{}", appointment.getId(), e.getMessage());
            }
        }
        writeLog(appointment, "CALL", "叫号 " + queueNo + " 号（分诊队列）");
        notifyQueue(appointment, queueNo);
        return view(appointment);
    }

    private ClinicVisit todayVisit(Long appointmentId) {
        return visitMapper.selectOne(new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getAppointmentId, appointmentId)
                .eq(ClinicVisit::getVisitDate, LocalDate.now())
                .ne(ClinicVisit::getStatus, "CANCELLED")
                .last("LIMIT 1"));
    }

    /**
     * 叫号站内信（尽力而为）。
     * <p>
     * 为什么「尽力而为」：候诊屏是叫号的主渠道，站内信只是让患者在小程序里也能看到
     * 「几号到哪把椅」。它失败绝不能把叫号动作回滚——前台已经喊了号、患者已经在走，
     * 这时报错只会让前台再点一次，反而重号。所以这里吞掉异常只记 warn。
     * <p>
     * 找不到本店档案就不发：宁可没有这条站内信，也不要发给一个猜出来的同名患者。
     */
    private void notifyQueue(Appointment appointment, int queueNo) {
        ClinicPatient patient = resolvePatient(appointment);
        if (patient == null) {
            return;
        }
        String chair = chairLabel(appointment.getChairId());
        String doctor = doctorName(appointment.getDoctorId());
        String content = "请 " + queueNo + " 号 " + patient.getName()
                + (chair == null ? "" : " 到 " + chair)
                + (doctor == null ? "" : "（" + doctor + "）")
                + " 就诊。";
        try {
            messageService.send(new SendCommand(List.of(patient.getId()), "INAPP", "CUSTOM",
                    null, "叫号提醒", content));
        } catch (RuntimeException e) {
            log.warn("叫号站内信投递失败（不影响叫号）：预约 {}，{}", appointment.getId(), e.getMessage());
        }
    }

    /**
     * 候诊屏数据：当日队列 + 当前叫号。
     * <p>
     * {@code current} 取当日最后一条 CALL 轨迹对应的预约；没有叫过号时为 null，
     * 前端据此显示「尚未开始叫号」，而不是显示一个假的 0 号。
     */
    public Map<String, Object> queue(LocalDate date) {
        LocalDate day = date == null ? LocalDate.now() : date;
        List<Appointment> rows = appointmentMapper.selectList(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getAppointDate, day)
                .in(Appointment::getStatus, List.of("CONFIRMED", "ARRIVED", "COMPLETED"))
                .orderByAsc(Appointment::getAppointTime)
                .orderByAsc(Appointment::getId));

        Map<Long, ClinicVisit> visits = new LinkedHashMap<>();
        for (ClinicVisit v : visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getVisitDate, day)
                .ne(ClinicVisit::getStatus, "CANCELLED"))) {
            if (v.getAppointmentId() != null) {
                visits.putIfAbsent(v.getAppointmentId(), v);
            }
        }

        List<QueueEntry> entries = new ArrayList<>();
        int waiting = 0, called = 0;
        ClinicVisit currentVisit = null;
        for (Appointment a : rows) {
            ClinicPatient p = resolvePatient(a);
            ClinicVisit v = visits.get(a.getId());
            String visitStatus = v == null ? null : v.getStatus();
            if ("WAITING".equals(visitStatus)) {
                waiting++;
            }
            if ("CALLED".equals(visitStatus)) {
                // R6-P0-4：分诊台直接叫号（/clinic/triage/call-next）不会写 appointment_log，
                // 因此当前叫号必须优先从当日「叫号中」的就诊记录推导，而不是只看日志轨迹。
                currentVisit = v;
            }
            // 已签到患者以分诊号为准，未签到才用预约号票
            Integer queueNo = v != null && v.getQueueNo() != null ? v.getQueueNo() : a.getQueueNo();
            if (queueNo != null) {
                called++;
            }
            entries.add(new QueueEntry(a.getId(), queueNo,
                    p == null ? a.getPatientName() : p.getName(),
                    p == null ? null : p.getChartNo(),
                    doctorName(a.getDoctorId()), chairLabel(a.getChairId()),
                    a.getAppointTime(), a.getStatus(), visitStatus));
        }

        Map<String, Object> current = currentFromVisit(currentVisit, rows);
        if (current == null) {
            current = currentCall(day);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("date", day.toString());
        result.put("entries", entries);
        result.put("waiting", waiting);
        result.put("called", called);
        result.put("current", current);
        return result;
    }

    /** 当前叫号：以「叫号中」的诊视为准（含分诊台直接叫号、预约叫号两条路径）。 */
    private Map<String, Object> currentFromVisit(ClinicVisit visit, List<Appointment> rows) {
        if (visit == null) {
            return null;
        }
        Appointment appointment = visit.getAppointmentId() == null ? null
                : rows.stream().filter(a -> visit.getAppointmentId().equals(a.getId()))
                        .findFirst().orElseGet(() -> appointmentMapper.selectById(visit.getAppointmentId()));
        Integer queueNo = visit.getQueueNo() != null ? visit.getQueueNo()
                : (appointment == null ? null : appointment.getQueueNo());
        Map<String, Object> current = new LinkedHashMap<>();
        current.put("appointmentId", appointment != null ? appointment.getId() : visit.getAppointmentId());
        current.put("visitId", visit.getId());
        current.put("queueNo", queueNo);
        ClinicPatient p = visit.getClinicPatientId() == null ? null
                : patientMapper.selectById(visit.getClinicPatientId());
        String patientName = p == null ? (appointment == null ? null : appointment.getPatientName()) : p.getName();
        current.put("patientName", patientName);
        String doctor = visit.getDoctorName() != null ? visit.getDoctorName()
                : (appointment == null ? null : doctorName(appointment.getDoctorId()));
        current.put("doctorName", doctor);
        String chair = appointment != null ? chairLabel(appointment.getChairId())
                : chairLabelForVisit(visit);
        current.put("chairLabel", chair);
        current.put("calledAt", visit.getCalledAt());
        return current;
    }

    private String chairLabelForVisit(ClinicVisit visit) {
        // 就诊记录本身不落椅位，未关联预约时只返回「未指定」，由前台按诊室安排
        return chairLabel(null);
    }

    /**
     * 当前叫号：当日最后一条 CALL 轨迹；轨迹缺失时返回 null，不猜号。
     * P1-12：必须按 fromDate 过滤当日轨迹——原来取全局最后一条 CALL 再按预约日期过滤，
     * 一旦之后有别的日期叫过号，当天已叫的号会被误判成「尚未开始叫号」。
     */
    private Map<String, Object> currentCall(LocalDate day) {
        AppointmentLog last = logMapper.selectOne(new LambdaQueryWrapper<AppointmentLog>()
                .eq(AppointmentLog::getAction, "CALL")
                .eq(AppointmentLog::getFromDate, day)
                .orderByDesc(AppointmentLog::getId)
                .last("LIMIT 1"));
        if (last == null) {
            return null;
        }
        Appointment appointment = appointmentMapper.selectById(last.getAppointmentId());
        if (appointment == null || appointment.getAppointDate() == null
                || !appointment.getAppointDate().isEqual(day) || appointment.getQueueNo() == null) {
            return null;
        }
        Map<String, Object> current = new LinkedHashMap<>();
        current.put("appointmentId", appointment.getId());
        current.put("queueNo", appointment.getQueueNo());
        current.put("patientName", appointment.getPatientName());
        current.put("doctorName", doctorName(appointment.getDoctorId()));
        current.put("chairLabel", chairLabel(appointment.getChairId()));
        current.put("calledAt", last.getCreatedAt());
        return current;
    }

    /**
     * 取当日下一个号票。
     * <p>
     * 这里只负责「读最大号 + 1」，真正的并发保护在写入时由唯一索引完成
     * （见 {@link #call(Long)} 的 DuplicateKeyException 分支），
     * 因此本方法不再自旋重试——读到的号被抢走时，重试发生在写失败之后。
     */
    private int allocate(LocalDate day) {
        Appointment last = appointmentMapper.selectOne(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getAppointDate, day)
                .isNotNull(Appointment::getQueueNo)
                .orderByDesc(Appointment::getQueueNo)
                .last("LIMIT 1"));
        int apptMax = last == null || last.getQueueNo() == null ? 0 : last.getQueueNo();
        // 与分诊队列共用一套序列：已签到的号在 clinic_visit 上，取两者的较大值
        ClinicVisit lastVisit = visitMapper.selectOne(new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getVisitDate, day)
                .isNotNull(ClinicVisit::getQueueNo)
                .orderByDesc(ClinicVisit::getQueueNo)
                .last("LIMIT 1"));
        int visitMax = lastVisit == null || lastVisit.getQueueNo() == null ? 0 : lastVisit.getQueueNo();
        return Math.max(apptMax, visitMax) + 1;
    }

    private Map<String, Object> view(Appointment appointment) {
        ClinicPatient p = resolvePatient(appointment);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("appointmentId", appointment.getId());
        out.put("queueNo", appointment.getQueueNo());
        out.put("patientName", p == null ? appointment.getPatientName() : p.getName());
        out.put("doctorName", doctorName(appointment.getDoctorId()));
        out.put("chairLabel", chairLabel(appointment.getChairId()));
        out.put("time", appointment.getAppointTime());
        out.put("status", appointment.getStatus());
        return out;
    }

    private void writeLog(Appointment appointment, String action, String reason) {
        AppointmentLog entry = new AppointmentLog();
        entry.setTenantId(appointment.getTenantId());
        entry.setAppointmentId(appointment.getId());
        entry.setAction(action);
        entry.setFromDate(appointment.getAppointDate());
        entry.setFromTime(appointment.getAppointTime());
        entry.setToDate(appointment.getAppointDate());
        entry.setToTime(appointment.getAppointTime());
        entry.setReason(reason);
        entry.setOperator(OpsSupport.operator());
        entry.setCreatedAt(LocalDateTime.now());
        logMapper.insert(entry);
    }

    private ClinicPatient resolvePatient(Appointment a) {
        if (a.getPatientId() != null) {
            ClinicPatient byPk = patientMapper.selectById(a.getPatientId());
            if (byPk != null && (byPk.getDeleted() == null || byPk.getDeleted() == 0)) {
                return byPk;
            }
        }
        if (a.getPatientName() == null) {
            return null;
        }
        return patientMapper.selectOne(new LambdaQueryWrapper<ClinicPatient>()
                .eq(ClinicPatient::getName, a.getPatientName())
                .eq(a.getPatientPhoneMasked() != null, ClinicPatient::getPhoneMasked, a.getPatientPhoneMasked())
                .eq(ClinicPatient::getDeleted, 0)
                .orderByAsc(ClinicPatient::getId)
                .last("LIMIT 1"));
    }

    private String doctorName(Long doctorId) {
        if (doctorId == null) {
            return null;
        }
        Doctor doctor = doctorMapper.selectById(doctorId);
        return doctor == null ? null : doctor.getName();
    }

    private String chairLabel(Long chairId) {
        if (chairId == null) {
            return "未指定";
        }
        Chair chair = chairMapper.selectById(chairId);
        return ChairService.label(chair);
    }
}
