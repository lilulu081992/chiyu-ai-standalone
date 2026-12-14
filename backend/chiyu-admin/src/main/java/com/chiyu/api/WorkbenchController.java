package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.clinic.WorkbenchService;
import com.chiyu.common.R;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.dto.ClinicCommands.VisitCommand;
import com.chiyu.dto.ClinicCommands.VisitStatusCommand;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 今日工作：当日 KPI、候诊队列、到诊登记与状态流转。 */
@Tag(name = "今日工作")
@RestController
@RequestMapping("/api/v1/clinic/workbench")
public class WorkbenchController {

    private final WorkbenchService service;

    public WorkbenchController(WorkbenchService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.CLINIC_WORKBENCH_VIEW)
    @GetMapping
    public R<Map<String, Object>> today() {
        return R.ok(service.today());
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
}
