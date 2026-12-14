package com.chiyu.api;

import com.chiyu.attendance.AttendanceService;
import com.chiyu.attendance.AttendanceService.AttendanceStats;
import com.chiyu.attendance.AttendanceService.BatchResult;
import com.chiyu.audit.Audited;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.AttendanceRecord;
import com.chiyu.domain.Employee;
import com.chiyu.domain.EmployeeSchedule;
import com.chiyu.dto.AttendanceCommands.AttendanceCommand;
import com.chiyu.dto.AttendanceCommands.EmployeeCommand;
import com.chiyu.dto.AttendanceCommands.ScheduleBatchCommand;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 考勤排班：员工档案、排班表、打卡与统计。 */
@Tag(name = "考勤排班")
@RestController
@RequestMapping("/api/v1/clinic/attendance")
public class AttendanceController {

    private final AttendanceService service;

    public AttendanceController(AttendanceService service) {
        this.service = service;
    }

    private String operator() {
        AuthUser me = AuthContext.require();
        return me.displayName() == null || me.displayName().isBlank() ? me.username() : me.displayName();
    }

    @RequiresPerm(Perm.ATTENDANCE_VIEW)
    @GetMapping("/stats")
    public R<AttendanceStats> stats(@RequestParam(required = false) String month) {
        return R.ok(service.stats(month));
    }

    @RequiresPerm(Perm.ATTENDANCE_VIEW)
    @GetMapping("/employees")
    public R<List<Employee>> employees(@RequestParam(required = false) String keyword,
                                       @RequestParam(required = false) String status) {
        return R.ok(service.employees(keyword, status));
    }

    @RequiresPerm(Perm.ATTENDANCE_MANAGE)
    @Audited(action = "CLINIC_EMPLOYEE_CREATE", targetType = "EMPLOYEE")
    @PostMapping("/employees")
    public R<Employee> createEmployee(@RequestBody EmployeeCommand cmd) {
        return R.ok(service.createEmployee(cmd));
    }

    @RequiresPerm(Perm.ATTENDANCE_MANAGE)
    @Audited(action = "CLINIC_EMPLOYEE_UPDATE", targetType = "EMPLOYEE", targetIdArg = 0)
    @PutMapping("/employees/{id}")
    public R<Employee> updateEmployee(@PathVariable Long id, @RequestBody EmployeeCommand cmd) {
        return R.ok(service.updateEmployee(id, cmd));
    }

    @RequiresPerm(Perm.ATTENDANCE_VIEW)
    @GetMapping("/schedules")
    public R<List<EmployeeSchedule>> schedules(
            @RequestParam(required = false) String month,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long employeeId) {
        return R.ok(service.schedules(month, from, to, employeeId));
    }

    @RequiresPerm(Perm.ATTENDANCE_MANAGE)
    @Audited(action = "CLINIC_SCHEDULE_BATCH", targetType = "EMPLOYEE_SCHEDULE")
    @PostMapping("/schedules")
    public R<BatchResult> batchSchedule(@RequestBody ScheduleBatchCommand cmd) {
        return R.ok(service.batchSchedule(cmd));
    }

    @RequiresPerm(Perm.ATTENDANCE_MANAGE)
    @Audited(action = "CLINIC_SCHEDULE_DELETE", targetType = "EMPLOYEE_SCHEDULE", targetIdArg = 0)
    @DeleteMapping("/schedules/{id}")
    public R<Void> deleteSchedule(@PathVariable Long id) {
        service.deleteSchedule(id);
        return R.ok();
    }

    @RequiresPerm(Perm.ATTENDANCE_VIEW)
    @GetMapping("/records")
    public R<List<AttendanceRecord>> records(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long employeeId,
            @RequestParam(required = false) String status) {
        return R.ok(service.records(from, to, employeeId, status));
    }

    @RequiresPerm(Perm.ATTENDANCE_MANAGE)
    @Audited(action = "CLINIC_CLOCK_IN", targetType = "ATTENDANCE_RECORD")
    @PostMapping("/clock-in")
    public R<AttendanceRecord> clockIn(@RequestParam Long employeeId) {
        return R.ok(service.clockIn(employeeId, LocalDateTime.now(), operator()));
    }

    @RequiresPerm(Perm.ATTENDANCE_MANAGE)
    @Audited(action = "CLINIC_CLOCK_OUT", targetType = "ATTENDANCE_RECORD")
    @PostMapping("/clock-out")
    public R<AttendanceRecord> clockOut(@RequestParam Long employeeId) {
        return R.ok(service.clockOut(employeeId, LocalDateTime.now(), operator()));
    }

    @RequiresPerm(Perm.ATTENDANCE_MANAGE)
    @Audited(action = "CLINIC_ATTENDANCE_MANUAL", targetType = "ATTENDANCE_RECORD")
    @PostMapping("/records")
    public R<AttendanceRecord> manual(@RequestBody AttendanceCommand cmd) {
        return R.ok(service.manual(cmd, operator()));
    }
}
