package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.AppointmentLog;
import com.chiyu.domain.DoctorShift;
import com.chiyu.dto.OpsCommands.AppointmentCommand;
import com.chiyu.dto.OpsCommands.AppointmentStatusCommand;
import com.chiyu.dto.OpsCommands.LinkPatientCommand;
import com.chiyu.dto.OpsCommands.RescheduleCommand;
import com.chiyu.dto.OpsCommands.ShiftCommand;
import com.chiyu.ops.ScheduleService;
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
import java.util.List;
import java.util.Map;

/** 预约排班：号格日历、排班维护、预约增删改约与状态流转。 */
@Tag(name = "预约排班")
@RestController
@RequestMapping("/api/v1/ops/schedule")
public class ScheduleController {

    private final ScheduleService service;

    public ScheduleController(ScheduleService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_VIEW)
    @GetMapping
    public R<List<Map<String, Object>>> calendar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long doctorId) {
        return R.ok(service.calendar(date, doctorId));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_VIEW)
    @GetMapping("/shifts")
    public R<List<DoctorShift>> shifts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long doctorId) {
        return R.ok(service.shifts(from, to, doctorId));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_SHIFT_SAVE", targetType = "DOCTOR_SHIFT")
    @PostMapping("/shifts")
    public R<DoctorShift> saveShift(@RequestBody ShiftCommand cmd) {
        return R.ok(service.saveShift(cmd));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_SHIFT_DELETE", targetType = "DOCTOR_SHIFT", targetIdArg = 0)
    @DeleteMapping("/shifts/{id}")
    public R<Void> deleteShift(@PathVariable Long id) {
        service.deleteShift(id);
        return R.ok(null);
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_VIEW)
    @GetMapping("/appointments")
    public R<List<Appointment>> appointments(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long doctorId) {
        return R.ok(service.list(from, to, status, doctorId));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_APPOINTMENT_CREATE", targetType = "APPOINTMENT")
    @PostMapping("/appointments")
    public R<Appointment> create(@RequestBody AppointmentCommand cmd) {
        return R.ok(service.create(cmd));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_APPOINTMENT_RESCHEDULE", targetType = "APPOINTMENT", targetIdArg = 0)
    @PostMapping("/appointments/{id}/reschedule")
    public R<Appointment> reschedule(@PathVariable Long id, @RequestBody RescheduleCommand cmd) {
        return R.ok(service.reschedule(id, cmd));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_APPOINTMENT_CANCEL", targetType = "APPOINTMENT", targetIdArg = 0)
    @PostMapping("/appointments/{id}/cancel")
    public R<Appointment> cancel(@PathVariable Long id,
                                 @RequestParam(required = false) String reason) {
        return R.ok(service.cancel(id, reason));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_APPOINTMENT_STATUS", targetType = "APPOINTMENT", targetIdArg = 0)
    @PutMapping("/appointments/{id}/status")
    public R<Appointment> changeStatus(@PathVariable Long id, @RequestBody AppointmentStatusCommand cmd) {
        return R.ok(service.changeStatus(id, cmd));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_APPOINTMENT_LINK_PATIENT", targetType = "APPOINTMENT", targetIdArg = 0)
    @PutMapping("/appointments/{id}/patient")
    public R<Appointment> linkPatient(@PathVariable Long id, @RequestBody LinkPatientCommand cmd) {
        return R.ok(service.linkPatient(id, cmd.clinicPatientId()));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_VIEW)
    @GetMapping("/appointments/{id}/logs")
    public R<List<AppointmentLog>> logs(@PathVariable Long id) {
        return R.ok(service.logs(id));
    }
}
