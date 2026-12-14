package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.common.BizException;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.AppointmentLog;
import com.chiyu.domain.Chair;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.DoctorShift;
import com.chiyu.dto.OpsCommands.AppointmentCommand;
import com.chiyu.dto.OpsCommands.AppointmentStatusCommand;
import com.chiyu.dto.OpsCommands.RescheduleCommand;
import com.chiyu.dto.OpsCommands.ShiftCommand;
import com.chiyu.dto.OpsCommands.VisitProfileCommand;
import com.chiyu.repository.AppointmentLogMapper;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.ChairMapper;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.DoctorMapper;
import com.chiyu.repository.DoctorShiftMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 预约排班与改约。
 * <p>
 * 三条硬约束：
 * <ol>
 *   <li>号源必须落在医生班次（或医生静态出诊日）内，停诊时段不可约；</li>
 *   <li>同一医生同一日期同一时间只允许一条有效预约，冲突直接拒绝；</li>
 *   <li>改约不覆盖原单——原单置 RESCHEDULED，新单落库，轨迹写 appointment_log。</li>
 * </ol>
 *
 * <p>跨门店支持：医生归属门店可能与当前 TenantContext 不同（商户管理员管多家店时常见），
 * {@link #requireActiveDoctor(Long)} 会跨门店查医生并校验授权；
 * 排班/预约记录使用医生的 actual tenant_id 落库，保证数据归属正确。
 */
@Service
public class ScheduleService {

    private static final Set<String> ACTIVE = Set.of("CONFIRMED", "ARRIVED");
    private static final Set<Integer> SLOT_MINUTES = Set.of(15, 20, 30, 60);
    /** v41 就诊类型：初诊 / 复诊 */
    private static final Set<String> VISIT_TYPES = Set.of("FIRST", "REVISIT");

    private final DoctorShiftMapper shiftMapper;
    private final DoctorMapper doctorMapper;
    private final AppointmentMapper appointmentMapper;
    private final AppointmentLogMapper logMapper;
    private final ClinicPatientMapper patientMapper;
    private final ChairMapper chairMapper;
    private final ChairService chairService;

    public ScheduleService(DoctorShiftMapper shiftMapper, DoctorMapper doctorMapper,
                           AppointmentMapper appointmentMapper, AppointmentLogMapper logMapper,
                           ClinicPatientMapper patientMapper, ChairMapper chairMapper,
                           ChairService chairService) {
        this.shiftMapper = shiftMapper;
        this.doctorMapper = doctorMapper;
        this.appointmentMapper = appointmentMapper;
        this.logMapper = logMapper;
        this.patientMapper = patientMapper;
        this.chairMapper = chairMapper;
        this.chairService = chairService;
    }

    public List<DoctorShift> shifts(LocalDate from, LocalDate to, Long doctorId) {
        return shiftMapper.selectList(new LambdaQueryWrapper<DoctorShift>()
                .ge(from != null, DoctorShift::getShiftDate, from)
                .le(to != null, DoctorShift::getShiftDate, to)
                .eq(doctorId != null, DoctorShift::getDoctorId, doctorId)
                .orderByAsc(DoctorShift::getShiftDate, DoctorShift::getStartTime));
    }

    @Transactional
    public DoctorShift saveShift(ShiftCommand cmd) {
        Doctor doctor = requireActiveDoctor(cmd.doctorId());
        LocalDate date = cmd.date();
        if (date == null) {
            throw new BizException(400, "出诊日期不能为空");
        }
        String start = OpsSupport.requireTime(cmd.startTime(), "开始时间");
        String end = cmd.endTime() == null ? null : OpsSupport.requireTime(cmd.endTime(), "结束时间");
        if (end != null && !LocalTime.parse(end).isAfter(LocalTime.parse(start))) {
            throw new BizException(400, "结束时间必须晚于开始时间");
        }
        Integer minutes = cmd.slotMinutes() == null ? 30 : cmd.slotMinutes();
        if (!SLOT_MINUTES.contains(minutes)) {
            throw new BizException(400, "号源粒度只能是 15/20/30/60 分钟");
        }
        String status = cmd.status() == null ? "NORMAL" : cmd.status();
        if (!Set.of("NORMAL", "OFF").contains(status)) {
            throw new BizException(400, "班次状态只能是 NORMAL 或 OFF");
        }
        if ("OFF".equals(status) && activeCount(cmd.doctorId(), date, start, null) > 0) {
            throw new BizException(40910, "该时段已有有效预约，请先改约或取消后再停诊");
        }
        // v41 椅位：可空。非空时校验启用状态，并做「同一把椅位同一时刻不能被两位医生同时占用」的前置提示。
        // 这是应用层校验，不是数据库唯一键——按计划，椅位暂不纳入 uk_shift_slot，
        // 否则会放宽「同医同时段唯一」这条更关键的约束，后续确有并行需求可单独放开此处。
        Long chairId = cmd.chairId();
        if (chairId != null) {
            chairService.requireActive(chairId);
            Long clash = shiftMapper.selectCount(new LambdaQueryWrapper<DoctorShift>()
                    .eq(DoctorShift::getShiftDate, date)
                    .eq(DoctorShift::getStartTime, start)
                    .eq(DoctorShift::getChairId, chairId)
                    .ne(DoctorShift::getDoctorId, cmd.doctorId()));
            if (clash != null && clash > 0) {
                throw new BizException(40918, "该椅位在 " + start + " 已被其他医生占用，请换椅位或改时间");
            }
        }

        // 排班归属门店 = 医生归属门店（可能与当前 TenantContext 不同）
        Long storeId = doctor.getTenantId();
        DoctorShift shift = shiftMapper.selectOne(new LambdaQueryWrapper<DoctorShift>()
                .eq(DoctorShift::getDoctorId, cmd.doctorId())
                .eq(DoctorShift::getShiftDate, date)
                .eq(DoctorShift::getStartTime, start));
        boolean create = shift == null;
        if (create) {
            shift = new DoctorShift();
            shift.setTenantId(storeId);
            shift.setCreatedAt(LocalDateTime.now());
        }
        shift.setDoctorId(cmd.doctorId());
        shift.setDoctorName(OpsSupport.trimToNull(cmd.doctorName()) == null
                ? doctor.getName() : cmd.doctorName());
        shift.setShiftDate(date);
        shift.setStartTime(start);
        shift.setEndTime(end);
        shift.setSlotMinutes(minutes);
        shift.setStatus(status);
        shift.setReason(OpsSupport.trimToNull(cmd.reason()));
        shift.setChairId(chairId);
        // 手工保存的班次不挂模板；模板生成的班次由 ShiftTemplateService 自己写入 templateId
        shift.setCreatedBy(OpsSupport.operator());
        shift.setUpdatedAt(LocalDateTime.now());
        if (create) {
            shiftMapper.insert(shift);
        } else {
            shiftMapper.updateById(shift);
        }
        return shift;
    }

    @Transactional
    public void deleteShift(Long id) {
        DoctorShift shift = shiftMapper.selectById(id);
        if (shift == null) {
            throw new BizException(40401, "班次不存在");
        }
        if (shift.getShiftDate().isAfter(LocalDate.now())
                && activeCount(shift.getDoctorId(), shift.getShiftDate(), shift.getStartTime(), null) > 0) {
            throw new BizException(40910, "该时段已有有效预约，不能删除班次");
        }
        shiftMapper.deleteById(id);
    }

    /** 日历视图：每天每医生每个号格 + 占用状态；无显式班次时回退医生的静态出诊配置。 */
    public List<Map<String, Object>> calendar(LocalDate date, Long doctorId) {
        LocalDate day = date == null ? LocalDate.now() : date;
        List<Doctor> doctors;
        // 有多店授权时跨门店拿全部在职医生，否则走当前租户隔离查询
        if (AuthContext.get() != null && AuthContext.require().tenantIds().size() > 1) {
            doctors = doctorMapper.selectActiveByTenants(
                    new ArrayList<>(AuthContext.require().tenantIds()));
            if (doctorId != null) {
                doctors = doctors.stream().filter(d -> d.getId().equals(doctorId)).toList();
            }
        } else {
            doctors = doctorMapper.selectList(new LambdaQueryWrapper<Doctor>()
                    .eq(doctorId != null, Doctor::getId, doctorId)
                    .eq(Doctor::getStatus, 1)
                    .orderByAsc(Doctor::getId));
        }
        List<DoctorShift> shifts = shifts(day, day, null);
        Map<Long, DoctorShift> shiftByDoctor = shifts.stream()
                .collect(Collectors.toMap(DoctorShift::getDoctorId, s -> s, (a, b) -> a));
        List<Appointment> booked = appointmentMapper.selectList(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getAppointDate, day)
                .in(Appointment::getStatus, ACTIVE));

        List<Map<String, Object>> result = new ArrayList<>();
        for (Doctor doctor : doctors) {
            DoctorShift shift = shiftByDoctor.get(doctor.getId());
            boolean off = shift != null && "OFF".equals(shift.getStatus());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("doctorId", doctor.getId());
            row.put("storeId", doctor.getTenantId());
            row.put("doctorCode", doctor.getCode());
            row.put("doctorName", doctor.getName());
            row.put("title", doctor.getTitle());
            row.put("off", off);
            // v41：把班次椅位带出来，医生视图也能看到「今天在几号椅」
            row.put("chairId", shift == null ? null : shift.getChairId());
            row.put("slots", off ? List.of() : slots(doctor, shift, day, booked));
            result.add(row);
        }
        return result;
    }

    /**
     * 椅位视图（v41）：<b>行 = 时段，列 = 椅位</b>，对齐 OpenDentist 的 operatories-as-columns 范式。
     * <p>
     * 与医生视图共用同一批号格数据，只是换了透视维度：
     * 同一个时段在椅位列上显示「哪把椅、谁、什么患者」，前台看的是「椅位空不空」，
     * 而不是「某位医生有没有空」。
     * <p>
     * 单元格状态：
     * <ul>
     *   <li>{@code BOOKED}：该椅位该时段已有有效预约；</li>
     *   <li>{@code FREE}：该椅位该时段有班次覆盖，可约；</li>
     *   <li>{@code NONE}：该椅位该时段没有班次，不构成号源（不是「可约」）。</li>
     * </ul>
     * 未指定椅位的预约单独计数返回，避免这些单「凭空消失」在前台视野之外。
     */
    public Map<String, Object> calendarByChair(LocalDate date, Long chairId) {
        LocalDate day = date == null ? LocalDate.now() : date;
        List<Chair> chairs = chairMapper.selectList(new LambdaQueryWrapper<Chair>()
                .eq(chairId != null, Chair::getId, chairId)
                .eq(Chair::getStatus, 1)
                .orderByAsc(Chair::getSortNo)
                .orderByAsc(Chair::getCode));
        List<DoctorShift> shifts = shifts(day, day, null).stream()
                .filter(s -> "NORMAL".equals(s.getStatus()))
                .toList();
        List<Appointment> booked = appointmentMapper.selectList(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getAppointDate, day)
                .in(Appointment::getStatus, ACTIVE));

        // 时段行 = 当日全部正常班次的号格时间并集（有序去重），与医生视图同一口径
        Set<String> times = new TreeSet<>();
        for (DoctorShift shift : shifts) {
            times.addAll(shiftTimes(shift));
        }
        Map<Long, String> doctorNames = doctorNamesOf(shifts);

        List<Map<String, Object>> chairCols = new ArrayList<>();
        for (Chair chair : chairs) {
            Map<String, Object> col = new LinkedHashMap<>();
            col.put("chairId", chair.getId());
            col.put("code", chair.getCode());
            col.put("name", chair.getName());
            col.put("room", chair.getRoom());
            col.put("label", ChairService.label(chair));
            chairCols.add(col);
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (String time : times) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("time", time);
            List<Map<String, Object>> cells = new ArrayList<>();
            for (Chair chair : chairs) {
                Appointment occupied = booked.stream()
                        .filter(a -> chair.getId().equals(a.getChairId()) && time.equals(a.getAppointTime()))
                        .findFirst().orElse(null);
                boolean covered = shifts.stream().anyMatch(s -> chair.getId().equals(s.getChairId())
                        && shiftCovers(s, time));
                Map<String, Object> cell = new LinkedHashMap<>();
                cell.put("chairId", chair.getId());
                cell.put("status", occupied != null ? "BOOKED" : (covered ? "FREE" : "NONE"));
                cell.put("appointmentId", occupied == null ? null : occupied.getId());
                cell.put("patientName", occupied == null ? null : occupied.getPatientName());
                cell.put("doctorId", occupied == null ? null : occupied.getDoctorId());
                cell.put("doctorName", occupied == null ? null
                        : doctorNames.get(occupied.getDoctorId()));
                cell.put("queueNo", occupied == null ? null : occupied.getQueueNo());
                cells.add(cell);
            }
            row.put("cells", cells);
            rows.add(row);
        }

        long unassigned = booked.stream().filter(a -> a.getChairId() == null).count();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("view", "chair");
        result.put("date", day.toString());
        result.put("chairs", chairCols);
        result.put("rows", rows);
        result.put("unassigned", unassigned);
        return result;
    }

    private Map<Long, String> doctorNamesOf(List<DoctorShift> shifts) {
        Map<Long, String> names = new LinkedHashMap<>();
        for (DoctorShift shift : shifts) {
            if (shift.getDoctorId() != null && shift.getDoctorName() != null) {
                names.putIfAbsent(shift.getDoctorId(), shift.getDoctorName());
            }
        }
        return names;
    }

    /** 班次覆盖的号格时间；结束时间缺失时只保留开始时间一格，避免造出无边界的时段 */
    private List<String> shiftTimes(DoctorShift shift) {
        List<String> times = new ArrayList<>();
        if (shift.getStartTime() == null) {
            return times;
        }
        if (shift.getEndTime() == null) {
            times.add(shift.getStartTime());
            return times;
        }
        LocalTime cursor = LocalTime.parse(shift.getStartTime());
        LocalTime end = LocalTime.parse(shift.getEndTime());
        int step = shift.getSlotMinutes() == null || shift.getSlotMinutes() <= 0 ? 30 : shift.getSlotMinutes();
        while (cursor.isBefore(end)) {
            times.add(cursor.toString().substring(0, 5));
            cursor = cursor.plusMinutes(step);
        }
        return times;
    }

    private boolean shiftCovers(DoctorShift shift, String time) {
        return shiftTimes(shift).contains(time);
    }

    private List<Map<String, Object>> slots(Doctor doctor, DoctorShift shift, LocalDate day,
                                            List<Appointment> booked) {
        List<String> times = new ArrayList<>();
        if (shift != null && shift.getStartTime() != null && shift.getEndTime() != null) {
            // 与椅位视图共用同一套号格展开逻辑，避免两个视图的时段口径漂移
            times.addAll(shiftTimes(shift));
        } else if (doctor.getScheduleSlots() != null) {
            // 回退：沿用医生表里的静态时段池，并校验星期几出诊
            String weekday = String.valueOf(day.getDayOfWeek().getValue());
            if (doctor.getScheduleDays() != null
                    && Arrays.asList(doctor.getScheduleDays().split(",")).contains(weekday)) {
                times.addAll(Arrays.stream(doctor.getScheduleSlots().split(","))
                        .map(String::trim).filter(s -> !s.isEmpty()).toList());
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (String time : times) {
            Appointment occupied = booked.stream()
                    .filter(a -> doctor.getId().equals(a.getDoctorId()) && time.equals(a.getAppointTime()))
                    .findFirst().orElse(null);
            Map<String, Object> cell = new LinkedHashMap<>();
            cell.put("time", time);
            cell.put("status", occupied == null ? "FREE" : "BOOKED");
            cell.put("appointmentId", occupied == null ? null : occupied.getId());
            cell.put("patientName", occupied == null ? null : occupied.getPatientName());
            // 已约的格显示该预约实际占用的椅位；空闲格显示班次预设椅位，前台可直接据此安排
            cell.put("chairId", occupied == null
                    ? (shift == null ? null : shift.getChairId()) : occupied.getChairId());
            cell.put("queueNo", occupied == null ? null : occupied.getQueueNo());
            out.add(cell);
        }
        return out;
    }

    public List<Appointment> list(LocalDate from, LocalDate to, String status, Long doctorId) {
        return appointmentMapper.selectList(new LambdaQueryWrapper<Appointment>()
                .ge(from != null, Appointment::getAppointDate, from)
                .le(to != null, Appointment::getAppointDate, to)
                .eq(status != null && !status.isBlank(), Appointment::getStatus, status)
                .eq(doctorId != null, Appointment::getDoctorId, doctorId)
                .orderByAsc(Appointment::getAppointDate, Appointment::getAppointTime));
    }

    @Transactional
    public Appointment create(AppointmentCommand cmd) {
        Doctor doctor = requireActiveDoctor(cmd.doctorId());
        LocalDate date = cmd.date();
        if (date == null) {
            throw new BizException(400, "就诊日期不能为空");
        }
        String time = OpsSupport.requireTime(cmd.time(), "就诊时间");
        if (cmd.phone() != null && !cmd.phone().isBlank()
                && !cmd.phone().trim().matches("1[3-9]\\d{9}")) {
            throw new BizException(400, "手机号格式不正确，请输入 11 位大陆手机号");
        }
        // v41：初诊/复诊、预计时长、椅位。全部可空，未传时行为与 v40 一致。
        String visitType = normalizeVisitType(cmd.visitType());
        Integer estMinutes = normalizeEstMinutes(cmd.estMinutes());
        Long chairId = cmd.chairId();
        if (chairId != null) {
            chairService.requireActive(chairId);
            verifyChairAvailable(chairId, date, time, null);
        }
        verifySlotAvailable(cmd.doctorId(), date, time, null);

        // 预约归属门店 = 医生归属门店（必须一致）
        Appointment appointment = new Appointment();
        appointment.setTenantId(doctor.getTenantId());
        appointment.setDoctorId(cmd.doctorId());
        appointment.setPatientName(OpsSupport.requireText(cmd.patientName(), "患者姓名", 64));
        appointment.setPatientPhoneMasked(OpsSupport.maskPhone(cmd.phone()));
        appointment.setServiceName(OpsSupport.trimToNull(cmd.serviceName()));
        // 手工预约只登记姓名电话：能命中本店档案就把 patientId 带上，
        // 否则今日预约列表拿不到病历号，也没法一键签到。
        appointment.setPatientId(matchPatientId(cmd.patientName(), cmd.phone()));
        appointment.setAppointDate(date);
        appointment.setAppointTime(time);
        appointment.setIdempotencyKey("OPS-" + UUID.randomUUID());
        appointment.setStatus("CONFIRMED");
        appointment.setNotified(0);
        appointment.setVisitType(visitType);
        appointment.setEstMinutes(estMinutes);
        appointment.setChairId(chairId);
        appointment.setCreatedAt(LocalDateTime.now());
        appointment.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.insert(appointment);
        log(appointment.getId(), "CREATE", null, null, date, time, cmd.remark());
        return appointment;
    }

    @Transactional
    public Appointment reschedule(Long id, RescheduleCommand cmd) {
        Appointment old = mustAppointment(id);
        if (!"CONFIRMED".equals(old.getStatus())) {
            throw new BizException(40911, "只有已确认的预约可以改约");
        }
        LocalDate date = cmd.date();
        if (date == null) {
            throw new BizException(400, "新就诊日期不能为空");
        }
        String time = OpsSupport.requireTime(cmd.time(), "新就诊时间");
        if (date.equals(old.getAppointDate()) && time.equals(old.getAppointTime())) {
            throw new BizException(400, "新时段与原时段相同");
        }
        verifySlotAvailable(old.getDoctorId(), date, time, id);

        old.setStatus("RESCHEDULED");
        old.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(old);

        Appointment next = new Appointment();
        next.setTenantId(old.getTenantId());
        next.setSessionId(old.getSessionId());
        next.setPatientId(old.getPatientId());
        next.setPatientName(old.getPatientName());
        next.setPatientPhoneMasked(old.getPatientPhoneMasked());
        next.setDoctorId(old.getDoctorId());
        next.setServiceItemId(old.getServiceItemId());
        // 项目名称是快照字段，改约必须一并继承，否则新记录项目列变空
        next.setServiceName(old.getServiceName());
        next.setAppointDate(date);
        next.setAppointTime(time);
        next.setIdempotencyKey("OPS-" + UUID.randomUUID());
        next.setStatus("CONFIRMED");
        next.setNotified(0);
        // v41 字段是「这次就诊」的属性，改约只是换时间，必须一并继承；
        // 否则改约后初诊标记、预计时长、椅位全部丢失，初诊转化率统计直接失真。
        next.setVisitType(old.getVisitType() == null ? "FIRST" : old.getVisitType());
        next.setEstMinutes(old.getEstMinutes());
        next.setChairId(old.getChairId());
        next.setCreatedAt(LocalDateTime.now());
        next.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.insert(next);
        log(id, "RESCHEDULE", old.getAppointDate(), old.getAppointTime(), date, time, cmd.reason());
        log(next.getId(), "CREATE", null, null, date, time, "由预约 " + id + " 改约产生");
        return next;
    }

    /** 电话预约没有全局 patientId，用姓名 + 脱敏手机号找回本店档案；命中不了留空，由前台事后关联。 */
    private Long matchPatientId(String name, String phone) {
        String n = OpsSupport.trimToNull(name);
        String masked = OpsSupport.maskPhone(phone);
        if (n == null || masked == null) {
            return null;
        }
        ClinicPatient p = patientMapper.selectOne(new LambdaQueryWrapper<ClinicPatient>()
                .eq(ClinicPatient::getName, n)
                .eq(ClinicPatient::getPhoneMasked, masked)
                .eq(ClinicPatient::getDeleted, 0)
                .orderByAsc(ClinicPatient::getId)
                .last("LIMIT 1"));
        return p == null ? null : p.getId();
    }

    /**
     * 手工把预约挂到已有门诊档案上。
     * 今日预约列表「未关联档案」时由前台点选档案触发，关联后即可一键签到。
     */
    @Transactional
    public Appointment linkPatient(Long appointmentId, Long clinicPatientId) {
        Appointment a = mustAppointment(appointmentId);
        if (!ACTIVE.contains(a.getStatus())) {
            throw new BizException(400, "只有已确认的预约可以关联档案");
        }
        if (clinicPatientId == null) {
            throw new BizException(400, "请选择要关联的患者档案");
        }
        ClinicPatient p = patientMapper.selectById(clinicPatientId);
        if (p == null || (p.getDeleted() != null && p.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
        a.setPatientId(p.getId());
        a.setPatientName(p.getName());
        // 档案没存脱敏手机时保留预约原有号码，别把快照清空
        if (p.getPhoneMasked() != null) {
            a.setPatientPhoneMasked(p.getPhoneMasked());
        }
        a.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(a);
        log(appointmentId, "LINK", a.getAppointDate(), a.getAppointTime(),
                a.getAppointDate(), a.getAppointTime(), "关联门诊档案 " + p.getChartNo());
        return a;
    }

    /**
     * 更新预约的「就诊属性」（初诊/复诊、预计时长、椅位）。
     * <p>
     * 只允许改有效预约；椅位变更同样做占用前置校验（排除自身）。
     * 三个字段都可以单独提交：未提交的字段保持不变，{@code chairId=0} 表示清空椅位。
     */
    @Transactional
    public Appointment updateProfile(Long id, VisitProfileCommand cmd) {
        Appointment appointment = mustAppointment(id);
        if (!ACTIVE.contains(appointment.getStatus())) {
            throw new BizException(400, "只有已确认或已到店的预约可以修改就诊属性");
        }
        if (cmd == null) {
            throw new BizException(400, "缺少要修改的内容");
        }
        if (cmd.visitType() != null) {
            appointment.setVisitType(normalizeVisitType(cmd.visitType()));
        }
        if (cmd.estMinutes() != null) {
            appointment.setEstMinutes(normalizeEstMinutes(cmd.estMinutes()));
        }
        if (cmd.chairId() != null) {
            if (cmd.chairId() == 0L) {
                appointment.setChairId(null);
            } else {
                chairService.requireActive(cmd.chairId());
                verifyChairAvailable(cmd.chairId(), appointment.getAppointDate(),
                        appointment.getAppointTime(), appointment.getId());
                appointment.setChairId(cmd.chairId());
            }
        }
        appointment.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(appointment);
        log(id, "PROFILE", appointment.getAppointDate(), appointment.getAppointTime(),
                appointment.getAppointDate(), appointment.getAppointTime(),
                "就诊属性更新：" + (appointment.getVisitType() == null ? "-" : appointment.getVisitType()));
        return appointment;
    }

    @Transactional
    public Appointment cancel(Long id, String reason) {        Appointment appointment = mustAppointment(id);
        if (!"CONFIRMED".equals(appointment.getStatus())) {
            throw new BizException(40911, "只有已确认的预约可以取消");
        }
        appointment.setStatus("CANCELLED");
        appointment.setFailReason(OpsSupport.trimToNull(reason));
        appointment.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(appointment);
        log(id, "CANCEL", appointment.getAppointDate(), appointment.getAppointTime(), null, null, reason);
        return appointment;
    }

    @Transactional
    public Appointment changeStatus(Long id, AppointmentStatusCommand cmd) {
        Appointment appointment = mustAppointment(id);
        String target = cmd.status();
        boolean allowed = ("CONFIRMED".equals(appointment.getStatus())
                && Set.of("ARRIVED", "CANCELLED", "NO_SHOW").contains(target))
                || ("ARRIVED".equals(appointment.getStatus())
                && Set.of("COMPLETED", "NO_SHOW").contains(target));
        if (!allowed) {
            throw new BizException(40912, "预约状态不允许从 " + appointment.getStatus() + " 变为 " + target);
        }
        appointment.setStatus(target);
        appointment.setUpdatedAt(LocalDateTime.now());
        appointmentMapper.updateById(appointment);
        log(id, "STATUS", appointment.getAppointDate(), appointment.getAppointTime(), null, null, cmd.reason());
        return appointment;
    }

    public List<AppointmentLog> logs(Long appointmentId) {
        return logMapper.selectList(new LambdaQueryWrapper<AppointmentLog>()
                .eq(AppointmentLog::getAppointmentId, appointmentId)
                .orderByAsc(AppointmentLog::getId));
    }

    private void verifySlotAvailable(Long doctorId, LocalDate date, String time, Long excludeId) {
        DoctorShift shift = shiftMapper.selectOne(new LambdaQueryWrapper<DoctorShift>()
                .eq(DoctorShift::getDoctorId, doctorId)
                .eq(DoctorShift::getShiftDate, date)
                .eq(DoctorShift::getStartTime, time));
        if (shift != null && "OFF".equals(shift.getStatus())) {
            throw new BizException(40910, "该时段已停诊");
        }
        if (activeCount(doctorId, date, time, excludeId) > 0) {
            throw new BizException(40913, "该时段已被预约，请换一个时间");
        }
    }

    /**
     * 椅位占用校验（应用层前置提示，非数据库约束）。
     * <p>
     * 与班次同理：一把牙椅同一时刻只能服务一位患者。这里不建唯一键，
     * 是为了保留「未来多椅位并行/同椅加急」的调整空间，放开时只改这一处即可。
     */
    private void verifyChairAvailable(Long chairId, LocalDate date, String time, Long excludeId) {
        Long occupied = appointmentMapper.selectCount(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getChairId, chairId)
                .eq(Appointment::getAppointDate, date)
                .eq(Appointment::getAppointTime, time)
                .in(Appointment::getStatus, ACTIVE)
                .ne(excludeId != null, Appointment::getId, excludeId));
        if (occupied != null && occupied > 0) {
            throw new BizException(40919, "该椅位在 " + time + " 已被占用，请换椅位或改时间");
        }
    }

    /** 就诊类型：空 → FIRST；只允许 FIRST / REVISIT */
    private String normalizeVisitType(String raw) {
        String value = OpsSupport.trimToNull(raw);
        if (value == null) {
            return "FIRST";
        }
        String upper = value.toUpperCase(java.util.Locale.ROOT);
        if (!VISIT_TYPES.contains(upper)) {
            throw new BizException(400, "就诊类型只能是 FIRST（初诊）或 REVISIT（复诊）");
        }
        return upper;
    }

    /** 预计时长：可空；有值时限定 5–480 分钟，避免误填把排班表撑爆 */
    private Integer normalizeEstMinutes(Integer minutes) {
        if (minutes == null) {
            return null;
        }
        if (minutes < 5 || minutes > 480) {
            throw new BizException(400, "预计时长应在 5 到 480 分钟之间");
        }
        return minutes;
    }

    private long activeCount(Long doctorId, LocalDate date, String time, Long excludeId) {
        return appointmentMapper.selectCount(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getDoctorId, doctorId)
                .eq(Appointment::getAppointDate, date)
                .eq(Appointment::getAppointTime, time)
                .in(Appointment::getStatus, ACTIVE)
                .ne(excludeId != null, Appointment::getId, excludeId));
    }

    /**
     * 取在职医生。
     * <p>
     * 跨门店安全查找：先尝试当前租户隔离查询（最快），查不到再跨门店查并按授权过滤。
     * 这样既保持了"单店场景"的租户安全，又解决了"多店授权"的查不到问题。
     */
    private Doctor requireActiveDoctor(Long doctorId) {
        if (doctorId == null) {
            throw new BizException(400, "请选择医生");
        }
        // 1. 先走正常租户隔离查询（绝大多数情况够用，且安全）
        Doctor doctor = doctorMapper.selectById(doctorId);

        // 2. 查不到且当前用户有多店授权 → 跨门店查
        if (doctor == null && AuthContext.get() != null) {
            Set<Long> allowedStores = AuthContext.require().tenantIds();
            if (allowedStores.size() > 1) {
                Doctor found = doctorMapper.selectByIdAnyTenant(doctorId);
                if (found != null && allowedStores.contains(found.getTenantId())) {
                    doctor = found;
                }
            }
        }

        if (doctor == null) {
            throw new BizException(40401, "医生不存在，请先在「医生管理」里添加");
        }
        if (doctor.getStatus() != null && doctor.getStatus() != 1) {
            throw new BizException(40401, "医生「" + doctor.getName() + "」已停用，请先在「医生管理」里启用");
        }
        return doctor;
    }

    private Appointment mustAppointment(Long id) {
        Appointment appointment = appointmentMapper.selectById(id);
        if (appointment == null) {
            throw new BizException(40401, "预约不存在");
        }
        return appointment;
    }

    private void log(Long appointmentId, String action, LocalDate fromDate, String fromTime,
                     LocalDate toDate, String toTime, String reason) {
        AppointmentLog entry = new AppointmentLog();
        entry.setTenantId(OpsSupport.tenant());
        entry.setAppointmentId(appointmentId);
        entry.setAction(action);
        entry.setFromDate(fromDate);
        entry.setFromTime(fromTime);
        entry.setToDate(toDate);
        entry.setToTime(toTime);
        entry.setReason(OpsSupport.trimToNull(reason));
        entry.setOperator(OpsSupport.operator());
        entry.setCreatedAt(LocalDateTime.now());
        logMapper.insert(entry);
    }
}
