package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.RoleCode;
import com.chiyu.common.BizException;
import com.chiyu.common.Texts;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.AppointmentLog;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.domain.Payment;
import com.chiyu.dto.ClinicCommands.VisitCommand;
import com.chiyu.repository.AppointmentLogMapper;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.BillMapper;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.ClinicVisitMapper;
import com.chiyu.repository.DoctorMapper;
import com.chiyu.repository.MedicalRecordMapper;
import com.chiyu.repository.PaymentMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 今日工作：候诊队列 + 当日 KPI。
 * <p>
 * 不新建冗余的"日结快照表"，KPI 全部由当日业务数据实时聚合，
 * 避免快照与实际流水对不上。金额只看 payment 流水，与 BillingService 同一口径。
 */
@Service
public class WorkbenchService {

    private final ClinicVisitMapper visitMapper;
    private final ClinicPatientMapper patientMapper;
    private final MedicalRecordMapper recordMapper;
    private final BillMapper billMapper;
    private final PaymentMapper paymentMapper;
    private final AppointmentMapper appointmentMapper;
    private final DoctorMapper doctorMapper;
    private final TriageService triageService;
    private final AppointmentLogMapper appointmentLogMapper;

    public WorkbenchService(ClinicVisitMapper visitMapper,
                            ClinicPatientMapper patientMapper,
                            MedicalRecordMapper recordMapper,
                            BillMapper billMapper,
                            PaymentMapper paymentMapper,
                            AppointmentMapper appointmentMapper,
                            DoctorMapper doctorMapper,
                            TriageService triageService,
                            AppointmentLogMapper appointmentLogMapper) {
        this.visitMapper = visitMapper;
        this.patientMapper = patientMapper;
        this.recordMapper = recordMapper;
        this.billMapper = billMapper;
        this.paymentMapper = paymentMapper;
        this.appointmentMapper = appointmentMapper;
        this.doctorMapper = doctorMapper;
        this.triageService = triageService;
        this.appointmentLogMapper = appointmentLogMapper;
    }

    /** 队列项：把患者姓名带出来，前端不必再逐个查档案。 */
    public record QueueItem(ClinicVisit visit, String patientName, String chartNo) {
    }

    /**
     * 今日预约项：借鉴单店版 DentOS，把「今天该来但还没到」的人也摆到前台眼前。
     * arrivalStatus: ARRIVED 已登记到诊 / NOT_ARRIVED 未到店。
     */
    public record AppointmentItem(Appointment appointment, String patientName, String chartNo,
                                  Long clinicPatientId, String doctorName, String arrivalStatus) {
    }

    public Map<String, Object> today() {
        LocalDate date = LocalDate.now();
        List<ClinicVisit> visits = visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getVisitDate, date)
                // R7-P2-12：已撤销/回退的到诊不再进入队列与 KPI，否则「今日到诊 1」却看不到人
                .ne(ClinicVisit::getStatus, "CANCELLED")
                .orderByAsc(ClinicVisit::getCheckInAt).orderByAsc(ClinicVisit::getId));
        List<QueueItem> queue = new ArrayList<>();
        int waiting = 0, called = 0, treating = 0, done = 0;
        for (ClinicVisit v : visits) {
            ClinicPatient p = patientMapper.selectById(v.getClinicPatientId());
            queue.add(new QueueItem(v,
                    Texts.patientDisplay(p),
                    p == null ? null : p.getChartNo()));
            switch (v.getStatus() == null ? "" : v.getStatus()) {
                case "WAITING" -> waiting++;
                case "CALLED" -> called++;
                case "IN_TREATMENT" -> treating++;
                case "DONE" -> done++;
                default -> { /* CANCELLED / SKIPPED 不计入 KPI */ }
            }
        }
        List<AppointmentItem> appointments = todayAppointments(date, visits);

        Map<String, Object> kpi = new LinkedHashMap<>();
        kpi.put("date", date.toString());
        kpi.put("visits", visits.size());
        kpi.put("waiting", waiting);
        kpi.put("called", called);
        kpi.put("treating", treating);
        kpi.put("done", done);
        kpi.put("todayAppointments", appointments.size());
        kpi.put("notArrived", appointments.stream()
                .filter(a -> "NOT_ARRIVED".equals(a.arrivalStatus())).count());
        kpi.put("newPatients", patientMapper.selectCount(new LambdaQueryWrapper<ClinicPatient>()
                .eq(ClinicPatient::getDeleted, 0)
                .ge(ClinicPatient::getCreatedAt, date.atStartOfDay())
                .lt(ClinicPatient::getCreatedAt, date.plusDays(1).atStartOfDay())));
        kpi.put("records", recordMapper.selectCount(new LambdaQueryWrapper<MedicalRecord>()
                .eq(MedicalRecord::getVisitDate, date)));
        kpi.put("income", todayIncome(date));
        List<Bill> unpaid = billMapper.selectList(new LambdaQueryWrapper<Bill>()
                .in(Bill::getStatus, "UNPAID", "PARTIAL"));
        BigDecimal outstanding = BigDecimal.ZERO;
        for (Bill b : unpaid) {
            BigDecimal net = (b.getPaidAmount() == null ? BigDecimal.ZERO : b.getPaidAmount())
                    .subtract(b.getRefundedAmount() == null ? BigDecimal.ZERO : b.getRefundedAmount());
            outstanding = outstanding.add(b.getReceivable().subtract(net).max(BigDecimal.ZERO));
        }
        kpi.put("unpaidBills", unpaid.size());
        kpi.put("outstanding", outstanding.setScale(2, RoundingMode.HALF_UP));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("kpi", kpi);
        result.put("queue", queue);
        result.put("appointments", appointments);
        return result;
    }

    private List<AppointmentItem> todayAppointments(LocalDate date, List<ClinicVisit> todayVisits) {
        List<Appointment> rows = appointmentMapper.selectList(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getAppointDate, date)
                // 已到店（ARRIVED）的预约仍留在今日列表，只是操作列不再可点
                .in(Appointment::getStatus, "CONFIRMED", "ARRIVED")
                .orderByAsc(Appointment::getAppointTime)
                .orderByAsc(Appointment::getId));
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, ClinicVisit> arrived = new LinkedHashMap<>();
        for (ClinicVisit v : todayVisits) {
            if (v.getAppointmentId() != null && !"CANCELLED".equals(v.getStatus())) {
                arrived.putIfAbsent(v.getAppointmentId(), v);
            }
        }
        List<AppointmentItem> out = new ArrayList<>();
        for (Appointment a : rows) {
            ClinicPatient p = resolvePatient(a);
            String doctorName = doctorName(a.getDoctorId());
            boolean hasVisit = arrived.containsKey(a.getId());
            out.add(new AppointmentItem(a,
                    p == null ? (a.getPatientName() == null ? "（未关联档案）" : a.getPatientName())
                            : Texts.patientDisplay(p),
                    p == null ? null : p.getChartNo(),
                    p == null ? null : p.getId(),
                    doctorName,
                    hasVisit ? "ARRIVED" : "NOT_ARRIVED"));
        }
        return out;
    }

    /** 电话预约没有全局 patientId，退而用姓名 + 脱敏手机号找回本店档案。 */
    private ClinicPatient resolvePatient(Appointment a) {
        if (a.getPatientId() != null) {
            // 前台「关联档案」/手工预约写入的是 clinic_patient 主键，先按主键查
            ClinicPatient byPk = patientMapper.selectById(a.getPatientId());
            if (byPk != null && (byPk.getDeleted() == null || byPk.getDeleted() == 0)) {
                return byPk;
            }
            // 小程序自助预约写入的是 patient 表 id，按 clinic_patient.patient_id 反查
            ClinicPatient byGlobal = patientMapper.selectOne(new LambdaQueryWrapper<ClinicPatient>()
                    .eq(ClinicPatient::getPatientId, a.getPatientId())
                    .eq(ClinicPatient::getDeleted, 0)
                    .last("LIMIT 1"));
            if (byGlobal != null) {
                return byGlobal;
            }
        }
        if (a.getPatientName() == null && a.getPatientPhoneMasked() == null) {
            return null;
        }
        return patientMapper.selectOne(new LambdaQueryWrapper<ClinicPatient>()
                .eq(a.getPatientName() != null, ClinicPatient::getName, a.getPatientName())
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

    /** 从今日预约一键登记到诊；不猜患者、不覆盖已有队列记录。 */
    @Transactional
    public ClinicVisit checkInAppointment(Long appointmentId) {
        if (appointmentId == null) {
            throw new BizException(400, "缺少预约 ID");
        }
        Appointment a = appointmentMapper.selectById(appointmentId);
        if (a == null) {
            throw new BizException(404, "预约不存在");
        }
        // ARRIVED 也放行：重复签到时由候诊查重给出「已经登记到诊」的准确提示
        if (!"CONFIRMED".equals(a.getStatus()) && !"ARRIVED".equals(a.getStatus())) {
            throw new BizException(400, "只有已确认的预约可以签到");
        }
        Long exists = visitMapper.selectCount(new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getAppointmentId, appointmentId)
                .ne(ClinicVisit::getStatus, "CANCELLED"));
        if (exists > 0) {
            throw new BizException(40030, "该预约已经登记到诊");
        }
        ClinicPatient p = resolvePatient(a);
        if (p == null) {
            throw new BizException(400, "预约未关联门诊档案，请先建档后再签到");
        }
        ClinicVisit visit = checkIn(new VisitCommand(p.getId(), appointmentId, a.getAppointDate(),
                a.getDoctorId(), doctorName(a.getDoctorId()), null,
                "预约签到 " + (a.getAppointTime() == null ? "" : a.getAppointTime())));
        // 签到后预约同步置「已到店」：排班列表不再允许改约，今日预约仍可见
        if ("CONFIRMED".equals(a.getStatus())) {
            a.setStatus("ARRIVED");
            a.setUpdatedAt(LocalDateTime.now());
            appointmentMapper.updateById(a);
        }
        return visit;
    }

    /** 前台登记到诊：同一患者同一天只允许一条有效队列记录。 */
    @Transactional
    public ClinicVisit checkIn(VisitCommand cmd) {
        if (cmd.clinicPatientId() == null) {
            throw new BizException(400, "缺少患者档案");
        }
        ClinicPatient p = patientMapper.selectById(cmd.clinicPatientId());
        if (p == null || (p.getDeleted() != null && p.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
        LocalDate date = cmd.visitDate() == null ? LocalDate.now() : cmd.visitDate();
        Long exists = visitMapper.selectCount(new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getClinicPatientId, cmd.clinicPatientId())
                .eq(ClinicVisit::getVisitDate, date)
                .ne(ClinicVisit::getStatus, "CANCELLED"));
        if (exists > 0) {
            throw new BizException(40030, "该患者今日已在候诊队列中");
        }
        ClinicVisit v = new ClinicVisit();
        v.setTenantId(TenantContext.require());
        v.setClinicPatientId(cmd.clinicPatientId());
        v.setAppointmentId(cmd.appointmentId());
        v.setVisitDate(date);
        v.setDoctorId(cmd.doctorId());
        v.setDoctorName(ClinicSupport.trimToNull(cmd.doctorName()));
        v.setRoom(ClinicSupport.trimToNull(cmd.room()));
        v.setRemark(ClinicSupport.trimToNull(cmd.remark()));
        v.setStatus("WAITING");
        v.setCheckInAt(LocalDateTime.now());
        v.setCreatedBy(ClinicSupport.currentOperator());
        v.setCreatedAt(v.getCheckInAt());
        v.setUpdatedAt(v.getCheckInAt());
        visitMapper.insert(v);
        // 到诊即入分诊队列：号票由 TriageService 统一分配，与预约号票共用一套序列
        TriageService.TriageItem queued = triageService.enqueue(v.getId());
        v.setQueueNo(queued.queueNo());
        v.setPriority(queued.priority());
        v.setSkipCount(queued.skipCount());
        return v;
    }

    /**
     * 撤销到诊（R6-P0-1）：签到后误操作/取消就诊的更正路径。
     * <p>
     * 仅管理员可操作、原因必填，事务内原子回滚：
     * <ul>
     *   <li>就诊记录置 CANCELLED，释放号票（queue_no/called_at/called_by/start_at/end_at 清空），
     *       分诊台的「当前叫号」随之为空；</li>
     *   <li>关联预约从 ARRIVED 回退到 CONFIRMED（清空预约号票），预约日志写 UNDO_ARRIVAL 留痕；</li>
     *   <li>已开始接诊（IN_TREATMENT）或已完成（DONE）的记录不允许直接撤销，避免病历/收费失联。</li>
     * </ul>
     */
    @Transactional
    public java.util.Map<String, Object> undoCheckIn(Long visitId, String reason) {
        requireAdmin();
        String why = Texts.requireText(reason, "撤销原因", 200);
        ClinicVisit v = mustExist(visitId);
        String status = v.getStatus() == null ? "" : v.getStatus();
        if ("CANCELLED".equals(status)) {
            throw new BizException(400, "该就诊记录已取消，无需重复撤销");
        }
        if ("DONE".equals(status) || "IN_TREATMENT".equals(status)) {
            throw new BizException(400, "已开始接诊或已完成就诊的记录不能撤销到诊");
        }
        Appointment appointment = v.getAppointmentId() == null ? null
                : appointmentMapper.selectById(v.getAppointmentId());
        if (appointment != null && !"ARRIVED".equals(appointment.getStatus())
                && !"CONFIRMED".equals(appointment.getStatus())) {
            throw new BizException(400, "关联预约当前状态为 " + appointment.getStatus() + "，不能撤销到诊");
        }
        LocalDateTime now = LocalDateTime.now();
        String oldStatus = status;
        v.setStatus("CANCELLED");
        v.setQueueNo(null);
        v.setCalledAt(null);
        v.setCalledBy(null);
        v.setStartAt(null);
        v.setEndAt(null);
        v.setUpdatedAt(now);
        // updateById 默认忽略 null 字段，释放号票/叫号信息必须显式 set(null) 才能真正落库
        visitMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<ClinicVisit>()
                .eq(ClinicVisit::getId, v.getId())
                .set(ClinicVisit::getStatus, "CANCELLED")
                .set(ClinicVisit::getQueueNo, null)
                .set(ClinicVisit::getCalledAt, null)
                .set(ClinicVisit::getCalledBy, null)
                .set(ClinicVisit::getStartAt, null)
                .set(ClinicVisit::getEndAt, null)
                .set(ClinicVisit::getUpdatedAt, now));

        if (appointment != null && "ARRIVED".equals(appointment.getStatus())) {
            appointment.setStatus("CONFIRMED");
            appointment.setQueueNo(null);
            appointment.setUpdatedAt(now);
            appointmentMapper.update(null,
                    new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Appointment>()
                            .eq(Appointment::getId, appointment.getId())
                            .set(Appointment::getStatus, "CONFIRMED")
                            .set(Appointment::getQueueNo, null)
                            .set(Appointment::getUpdatedAt, now));
            AppointmentLog entry = new AppointmentLog();
            entry.setTenantId(appointment.getTenantId() == null ? TenantContext.require() : appointment.getTenantId());
            entry.setAppointmentId(appointment.getId());
            entry.setAction("UNDO_ARRIVAL");
            entry.setFromDate(appointment.getAppointDate());
            entry.setFromTime(appointment.getAppointTime());
            entry.setToDate(appointment.getAppointDate());
            entry.setToTime(appointment.getAppointTime());
            entry.setReason(why);
            entry.setOperator(CurrentOperatorHolder.current());
            entry.setCreatedAt(now);
            appointmentLogMapper.insert(entry);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("visitId", v.getId());
        result.put("previousStatus", oldStatus);
        result.put("status", v.getStatus());
        result.put("appointmentId", appointment == null ? null : appointment.getId());
        result.put("appointmentStatus", appointment == null ? null : appointment.getStatus());
        result.put("reason", why);
        result.put("undoneAt", now);
        return result;
    }

    private void requireAdmin() {
        Long tenantId = TenantContext.require();
        AuthUser user = AuthContext.get();
        String role = user == null ? null : user.roleIn(tenantId);
        if (!RoleCode.PLATFORM_ADMIN.equals(role) && !RoleCode.TENANT_ADMIN.equals(role)) {
            throw new BizException(403, "仅门店管理员可以撤销到诊");
        }
    }

    /** 操作人留痕：优先当前登录用户，定时/系统任务回落 system */
    private static final class CurrentOperatorHolder {
        static String current() {
            return com.chiyu.common.Operators.currentOperator();
        }
    }

    /** 状态机统一由 TriageService 收口：WAITING→CALLED→IN_TREATMENT→DONE，CALLED 可过号重呼。 */
    @Transactional
    public ClinicVisit changeStatus(Long id, String target) {
        triageService.changeStatus(id, target);
        return mustExist(id);
    }

    private BigDecimal todayIncome(LocalDate date) {
        LocalDateTime from = date.atStartOfDay();
        LocalDateTime to = date.plusDays(1).atStartOfDay();
        List<Payment> rows = paymentMapper.selectList(new LambdaQueryWrapper<Payment>()
                .ge(Payment::getOccurredAt, from)
                .lt(Payment::getOccurredAt, to));
        BigDecimal net = BigDecimal.ZERO;
        for (Payment p : rows) {
            BigDecimal amount = p.getAmount() == null ? BigDecimal.ZERO : p.getAmount();
            net = "OUT".equals(p.getDirection()) ? net.subtract(amount) : net.add(amount);
        }
        return net.setScale(2, RoundingMode.HALF_UP);
    }

    private ClinicVisit mustExist(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少就诊 ID");
        }
        ClinicVisit v = visitMapper.selectById(id);
        if (v == null) {
            throw new BizException(404, "就诊记录不存在");
        }
        return v;
    }
}
