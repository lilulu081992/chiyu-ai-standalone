package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.clinic.WorkbenchService;
import com.chiyu.common.R;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.dto.ClinicCommands.VisitCommand;
import com.chiyu.dto.ClinicCommands.VisitStatusCommand;
import com.chiyu.ops.QueueService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

/** 今日工作：当日 KPI、候诊队列、到诊登记与状态流转。 */
@Tag(name = "今日工作")
@RestController
@RequestMapping("/api/v1/clinic/workbench")
public class WorkbenchController {

    private final WorkbenchService service;
    private final QueueService queueService;

    public WorkbenchController(WorkbenchService service, QueueService queueService) {
        this.service = service;
        this.queueService = queueService;
    }

    @RequiresPerm(Perm.CLINIC_WORKBENCH_VIEW)
    @GetMapping
    public R<Map<String, Object>> today() {
        return R.ok(service.today());
    }

    /**
     * 候诊叫号屏数据（v41）。
     * <p>
     * 前端轮询这个接口刷新「当前叫到几号」；不传 date 即当天。
     * 单独成接口而不塞进 {@code today()}：候诊屏每 10~15 秒刷一次，
     * 不该连带把当日 KPI 与欠费汇总重算一遍。
     */
    @RequiresPerm(Perm.CLINIC_WORKBENCH_VIEW)
    @GetMapping("/queue")
    public R<Map<String, Object>> queue(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return R.ok(queueService.queue(date));
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_CHECK_IN", targetType = "CLINIC_VISIT")
    @PostMapping("/check-in")
    public R<ClinicVisit> checkIn(@RequestBody VisitCommand cmd) {
        return R.ok(service.checkIn(cmd));
    }

    /** 从今日预约一键签到：患者与医生由预约带入，不重复建队列记录。 */
    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_APPOINTMENT_CHECK_IN", targetType = "APPOINTMENT", targetIdArg = 0)
    @PostMapping("/appointments/{id}/check-in")
    public R<ClinicVisit> checkInAppointment(@PathVariable Long id) {
        return R.ok(service.checkInAppointment(id));
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_VISIT_STATUS", targetType = "CLINIC_VISIT", targetIdArg = 0)
    @PutMapping("/visits/{id}/status")
    public R<ClinicVisit> changeStatus(@PathVariable Long id, @RequestBody VisitStatusCommand cmd) {
        return R.ok(service.changeStatus(id, cmd.status()));
    }

    /**
     * 撤销到诊（R6-P0-1）：签到/登记到诊后的更正路径。
     * 仅管理员可操作、原因必填，事务内回滚预约状态、就诊记录、号票与分诊当前叫号并写审计日志。
     */
    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_UNDO_CHECK_IN", targetType = "CLINIC_VISIT", targetIdArg = 0)
    @PostMapping("/visits/{id}/undo-check-in")
    public R<Map<String, Object>> undoCheckIn(@PathVariable Long id,
                                              @RequestBody(required = false) com.chiyu.dto.ClinicCommands.UndoCheckInCommand cmd) {
        return R.ok(service.undoCheckIn(id, cmd == null ? null : cmd.reason()));
    }
}
