package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.AppointmentLog;
import com.chiyu.domain.Chair;
import com.chiyu.domain.DoctorShift;
import com.chiyu.domain.ShiftTemplate;
import com.chiyu.dto.OpsCommands.AppointmentCommand;
import com.chiyu.dto.OpsCommands.AppointmentStatusCommand;
import com.chiyu.dto.OpsCommands.ChairCommand;
import com.chiyu.dto.OpsCommands.LinkPatientCommand;
import com.chiyu.dto.OpsCommands.RescheduleCommand;
import com.chiyu.dto.OpsCommands.ShiftCommand;
import com.chiyu.dto.OpsCommands.ShiftTemplateCommand;
import com.chiyu.dto.OpsCommands.VisitProfileCommand;
import com.chiyu.ops.ChairService;
import com.chiyu.ops.QueueService;
import com.chiyu.ops.ScheduleService;
import com.chiyu.ops.ShiftTemplateService;
import com.chiyu.ops.ShiftTemplateService.ApplyResult;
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

/**
 * 预约排班：号格日历、排班维护、预约增删改约与状态流转。
 * <p>
 * v41 新增（全部向后兼容，不传新参数时行为与 v40 完全一致）：
 * <ul>
 *   <li>{@code ?view=chair}：椅位视图（列=椅位，行=时段），默认仍是医生视图；</li>
 *   <li>椅位字典维护、排班模板保存与批量生成；</li>
 *   <li>预约叫号与就诊属性（初诊/复诊、时长、椅位）修改。</li>
 * </ul>
 */
@Tag(name = "预约排班")
@RestController
@RequestMapping("/api/v1/ops/schedule")
public class ScheduleController {

    private final ScheduleService service;
    private final ChairService chairService;
    private final ShiftTemplateService templateService;
    private final QueueService queueService;

    public ScheduleController(ScheduleService service, ChairService chairService,
                              ShiftTemplateService templateService, QueueService queueService) {
        this.service = service;
        this.chairService = chairService;
        this.templateService = templateService;
        this.queueService = queueService;
    }

    /**
     * 号格日历。
     * <p>
     * 返回结构按 {@code view} 分两种：医生视图仍是数组（v40 结构不变），
     * 椅位视图是带列定义的对象。前端按同一个接口切换视图，不必记两套地址。
     * <p>
     * 同时挂 {@code ""} 与 {@code /calendar} 两个路径：v40 及以前前端一直打根路径，
     * 而改造计划与对外接口清单写的是 {@code /ops/schedule/calendar}。
     * 两个都留，既有调用不用改，新对接方按文档写也能通。
     */
    @RequiresPerm(Perm.OPS_SCHEDULE_VIEW)
    @GetMapping({"", "/calendar"})
    public R<Object> calendar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) Long chairId,
            @RequestParam(required = false) String view) {
        if ("chair".equalsIgnoreCase(view)) {
            return R.ok(service.calendarByChair(date, chairId));
        }
        return R.ok(service.calendar(date, doctorId));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_VIEW)
    @GetMapping("/shifts")
    public R<List<DoctorShift>> shifts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) String date) {
        // R4-08：前端/验收脚本常用 ?date= 单日精确查询，旧实现只认 from/to 导致 date 被静默忽略，
        // 永远返回同一批历史排班。这里把 date 归一化为 from=to=date，并校验格式。
        LocalDate day = null;
        if (date != null && !date.isBlank()) {
            try {
                day = LocalDate.parse(date.trim());
            } catch (Exception e) {
                throw new IllegalArgumentException("日期格式不正确，应为 yyyy-MM-dd");
            }
        }
        LocalDate effectiveFrom = day != null ? day : from;
        LocalDate effectiveTo = day != null ? day : to;
        return R.ok(service.shifts(effectiveFrom, effectiveTo, doctorId));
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

    // ---------------------------------------------------------------- 椅位

    /** 椅位列表：默认只返回启用中的椅位；{@code includeDisabled=true} 连停用的一起返回 */
    @RequiresPerm(Perm.OPS_SCHEDULE_VIEW)
    @GetMapping("/chairs")
    public R<List<Chair>> chairs(@RequestParam(required = false) Boolean includeDisabled) {
        return R.ok(chairService.list(Boolean.TRUE.equals(includeDisabled)));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_CHAIR)
    @Audited(action = "OPS_CHAIR_SAVE", targetType = "CHAIR")
    @PostMapping("/chairs")
    public R<Chair> createChair(@RequestBody ChairCommand cmd) {
        return R.ok(chairService.save(null, cmd));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_CHAIR)
    @Audited(action = "OPS_CHAIR_UPDATE", targetType = "CHAIR", targetIdArg = 0)
    @PutMapping("/chairs/{id}")
    public R<Chair> updateChair(@PathVariable Long id, @RequestBody ChairCommand cmd) {
        return R.ok(chairService.save(id, cmd));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_CHAIR)
    @Audited(action = "OPS_CHAIR_STATUS", targetType = "CHAIR", targetIdArg = 0)
    @PutMapping("/chairs/{id}/status")
    public R<Chair> chairStatus(@PathVariable Long id, @RequestParam Integer status) {
        return R.ok(chairService.changeStatus(id, status));
    }

    /**
     * P1-10：椅位「删除」= 软删除（停用）。历史排班与预约仍需解析出椅位名称，
     * 物理删除会产生孤儿引用，因此这里复用 changeStatus(id, 0)，语义上对外表现为删除。
     */
    @RequiresPerm(Perm.OPS_SCHEDULE_CHAIR)
    @Audited(action = "OPS_CHAIR_DELETE", targetType = "CHAIR", targetIdArg = 0)
    @DeleteMapping("/chairs/{id}")
    public R<Chair> deleteChair(@PathVariable Long id) {
        return R.ok(chairService.changeStatus(id, 0));
    }

    // ---------------------------------------------------------------- 排班模板

    @RequiresPerm(Perm.OPS_SCHEDULE_VIEW)
    @GetMapping("/templates")
    public R<List<ShiftTemplate>> templates(@RequestParam(required = false) Long doctorId) {
        return R.ok(templateService.list(doctorId));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_TEMPLATE)
    @Audited(action = "OPS_SHIFT_TEMPLATE_SAVE", targetType = "SHIFT_TEMPLATE")
    @PostMapping("/templates")
    public R<ShiftTemplate> saveTemplate(@RequestBody ShiftTemplateCommand cmd) {
        return R.ok(templateService.save(cmd));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_TEMPLATE)
    @Audited(action = "OPS_SHIFT_TEMPLATE_DELETE", targetType = "SHIFT_TEMPLATE", targetIdArg = 0)
    @DeleteMapping("/templates/{id}")
    public R<Void> deleteTemplate(@PathVariable Long id) {
        templateService.delete(id);
        return R.ok(null);
    }

    /**
     * 按模板批量生成班次。
     * <p>
     * {@code dryRun=true} 只返回「将生成/将跳过」条数，不落库；前端必须先预演再应用。
     */
    @RequiresPerm(Perm.OPS_SCHEDULE_TEMPLATE)
    @Audited(action = "OPS_SHIFT_TEMPLATE_APPLY", targetType = "SHIFT_TEMPLATE", targetIdArg = 0)
    @PostMapping("/templates/{id}/apply")
    public R<ApplyResult> applyTemplate(
            @PathVariable Long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "false") boolean dryRun) {
        return R.ok(templateService.apply(id, from, to, dryRun));
    }

    // ---------------------------------------------------------------- 预约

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
    public R<Appointment> create(@RequestBody AppointmentCommand cmd,
                                 @RequestParam(defaultValue = "false") boolean force) {
        return R.ok(service.create(cmd, force));
    }

    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_APPOINTMENT_RESCHEDULE", targetType = "APPOINTMENT", targetIdArg = 0)
    @PostMapping("/appointments/{id}/reschedule")
    public R<Appointment> reschedule(@PathVariable Long id, @RequestBody RescheduleCommand cmd,
                                     @RequestParam(defaultValue = "false") boolean force) {
        return R.ok(service.reschedule(id, cmd, force));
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

    /** 就诊属性：初诊/复诊、预计时长、椅位（v41） */
    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_APPOINTMENT_PROFILE", targetType = "APPOINTMENT", targetIdArg = 0)
    @PutMapping("/appointments/{id}/profile")
    public R<Appointment> updateProfile(@PathVariable Long id, @RequestBody VisitProfileCommand cmd) {
        return R.ok(service.updateProfile(id, cmd));
    }

    /** 叫号（v41）：首次分配当日号票，重复叫号沿用原号并再留一条轨迹 */
    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_APPOINTMENT_CALL", targetType = "APPOINTMENT", targetIdArg = 0)
    @PostMapping("/appointments/{id}/call")
    public R<Map<String, Object>> call(@PathVariable Long id) {
        return R.ok(queueService.call(id));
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
