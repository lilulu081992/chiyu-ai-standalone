package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.clinic.TreatmentPlanService;
import com.chiyu.clinic.TreatmentPlanService.PlanDetail;
import com.chiyu.common.R;
import com.chiyu.domain.TreatmentPlan;
import com.chiyu.domain.TreatmentPlanPayment;
import com.chiyu.domain.TreatmentPlanStage;
import com.chiyu.dto.TreatmentPlanCommands.BillLinkCommand;
import com.chiyu.dto.TreatmentPlanCommands.PlanCommand;
import com.chiyu.dto.TreatmentPlanCommands.StatusCommand;
import com.chiyu.dto.TreatmentPlanCommands.WaiveCommand;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 治疗计划：多阶段方案、分期收款与核销。结构改动只在草稿期允许。 */
@Tag(name = "治疗计划")
@RestController
@RequestMapping("/api/v1/clinic/plans")
public class TreatmentPlanController {

    private final TreatmentPlanService service;

    public TreatmentPlanController(TreatmentPlanService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.CLINIC_PLAN_VIEW)
    @GetMapping
    public R<List<TreatmentPlan>> list(@RequestParam(required = false) Long patientId,
                                       @RequestParam(required = false) String status) {
        return R.ok(service.list(patientId, status));
    }

    @RequiresPerm(Perm.CLINIC_PLAN_VIEW)
    @GetMapping("/{id}")
    public R<PlanDetail> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @RequiresPerm(Perm.CLINIC_PLAN_MANAGE)
    @Audited(action = "CLINIC_PLAN_CREATE", targetType = "TREATMENT_PLAN")
    @PostMapping
    public R<PlanDetail> create(@RequestBody PlanCommand cmd) {
        return R.ok(service.create(cmd));
    }

    @RequiresPerm(Perm.CLINIC_PLAN_MANAGE)
    @Audited(action = "CLINIC_PLAN_UPDATE", targetType = "TREATMENT_PLAN", targetIdArg = 0)
    @PutMapping("/{id}")
    public R<PlanDetail> update(@PathVariable Long id, @RequestBody PlanCommand cmd) {
        return R.ok(service.update(id, cmd));
    }

    @RequiresPerm(Perm.CLINIC_PLAN_MANAGE)
    @Audited(action = "CLINIC_PLAN_STATUS", targetType = "TREATMENT_PLAN", targetIdArg = 0)
    @PostMapping("/{id}/status")
    public R<TreatmentPlan> changeStatus(@PathVariable Long id, @RequestBody StatusCommand cmd) {
        return R.ok(service.changeStatus(id, cmd.status()));
    }

    @RequiresPerm(Perm.CLINIC_PLAN_MANAGE)
    @Audited(action = "CLINIC_PLAN_STAGE_STATUS", targetType = "TREATMENT_PLAN_STAGE", targetIdArg = 0)
    @PostMapping("/{id}/stages/{stageId}/status")
    public R<TreatmentPlanStage> setStageStatus(@PathVariable Long id, @PathVariable Long stageId,
                                                @RequestBody StatusCommand cmd) {
        return R.ok(service.setStageStatus(id, stageId, cmd.status()));
    }

    @RequiresPerm(Perm.CLINIC_PLAN_MANAGE)
    @Audited(action = "CLINIC_PLAN_PAY", targetType = "TREATMENT_PLAN_PAYMENT", targetIdArg = 0)
    @PostMapping("/{id}/payments/{paymentId}/pay")
    public R<TreatmentPlanPayment> markPaid(@PathVariable Long id, @PathVariable Long paymentId,
                                            @RequestBody BillLinkCommand cmd) {
        return R.ok(service.markPaid(id, paymentId, cmd.billId()));
    }

    @RequiresPerm(Perm.CLINIC_PLAN_MANAGE)
    @Audited(action = "CLINIC_PLAN_UNPAY", targetType = "TREATMENT_PLAN_PAYMENT", targetIdArg = 0)
    @PostMapping("/{id}/payments/{paymentId}/unpay")
    public R<TreatmentPlanPayment> unpay(@PathVariable Long id, @PathVariable Long paymentId) {
        return R.ok(service.unpay(id, paymentId));
    }

    @RequiresPerm(Perm.CLINIC_PLAN_MANAGE)
    @Audited(action = "CLINIC_PLAN_WAIVE", targetType = "TREATMENT_PLAN_PAYMENT", targetIdArg = 0)
    @PostMapping("/{id}/payments/{paymentId}/waive")
    public R<TreatmentPlanPayment> waive(@PathVariable Long id, @PathVariable Long paymentId,
                                         @RequestBody WaiveCommand cmd) {
        return R.ok(service.waive(id, paymentId, cmd));
    }
}
