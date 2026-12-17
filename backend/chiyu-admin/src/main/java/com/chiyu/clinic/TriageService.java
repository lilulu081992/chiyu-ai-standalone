package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.ClinicVisitMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 分诊叫号：到诊后的排队、叫号、过号与重呼。
 * <p>
 * 队列就是 {@code clinic_visit} 本身，不另建队列表——否则同一患者会有两个状态、两个号码。
 * 四条规则：
 * <ol>
 *   <li>同店同日一个号：取「就诊表与预约表当日最大号 + 1」，唯一索引兜底并发；</li>
 *   <li>叫号设备同一诊室同时只有一个「叫号中」：重复点「叫下一位」返回同一个人，不跳号；</li>
 *   <li>优先级只看 URGENT / VIP / NORMAL，过号（SKIPPED）可以重呼，次数留痕；</li>
 *   <li>状态只能单向推进，终态 DONE / CANCELLED 不可回退。</li>
 * </ol>
 */
@Service
public class TriageService {

    private static final Set<String> PRIORITIES = Set.of("NORMAL", "URGENT", "VIP");
    private static final List<String> STATUS_RANK =
            List.of("CALLED", "IN_TREATMENT", "WAITING", "SKIPPED", "DONE", "CANCELLED");
    private static final int MAX_RETRY = 5;

    private final ClinicVisitMapper visitMapper;
    private final ClinicPatientMapper patientMapper;
    private final AppointmentMapper appointmentMapper;

    public TriageService(ClinicVisitMapper visitMapper,
                         ClinicPatientMapper patientMapper,
                         AppointmentMapper appointmentMapper) {
        this.visitMapper = visitMapper;
        this.patientMapper = patientMapper;
        this.appointmentMapper = appointmentMapper;
    }

    /** 队列里的一行；current=true 表示就是当前正在叫的那位。 */
    public record TriageItem(Long visitId, Integer queueNo, Long clinicPatientId, String patientName,
                             String chartNo, String doctorName, String room, String priority, String status,
                             LocalDateTime checkInAt, LocalDateTime calledAt, String calledBy,
                             LocalDateTime startAt, LocalDateTime endAt, Integer skipCount,
                             boolean current) {
    }

    /** 分诊台一屏所需的数据：当前叫号、下一位与完整队列。 */
    public record TriageBoard(LocalDate date, TriageItem current, TriageItem next,
                              List<TriageItem> items, int waiting, int called, int treating,
                              int skipped, int done) {
    }

    public TriageBoard board(LocalDate date) {
        LocalDate day = date == null ? LocalDate.now() : date;
        List<ClinicVisit> visits = visitsOf(day);
        List<TriageItem> items = new ArrayList<>();
        int waiting = 0, called = 0, treating = 0, skipped = 0, done = 0;
        for (ClinicVisit v : visits) {
            items.add(itemOf(v));
            switch (v.getStatus() == null ? "" : v.getStatus()) {
                case "WAITING" -> waiting++;
                case "CALLED" -> called++;
                case "IN_TREATMENT" -> treating++;
                case "SKIPPED" -> skipped++;
                case "DONE" -> done++;
                default -> { /* CANCELLED 不计入 */ }
            }
        }
        items.sort(Comparator
                .comparingInt((TriageItem i) -> statusRank(i.status()))
                .thenComparingInt(i -> priorityRank(i.priority()))
                .thenComparingInt(i -> i.queueNo() == null ? Integer.MAX_VALUE : i.queueNo())
                .thenComparing(i -> i.checkInAt() == null ? LocalDateTime.MAX : i.checkInAt()));
        TriageItem current = items.stream().filter(i -> "CALLED".equals(i.status())).findFirst().orElse(null);
        TriageItem next = items.stream().filter(i -> "WAITING".equals(i.status())).findFirst().orElse(null);
        return new TriageBoard(day, current, next, items, waiting, called, treating, skipped, done);
    }

    public TriageItem detail(Long visitId) {
        return itemOf(mustExist(visitId));
    }

    /**
     * 入队：给到诊记录分配当天号票。重复调用直接返回原号，不会重新排队。
     * 存量就诊（v43 之前没有号）可以在这里补号。
     */
    @Transactional
    public TriageItem enqueue(Long visitId) {
        ClinicVisit v = mustExist(visitId);
        if (v.getQueueNo() != null) {
            return itemOf(v);
        }
        String status = v.getStatus() == null ? "" : v.getStatus();
        if (!"WAITING".equals(status) && !"CALLED".equals(status)) {
            throw new BizException(400, "只有候诊中的就诊可以加入分诊队列");
        }
        if (v.getPriority() == null) {
            v.setPriority("NORMAL");
        }
        assign(v);
        return itemOf(v);
    }

    /**
     * 叫下一位。
     * <p>
     * 幂等：同一诊室若已有人「叫号中」，直接返回那个人。前台手快点两次不会把
     * 第二位患者也喊起来——这是叫号最容易出的现场事故。
     */
    @Transactional
    public TriageItem callNext(String room) {
        String target = ClinicSupport.trimToNull(room);
        List<ClinicVisit> visits = visitsOf(LocalDate.now());
        ClinicVisit current = visits.stream()
                .filter(v -> "CALLED".equals(v.getStatus()))
                .filter(v -> target == null || sameRoom(v.getRoom(), target))
                .findFirst().orElse(null);
        if (current != null) {
            return itemOf(current);
        }
        ClinicVisit next = visits.stream()
                .filter(v -> "WAITING".equals(v.getStatus()))
                .filter(v -> roomMatches(v.getRoom(), target))
                .min(Comparator
                        .comparingInt((ClinicVisit v) -> priorityRank(v.getPriority()))
                        .thenComparingInt(v -> v.getQueueNo() == null ? Integer.MAX_VALUE : v.getQueueNo())
                        .thenComparing(v -> v.getCheckInAt() == null ? LocalDateTime.MAX : v.getCheckInAt()))
                .orElse(null);
        if (next == null) {
            return null;
        }
        return call(next.getId());
    }

    /** 指定患者叫号：候诊中或已过号可以叫，其他状态说明人已在诊室或已结束。 */
    @Transactional
    public TriageItem call(Long visitId) {
        ClinicVisit v = mustExist(visitId);
        String status = v.getStatus() == null ? "" : v.getStatus();
        if (!"WAITING".equals(status) && !"SKIPPED".equals(status)) {
            throw new BizException(400, "只有候诊中或已过号的就诊可以叫号");
        }
        assertRoomFree(v);
        if (v.getQueueNo() == null) {
            assign(v);
        }
        v.setStatus("CALLED");
        v.setCalledAt(LocalDateTime.now());
        v.setCalledBy(ClinicSupport.currentOperator());
        v.setUpdatedAt(v.getCalledAt());
        visitMapper.updateById(v);
        return itemOf(v);
    }

    /**
     * 状态流转：WAITING → CALLED → IN_TREATMENT → DONE；
     * CALLED 可 SKIPPED（过号），SKIPPED 可 CALLED（重呼）；任意活跃态可 CANCELLED。
     */
    @Transactional
    public TriageItem changeStatus(Long visitId, String rawStatus) {
        ClinicVisit v = mustExist(visitId);
        String target = rawStatus == null ? "" : rawStatus.trim().toUpperCase();
        String current = v.getStatus() == null ? "" : v.getStatus();
        boolean allowed = switch (current) {
            case "WAITING" -> Set.of("CALLED", "IN_TREATMENT", "CANCELLED").contains(target);
            case "CALLED" -> Set.of("IN_TREATMENT", "SKIPPED", "CANCELLED").contains(target);
            case "SKIPPED" -> Set.of("CALLED", "CANCELLED").contains(target);
            case "IN_TREATMENT" -> Set.of("DONE", "CANCELLED").contains(target);
            default -> false;
        };
        if (!allowed) {
            throw new BizException(400, "不允许从 " + current + " 变更为 " + target);
        }
        LocalDateTime now = LocalDateTime.now();
        switch (target) {
            case "CALLED" -> {
                assertRoomFree(v);
                if (v.getQueueNo() == null) {
                    assign(v);
                }
                v.setCalledAt(now);
                v.setCalledBy(ClinicSupport.currentOperator());
            }
            case "IN_TREATMENT" -> v.setStartAt(now);
            case "DONE" -> v.setEndAt(now);
            case "SKIPPED" -> v.setSkipCount((v.getSkipCount() == null ? 0 : v.getSkipCount()) + 1);
            default -> { /* CANCELLED 只改状态 */ }
        }
        v.setStatus(target);
        v.setUpdatedAt(now);
        visitMapper.updateById(v);
        return itemOf(v);
    }

    /** 优先级：紧急 / VIP / 普通，只影响叫号顺序，不改变号码。 */
    @Transactional
    public TriageItem setPriority(Long visitId, String rawPriority) {
        ClinicVisit v = mustExist(visitId);
        if (!Set.of("WAITING", "CALLED", "SKIPPED").contains(v.getStatus() == null ? "" : v.getStatus())) {
            throw new BizException(400, "只有候诊中、叫号中或已过号的就诊可以调整优先级");
        }
        String priority = rawPriority == null ? "" : rawPriority.trim().toUpperCase();
        if (!PRIORITIES.contains(priority)) {
            throw new BizException(400, "优先级不合法：" + rawPriority + "（可用 NORMAL / URGENT / VIP）");
        }
        v.setPriority(priority);
        v.setUpdatedAt(LocalDateTime.now());
        visitMapper.updateById(v);
        return itemOf(v);
    }

    // ------------------------------------------------------------------ 内部

    private List<ClinicVisit> visitsOf(LocalDate day) {
        return visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getVisitDate, day)
                .ne(ClinicVisit::getStatus, "CANCELLED")
                .orderByAsc(ClinicVisit::getQueueNo)
                .orderByAsc(ClinicVisit::getCheckInAt));
    }

    private ClinicVisit mustExist(Long visitId) {
        if (visitId == null) {
            throw new BizException(400, "缺少就诊 ID");
        }
        ClinicVisit v = visitMapper.selectById(visitId);
        if (v == null) {
            throw new BizException(404, "就诊记录不存在");
        }
        return v;
    }

    /**
     * 号票分配：读「就诊表 + 预约表」当日最大号 + 1，写入撞唯一键就重试。
     * 与 v41 的预约号票共用一套序列，候诊屏与分诊页对同一患者显示同一个号。
     */
    private void assign(ClinicVisit v) {
        LocalDate day = v.getVisitDate() == null ? LocalDate.now() : v.getVisitDate();
        for (int i = 0; i < MAX_RETRY; i++) {
            v.setQueueNo(nextQueueNo(day));
            try {
                visitMapper.updateById(v);
                return;
            } catch (DuplicateKeyException e) {
                v.setQueueNo(null);
            }
        }
        throw new BizException(500, "分诊号分配失败，请重试");
    }

    private int nextQueueNo(LocalDate day) {
        Integer visitMax = null;
        ClinicVisit lastVisit = visitMapper.selectOne(new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getVisitDate, day)
                .isNotNull(ClinicVisit::getQueueNo)
                .orderByDesc(ClinicVisit::getQueueNo)
                .last("LIMIT 1"));
        if (lastVisit != null && lastVisit.getQueueNo() != null) {
            visitMax = lastVisit.getQueueNo();
        }
        Integer apptMax = null;
        Appointment lastAppt = appointmentMapper.selectOne(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getAppointDate, day)
                .isNotNull(Appointment::getQueueNo)
                .orderByDesc(Appointment::getQueueNo)
                .last("LIMIT 1"));
        if (lastAppt != null && lastAppt.getQueueNo() != null) {
            apptMax = lastAppt.getQueueNo();
        }
        int max = Math.max(visitMax == null ? 0 : visitMax, apptMax == null ? 0 : apptMax);
        return max + 1;
    }

    /** 同一诊室同时只允许一位「叫号中」；没填诊室的按「未分诊室」这一组算。 */
    private void assertRoomFree(ClinicVisit v) {
        String room = ClinicSupport.trimToNull(v.getRoom());
        LambdaQueryWrapper<ClinicVisit> q = new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getVisitDate, v.getVisitDate())
                .eq(ClinicVisit::getStatus, "CALLED")
                .ne(ClinicVisit::getId, v.getId());
        if (room == null) {
            q.isNull(ClinicVisit::getRoom);
        } else {
            q.eq(ClinicVisit::getRoom, room);
        }
        Long other = visitMapper.selectCount(q);
        if (other != null && other > 0) {
            throw new BizException(400, room == null
                    ? "还有一位患者正在叫号，请先接诊或过号"
                    : "「" + room + "」已有正在叫号的患者，请先接诊或过号");
        }
    }

    private TriageItem itemOf(ClinicVisit v) {
        ClinicPatient p = patientMapper.selectById(v.getClinicPatientId());
        return new TriageItem(v.getId(), v.getQueueNo(), v.getClinicPatientId(),
                com.chiyu.common.Texts.patientDisplay(p),
                p == null ? null : p.getChartNo(),
                v.getDoctorName(), v.getRoom(), v.getPriority(), v.getStatus(),
                v.getCheckInAt(), v.getCalledAt(), v.getCalledBy(),
                v.getStartAt(), v.getEndAt(), v.getSkipCount(),
                "CALLED".equals(v.getStatus()));
    }

    private static int statusRank(String status) {
        int idx = STATUS_RANK.indexOf(status == null ? "" : status);
        return idx < 0 ? STATUS_RANK.size() : idx;
    }

    /** 数值越小越先叫：URGENT 0 < VIP 1 < NORMAL 2。 */
    private static int priorityRank(String priority) {
        return switch (priority == null ? "" : priority) {
            case "URGENT" -> 0;
            case "VIP" -> 1;
            default -> 2;
        };
    }

    private static boolean sameRoom(String visitRoom, String target) {
        String a = ClinicSupport.trimToNull(visitRoom);
        return target == null ? a == null : Objects.equals(a, target);
    }

    /** 指定诊室叫号时，没填诊室的记录也允许被叫到（前台常漏填）。 */
    private static boolean roomMatches(String visitRoom, String target) {
        if (target == null) {
            return true;
        }
        String a = ClinicSupport.trimToNull(visitRoom);
        return a == null || Objects.equals(a, target);
    }
}
