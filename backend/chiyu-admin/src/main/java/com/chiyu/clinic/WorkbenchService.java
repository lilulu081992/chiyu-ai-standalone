package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.domain.Payment;
import com.chiyu.dto.ClinicCommands.VisitCommand;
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

    public WorkbenchService(ClinicVisitMapper visitMapper,
                            ClinicPatientMapper patientMapper,
                            MedicalRecordMapper recordMapper,
                            BillMapper billMapper,
                            PaymentMapper paymentMapper,
                            AppointmentMapper appointmentMapper,
                            DoctorMapper doctorMapper) {
        this.visitMapper = visitMapper;
        this.patientMapper = patientMapper;
        this.recordMapper = recordMapper;
        this.billMapper = billMapper;
        this.paymentMapper = paymentMapper;
        this.appointmentMapper = appointmentMapper;
        this.doctorMapper = doctorMapper;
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
                .orderByAsc(ClinicVisit::getCheckInAt).orderByAsc(ClinicVisit::getId));
        List<QueueItem> queue = new ArrayList<>();
        int waiting = 0, treating = 0, done = 0;
        for (ClinicVisit v : visits) {
            ClinicPatient p = patientMapper.selectById(v.getClinicPatientId());
            queue.add(new QueueItem(v,
                    p == null ? "（档案已删除）" : p.getName(),
                    p == null ? null : p.getChartNo()));
            switch (v.getStatus() == null ? "" : v.getStatus()) {
                case "WAITING" -> waiting++;
                case "IN_TREATMENT" -> treating++;
                case "DONE" -> done++;
                default -> { /* CANCELLED 不计入 KPI */ }
            }
        }
        List<AppointmentItem> appointments = todayAppointments(date, visits);

        Map<String, Object> kpi = new LinkedHashMap<>();
        kpi.put("date", date.toString());
        kpi.put("visits", visits.size());
        kpi.put("waiting", waiting);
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
                    p == null ? (a.getPatientName() == null ? "（未关联档案）" : a.getPatientName()) : p.getName(),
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
        return v;
    }

    /** 状态机：WAITING→IN_TREATMENT→DONE，任意活跃态可 CANCELLED，终态不可回退。 */
    @Transactional
    public ClinicVisit changeStatus(Long id, String target) {
        ClinicVisit v = mustExist(id);
        String current = v.getStatus();
        boolean allowed = switch (current == null ? "" : current) {
            case "WAITING" -> "IN_TREATMENT".equals(target) || "CANCELLED".equals(target);
            case "IN_TREATMENT" -> "DONE".equals(target) || "CANCELLED".equals(target);
            default -> false;
        };
        if (!allowed) {
            throw new BizException(400, "不允许从 " + current + " 变更为 " + target);
        }
        LocalDateTime now = LocalDateTime.now();
        if ("IN_TREATMENT".equals(target)) {
            v.setStartAt(now);
        } else if ("DONE".equals(target)) {
            v.setEndAt(now);
        }
        v.setStatus(target);
        v.setUpdatedAt(now);
        visitMapper.updateById(v);
        return v;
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
