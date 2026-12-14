package com.chiyu.attendance;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.AttendanceRecord;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.DoctorShift;
import com.chiyu.domain.Employee;
import com.chiyu.domain.EmployeeSchedule;
import com.chiyu.dto.AttendanceCommands.AttendanceCommand;
import com.chiyu.dto.AttendanceCommands.EmployeeCommand;
import com.chiyu.dto.AttendanceCommands.ScheduleBatchCommand;
import com.chiyu.repository.AttendanceRecordMapper;
import com.chiyu.repository.DoctorMapper;
import com.chiyu.repository.DoctorShiftMapper;
import com.chiyu.repository.EmployeeMapper;
import com.chiyu.repository.EmployeeScheduleMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 考勤排班（迁移自「智齿云」employees / employee_schedules / attendance）。
 * <p>
 * 口径：
 * <ul>
 *   <li>打卡必须基于当天排班 —— 没排班不能打卡，避免出现无依据的工时；</li>
 *   <li>同一天多班次时，以最早上班、最晚下班作为迟到/早退基准；</li>
 *   <li>迟到、早退、工时按分钟计算，补录标记 MANUAL 与真实打卡区分；</li>
 *   <li>「缺卡」= 已过去且已排班但没有考勤记录，不伪造 ABSENT 记录，统计里单独提示。</li>
 * </ul>
 */
@Service
public class AttendanceService {

    private static final Map<String, LocalTime[]> SHIFTS = new LinkedHashMap<>();

    static {
        SHIFTS.put("早班", new LocalTime[]{LocalTime.of(8, 0), LocalTime.of(16, 0)});
        SHIFTS.put("中班", new LocalTime[]{LocalTime.of(12, 0), LocalTime.of(20, 0)});
        SHIFTS.put("晚班", new LocalTime[]{LocalTime.of(14, 0), LocalTime.of(22, 0)});
    }

    private static final Set<String> EMP_STATUS = Set.of("ACTIVE", "LEFT");

    private static final Set<String> ATT_STATUS = Set.of("NORMAL", "LATE", "EARLY", "LATE_EARLY",
            "ABSENT", "LEAVE", "MANUAL");

    private static final int MAX_LIST = 400;

    private final EmployeeMapper employeeMapper;
    private final EmployeeScheduleMapper scheduleMapper;
    private final AttendanceRecordMapper recordMapper;
    private final DoctorMapper doctorMapper;
    private final DoctorShiftMapper doctorShiftMapper;

    /** 考勤排班同步生成的医生出诊班次，用固定原因标记，删除时只回收自己生成的。 */
    private static final String DOCTOR_SYNC_REASON = "考勤排班同步";

    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    public AttendanceService(EmployeeMapper employeeMapper, EmployeeScheduleMapper scheduleMapper,
                             AttendanceRecordMapper recordMapper, DoctorMapper doctorMapper,
                             DoctorShiftMapper doctorShiftMapper) {
        this.employeeMapper = employeeMapper;
        this.scheduleMapper = scheduleMapper;
        this.recordMapper = recordMapper;
        this.doctorMapper = doctorMapper;
        this.doctorShiftMapper = doctorShiftMapper;
    }

    // ------------------------------------------------------------------ 员工

    public List<Employee> employees(String keyword, String status) {
        Long tenantId = TenantContext.require();
        String kw = trimToNull(keyword);
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !EMP_STATUS.contains(st)) {
            throw new BizException(400, "员工状态不合法");
        }
        LambdaQueryWrapper<Employee> w = new LambdaQueryWrapper<Employee>()
                .eq(Employee::getTenantId, tenantId);
        if (st != null) {
            w.eq(Employee::getStatus, st);
        }
        if (kw != null) {
            w.and(q -> q.like(Employee::getName, kw)
                    .or().like(Employee::getEmpNo, kw)
                    .or().like(Employee::getDepartment, kw)
                    .or().like(Employee::getPhone, kw));
        }
        w.orderByAsc(Employee::getEmpNo).last("LIMIT " + MAX_LIST);
        return employeeMapper.selectList(w);
    }

    @Transactional
    public Employee createEmployee(EmployeeCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少员工信息");
        }
        Long tenantId = TenantContext.require();
        String empNo = requireText(cmd.empNo(), "工号", 32);
        Long dup = employeeMapper.selectCount(new LambdaQueryWrapper<Employee>()
                .eq(Employee::getTenantId, tenantId)
                .eq(Employee::getEmpNo, empNo));
        if (dup != null && dup > 0) {
            throw new BizException(400, "工号 " + empNo + " 已存在");
        }
        Employee e = new Employee();
        e.setTenantId(tenantId);
        e.setEmpNo(empNo);
        e.setName(requireText(cmd.name(), "姓名", 64));
        e.setRole(trimToNull(cmd.role()));
        e.setDepartment(trimToNull(cmd.department()));
        validateDoctor(cmd.doctorId());
        e.setDoctorId(cmd.doctorId());
        e.setPhone(trimToNull(cmd.phone()));
        e.setStatus("LEFT".equalsIgnoreCase(cmd.status()) ? "LEFT" : "ACTIVE");
        e.setJoinDate(cmd.joinDate());
        e.setRemark(trimToNull(cmd.remark()));
        e.setCreatedAt(LocalDateTime.now());
        e.setUpdatedAt(LocalDateTime.now());
        employeeMapper.insert(e);
        return e;
    }

    @Transactional
    public Employee updateEmployee(Long id, EmployeeCommand cmd) {
        Employee e = requireEmployee(id, true);
        if (cmd == null) {
            throw new BizException(400, "缺少员工信息");
        }
        if (cmd.empNo() != null && !cmd.empNo().isBlank()) {
            String empNo = requireText(cmd.empNo(), "工号", 32);
            Long dup = employeeMapper.selectCount(new LambdaQueryWrapper<Employee>()
                    .eq(Employee::getTenantId, e.getTenantId())
                    .eq(Employee::getEmpNo, empNo)
                    .ne(Employee::getId, e.getId()));
            if (dup != null && dup > 0) {
                throw new BizException(400, "工号 " + empNo + " 已被其他员工使用");
            }
            e.setEmpNo(empNo);
        }
        if (cmd.name() != null && !cmd.name().isBlank()) {
            e.setName(requireText(cmd.name(), "姓名", 64));
        }
        if (cmd.role() != null) {
            e.setRole(trimToNull(cmd.role()));
        }
        if (cmd.department() != null) {
            e.setDepartment(trimToNull(cmd.department()));
        }
        if (cmd.doctorId() != null) {
            validateDoctor(cmd.doctorId());
            e.setDoctorId(cmd.doctorId());
        }
        if (cmd.phone() != null) {
            e.setPhone(trimToNull(cmd.phone()));
        }
        if (cmd.status() != null && !cmd.status().isBlank()) {
            String st = cmd.status().trim().toUpperCase(Locale.ROOT);
            if (!EMP_STATUS.contains(st)) {
                throw new BizException(400, "员工状态只能是 ACTIVE 或 LEFT");
            }
            e.setStatus(st);
        }
        if (cmd.joinDate() != null) {
            e.setJoinDate(cmd.joinDate());
        }
        if (cmd.remark() != null) {
            e.setRemark(trimToNull(cmd.remark()));
        }
        e.setUpdatedAt(LocalDateTime.now());
        employeeMapper.updateById(e);
        return e;
    }

    // ------------------------------------------------------------------ 排班

    public List<EmployeeSchedule> schedules(String month, LocalDate from, LocalDate to, Long employeeId) {
        Long tenantId = TenantContext.require();
        LocalDate start = from;
        LocalDate end = to;
        if (month != null && !month.isBlank()) {
            YearMonth ym = parseMonth(month);
            start = ym.atDay(1);
            end = ym.atEndOfMonth();
        }
        if (start == null || end == null) {
            YearMonth ym = YearMonth.now();
            start = ym.atDay(1);
            end = ym.atEndOfMonth();
        }
        if (end.isBefore(start)) {
            throw new BizException(400, "结束日期不能早于开始日期");
        }
        if (start.plusYears(1).isBefore(end)) {
            throw new BizException(400, "一次最多查询一年排班");
        }
        LambdaQueryWrapper<EmployeeSchedule> w = new LambdaQueryWrapper<EmployeeSchedule>()
                .eq(EmployeeSchedule::getTenantId, tenantId)
                .between(EmployeeSchedule::getWorkDate, start, end)
                .eq(employeeId != null, EmployeeSchedule::getEmployeeId, employeeId)
                .orderByAsc(EmployeeSchedule::getWorkDate)
                .orderByAsc(EmployeeSchedule::getStartTime)
                .last("LIMIT 3000");
        return scheduleMapper.selectList(w);
    }

    public record BatchResult(int created, int skipped) {
    }

    @Transactional
    public BatchResult batchSchedule(ScheduleBatchCommand cmd) {
        if (cmd == null || cmd.employeeIds() == null || cmd.employeeIds().isEmpty()) {
            throw new BizException(400, "请选择要排班的员工");
        }
        if (cmd.employeeIds().size() > 100) {
            throw new BizException(400, "一次最多为 100 名员工排班");
        }
        if (cmd.from() == null || cmd.to() == null) {
            throw new BizException(400, "请选择排班日期区间");
        }
        if (cmd.to().isBefore(cmd.from())) {
            throw new BizException(400, "结束日期不能早于开始日期");
        }
        if (cmd.from().plusDays(92).isBefore(cmd.to())) {
            throw new BizException(400, "一次最多排 3 个月的班");
        }
        String shift = cmd.shift() == null || cmd.shift().isBlank() ? "早班" : cmd.shift().trim();
        LocalTime start = cmd.startTime();
        LocalTime end = cmd.endTime();
        if (start == null || end == null) {
            LocalTime[] preset = SHIFTS.get(shift);
            if (preset == null) {
                throw new BizException(400, "自定义班次要填写上下班时间");
            }
            start = preset[0];
            end = preset[1];
        }
        if (!start.isBefore(end)) {
            throw new BizException(400, "上班时间必须早于下班时间");
        }
        Long tenantId = TenantContext.require();

        List<Employee> emps = new ArrayList<>();
        for (Long id : cmd.employeeIds()) {
            Employee e = requireEmployee(id, false);
            if (!"ACTIVE".equals(e.getStatus())) {
                throw new BizException(400, "员工 " + e.getName() + " 已离职，不能排班");
            }
            emps.add(e);
        }

        Set<String> existing = new HashSet<>();
        scheduleMapper.selectList(new LambdaQueryWrapper<EmployeeSchedule>()
                        .eq(EmployeeSchedule::getTenantId, tenantId)
                        .between(EmployeeSchedule::getWorkDate, cmd.from(), cmd.to())
                        .eq(EmployeeSchedule::getShift, shift))
                .forEach(s -> existing.add(s.getEmployeeId() + "|" + s.getWorkDate()));

        int created = 0;
        int skipped = 0;
        boolean workdayOnly = Boolean.TRUE.equals(cmd.workdayOnly());
        for (LocalDate d = cmd.from(); !d.isAfter(cmd.to()); d = d.plusDays(1)) {
            if (workdayOnly && isWeekend(d)) {
                continue;
            }
            for (Employee e : emps) {
                String key = e.getId() + "|" + d;
                if (existing.contains(key)) {
                    skipped++;
                    continue;
                }
                EmployeeSchedule s = new EmployeeSchedule();
                s.setTenantId(tenantId);
                s.setEmployeeId(e.getId());
                s.setWorkDate(d);
                s.setShift(shift);
                s.setStartTime(start);
                s.setEndTime(end);
                s.setDepartment(e.getDepartment());
                s.setRemark(trimToNull(cmd.remark()));
                s.setCreatedAt(LocalDateTime.now());
                s.setUpdatedAt(LocalDateTime.now());
                scheduleMapper.insert(s);
                syncDoctorShift(e, d, start, end);
                existing.add(key);
                created++;
            }
        }
        return new BatchResult(created, skipped);
    }

    @Transactional
    public void deleteSchedule(Long id) {
        EmployeeSchedule s = scheduleMapper.selectById(id);
        if (s == null || !TenantContext.require().equals(s.getTenantId())) {
            throw new BizException(404, "排班记录不存在");
        }
        if (s.getWorkDate().isBefore(LocalDate.now())) {
            throw new BizException(400, "历史排班不允许删除，避免考勤口径被改写");
        }
        scheduleMapper.deleteById(id);
        removeSyncedDoctorShift(s);
    }

    /** 员工关联了医生档案时，排班同步生成医生出诊班次（已有班次不覆盖，尊重人工排班）。 */
    private void syncDoctorShift(Employee e, LocalDate date, LocalTime start, LocalTime end) {
        if (e.getDoctorId() == null) {
            return;
        }
        Long exists = doctorShiftMapper.selectCount(new LambdaQueryWrapper<DoctorShift>()
                .eq(DoctorShift::getTenantId, e.getTenantId())
                .eq(DoctorShift::getDoctorId, e.getDoctorId())
                .eq(DoctorShift::getShiftDate, date));
        if (exists != null && exists > 0) {
            return;
        }
        Doctor doctor = doctorMapper.selectById(e.getDoctorId());
        DoctorShift ds = new DoctorShift();
        ds.setTenantId(e.getTenantId());
        ds.setDoctorId(e.getDoctorId());
        ds.setDoctorName(doctor == null ? e.getName() : doctor.getName());
        ds.setShiftDate(date);
        ds.setStartTime(start.format(HHMM));
        ds.setEndTime(end.format(HHMM));
        ds.setSlotMinutes(15);
        ds.setStatus("NORMAL");
        ds.setReason(DOCTOR_SYNC_REASON);
        ds.setCreatedBy("考勤排班");
        ds.setCreatedAt(LocalDateTime.now());
        ds.setUpdatedAt(LocalDateTime.now());
        doctorShiftMapper.insert(ds);
    }

    /** 只回收考勤同步生成的出诊班次，人工维护的医生排班不动。 */
    private void removeSyncedDoctorShift(EmployeeSchedule s) {
        Employee e = employeeMapper.selectById(s.getEmployeeId());
        if (e == null || e.getDoctorId() == null) {
            return;
        }
        doctorShiftMapper.delete(new LambdaQueryWrapper<DoctorShift>()
                .eq(DoctorShift::getTenantId, s.getTenantId())
                .eq(DoctorShift::getDoctorId, e.getDoctorId())
                .eq(DoctorShift::getShiftDate, s.getWorkDate())
                .eq(DoctorShift::getReason, DOCTOR_SYNC_REASON));
    }

    private void validateDoctor(Long doctorId) {
        if (doctorId == null) {
            return;
        }
        Doctor d = doctorMapper.selectById(doctorId);
        if (d == null || !TenantContext.require().equals(d.getTenantId())) {
            throw new BizException(400, "关联医生不存在或不属于当前门店");
        }
    }

    // ------------------------------------------------------------------ 考勤

    public List<AttendanceRecord> records(LocalDate from, LocalDate to, Long employeeId, String status) {
        Long tenantId = TenantContext.require();
        LocalDate start = from == null ? LocalDate.now().withDayOfMonth(1) : from;
        LocalDate end = to == null ? start.plusMonths(1).minusDays(1) : to;
        if (end.isBefore(start)) {
            throw new BizException(400, "结束日期不能早于开始日期");
        }
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        LambdaQueryWrapper<AttendanceRecord> w = new LambdaQueryWrapper<AttendanceRecord>()
                .eq(AttendanceRecord::getTenantId, tenantId)
                .between(AttendanceRecord::getWorkDate, start, end)
                .eq(employeeId != null, AttendanceRecord::getEmployeeId, employeeId);
        if (st != null) {
            if (!ATT_STATUS.contains(st)) {
                throw new BizException(400, "考勤状态不合法");
            }
            w.eq(AttendanceRecord::getStatus, st);
        }
        w.orderByDesc(AttendanceRecord::getWorkDate)
                .orderByDesc(AttendanceRecord::getClockIn)
                .last("LIMIT " + MAX_LIST);
        return recordMapper.selectList(w);
    }

    /** 打卡基准：最早上班、最晚下班；当天没有排班直接拒绝。 */
    private LocalTime[] baseShift(Long employeeId, LocalDate date) {
        List<EmployeeSchedule> list = scheduleMapper.selectList(new LambdaQueryWrapper<EmployeeSchedule>()
                .eq(EmployeeSchedule::getTenantId, TenantContext.require())
                .eq(EmployeeSchedule::getEmployeeId, employeeId)
                .eq(EmployeeSchedule::getWorkDate, date));
        if (list.isEmpty()) {
            return null;
        }
        LocalTime start = list.get(0).getStartTime();
        LocalTime end = list.get(0).getEndTime();
        for (EmployeeSchedule s : list) {
            if (s.getStartTime().isBefore(start)) {
                start = s.getStartTime();
            }
            if (s.getEndTime().isAfter(end)) {
                end = s.getEndTime();
            }
        }
        return new LocalTime[]{start, end};
    }

    @Transactional
    public AttendanceRecord clockIn(Long employeeId, LocalDateTime at, String operator) {
        Employee e = requireEmployee(employeeId, false);
        if (!"ACTIVE".equals(e.getStatus())) {
            throw new BizException(400, "员工已离职，不能打卡");
        }
        LocalDateTime time = at == null ? LocalDateTime.now() : at;
        LocalDate date = time.toLocalDate();
        LocalTime[] base = baseShift(employeeId, date);
        if (base == null) {
            throw new BizException(400, "今天没有排班，请先排班或使用手工补录");
        }
        AttendanceRecord record = findRecord(employeeId, date);
        if (record != null && record.getClockIn() != null) {
            throw new BizException(400, "今天已经打过上班卡（"
                    + record.getClockIn().toLocalTime().withNano(0) + "），请勿重复打卡");
        }
        if (record != null && "LEAVE".equals(record.getStatus())) {
            throw new BizException(400, "今天登记为请假，无需打卡");
        }
        int late = 0;
        if (time.toLocalTime().isAfter(base[0])) {
            late = (int) Duration.between(base[0], time.toLocalTime()).toMinutes();
        }
        if (record == null) {
            record = new AttendanceRecord();
            record.setTenantId(e.getTenantId());
            record.setEmployeeId(employeeId);
            record.setWorkDate(date);
            record.setSource("WEB");
            record.setCreatedAt(LocalDateTime.now());
        }
        record.setClockIn(time);
        record.setLateMinutes(late);
        record.setStatus(late > 0 ? "LATE" : "NORMAL");
        record.setCreatedBy(operator);
        record.setUpdatedAt(LocalDateTime.now());
        if (record.getId() == null) {
            recordMapper.insert(record);
        } else {
            recordMapper.updateById(record);
        }
        return record;
    }

    @Transactional
    public AttendanceRecord clockOut(Long employeeId, LocalDateTime at, String operator) {
        Employee e = requireEmployee(employeeId, false);
        LocalDateTime time = at == null ? LocalDateTime.now() : at;
        LocalDate date = time.toLocalDate();
        AttendanceRecord record = findRecord(employeeId, date);
        if (record == null || record.getClockIn() == null) {
            throw new BizException(400, "还没有上班打卡记录，不能打下班卡");
        }
        if (record.getClockOut() != null) {
            throw new BizException(400, "今天已经打过下班卡（"
                    + record.getClockOut().toLocalTime().withNano(0) + "）");
        }
        LocalTime[] base = baseShift(employeeId, date);
        int early = 0;
        if (base != null && time.toLocalTime().isBefore(base[1])) {
            early = (int) Duration.between(time.toLocalTime(), base[1]).toMinutes();
        }
        int late = record.getLateMinutes() == null ? 0 : record.getLateMinutes();
        long minutes = Duration.between(record.getClockIn(), time).toMinutes();
        record.setClockOut(time);
        record.setEarlyMinutes(early);
        record.setWorkMinutes((int) Math.max(0, minutes));
        record.setStatus(late > 0 && early > 0 ? "LATE_EARLY"
                : (late > 0 ? "LATE" : (early > 0 ? "EARLY" : "NORMAL")));
        record.setCreatedBy(operator);
        record.setUpdatedAt(LocalDateTime.now());
        recordMapper.updateById(record);
        return record;
    }

    /** 手工补录：同一天重复补录直接覆盖，来源标记 MANUAL。 */
    @Transactional
    public AttendanceRecord manual(AttendanceCommand cmd, String operator) {
        if (cmd == null || cmd.employeeId() == null || cmd.workDate() == null) {
            throw new BizException(400, "请选择员工与考勤日期");
        }
        Employee e = requireEmployee(cmd.employeeId(), true);
        String status = cmd.status() == null || cmd.status().isBlank()
                ? "MANUAL" : cmd.status().trim().toUpperCase(Locale.ROOT);
        if (!ATT_STATUS.contains(status)) {
            throw new BizException(400, "考勤状态不合法");
        }
        if (cmd.clockIn() != null && cmd.clockOut() != null
                && cmd.clockOut().isBefore(cmd.clockIn())) {
            throw new BizException(400, "下班时间不能早于上班时间");
        }
        AttendanceRecord record = findRecord(cmd.employeeId(), cmd.workDate());
        if (record == null) {
            record = new AttendanceRecord();
            record.setTenantId(e.getTenantId());
            record.setEmployeeId(cmd.employeeId());
            record.setWorkDate(cmd.workDate());
            record.setCreatedAt(LocalDateTime.now());
        }
        record.setClockIn(cmd.clockIn());
        record.setClockOut(cmd.clockOut());
        record.setStatus(status);
        record.setSource("MANUAL");
        record.setRemark(trimToNull(cmd.remark()));
        record.setCreatedBy(operator);
        record.setLateMinutes(0);
        record.setEarlyMinutes(0);
        record.setWorkMinutes(0);
        if (cmd.clockIn() != null && cmd.clockOut() != null) {
            record.setWorkMinutes((int) Math.max(0,
                    Duration.between(cmd.clockIn(), cmd.clockOut()).toMinutes()));
        }
        record.setUpdatedAt(LocalDateTime.now());
        if (record.getId() == null) {
            recordMapper.insert(record);
        } else {
            recordMapper.updateById(record);
        }
        return record;
    }

    private AttendanceRecord findRecord(Long employeeId, LocalDate date) {
        return recordMapper.selectOne(new LambdaQueryWrapper<AttendanceRecord>()
                .eq(AttendanceRecord::getTenantId, TenantContext.require())
                .eq(AttendanceRecord::getEmployeeId, employeeId)
                .eq(AttendanceRecord::getWorkDate, date)
                .last("LIMIT 1"));
    }

    // ------------------------------------------------------------------ 统计

    public record AttendanceStats(int employeeCount, int scheduledDays, long todayScheduled,
                                  long todayClocked, long monthLate, long monthEarly,
                                  long monthAbsent, long monthMissing, long monthWorkHours) {
    }

    public AttendanceStats stats(String month) {
        Long tenantId = TenantContext.require();
        YearMonth ym = month == null || month.isBlank() ? YearMonth.now() : parseMonth(month);
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();
        LocalDate today = LocalDate.now();

        int employeeCount = Math.toIntExact(employeeMapper.selectCount(new LambdaQueryWrapper<Employee>()
                .eq(Employee::getTenantId, tenantId).eq(Employee::getStatus, "ACTIVE")));

        List<EmployeeSchedule> schedules = scheduleMapper.selectList(new LambdaQueryWrapper<EmployeeSchedule>()
                .eq(EmployeeSchedule::getTenantId, tenantId)
                .between(EmployeeSchedule::getWorkDate, start, end)
                .last("LIMIT 5000"));
        Set<LocalDate> days = new HashSet<>();
        Set<String> scheduledKeys = new HashSet<>();
        Set<Long> todayEmployees = new HashSet<>();
        for (EmployeeSchedule s : schedules) {
            days.add(s.getWorkDate());
            scheduledKeys.add(s.getEmployeeId() + "|" + s.getWorkDate());
            if (today.equals(s.getWorkDate())) {
                todayEmployees.add(s.getEmployeeId());
            }
        }

        List<AttendanceRecord> records = recordMapper.selectList(new LambdaQueryWrapper<AttendanceRecord>()
                .eq(AttendanceRecord::getTenantId, tenantId)
                .between(AttendanceRecord::getWorkDate, start, end)
                .last("LIMIT 5000"));
        long late = 0;
        long early = 0;
        long absent = 0;
        long minutes = 0;
        long todayClocked = 0;
        Set<String> clockedKeys = new HashSet<>();
        for (AttendanceRecord r : records) {
            if ("LATE".equals(r.getStatus()) || "LATE_EARLY".equals(r.getStatus())) {
                late++;
            }
            if ("EARLY".equals(r.getStatus()) || "LATE_EARLY".equals(r.getStatus())) {
                early++;
            }
            if ("ABSENT".equals(r.getStatus())) {
                absent++;
            }
            minutes += r.getWorkMinutes() == null ? 0 : r.getWorkMinutes();
            if (r.getClockIn() != null) {
                clockedKeys.add(r.getEmployeeId() + "|" + r.getWorkDate());
                if (today.equals(r.getWorkDate())) {
                    todayClocked++;
                }
            }
        }
        long missing = 0;
        for (String key : scheduledKeys) {
            String[] parts = key.split("\\|");
            LocalDate d = LocalDate.parse(parts[1]);
            if (!d.isBefore(today) && !d.equals(today)) {
                continue;
            }
            if (!clockedKeys.contains(key)) {
                missing++;
            }
        }
        return new AttendanceStats(employeeCount, days.size(), todayEmployees.size(), todayClocked,
                late, early, absent, missing, minutes / 60);
    }

    // ------------------------------------------------------------------ 公共

    private Employee requireEmployee(Long id, boolean allowLeft) {
        if (id == null) {
            throw new BizException(400, "缺少员工 ID");
        }
        Employee e = employeeMapper.selectById(id);
        if (e == null || !TenantContext.require().equals(e.getTenantId())) {
            throw new BizException(404, "员工不存在");
        }
        if (!allowLeft && !"ACTIVE".equals(e.getStatus())) {
            throw new BizException(400, "员工 " + e.getName() + " 已离职");
        }
        return e;
    }

    private YearMonth parseMonth(String month) {
        try {
            return YearMonth.parse(month.trim());
        } catch (RuntimeException e) {
            throw new BizException(400, "月份格式应为 YYYY-MM，例如 2026-08");
        }
    }

    private boolean isWeekend(LocalDate d) {
        return d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    private String requireText(String value, String label, int max) {
        String v = trimToNull(value);
        if (v == null) {
            throw new BizException(400, "请填写" + label);
        }
        if (v.length() > max) {
            throw new BizException(400, label + "不能超过 " + max + " 字");
        }
        return v;
    }

    private String trimToNull(String v) {
        if (v == null) {
            return null;
        }
        String t = v.trim();
        return t.isEmpty() ? null : t;
    }
}
