package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.clinic.BillingService.BillDetail;
import com.chiyu.clinic.TreatmentOrderService;
import com.chiyu.clinic.TreatmentOrderService.OrderDetail;
import com.chiyu.clinic.TreatmentOrderService.Quote;
import com.chiyu.common.R;
import com.chiyu.domain.TreatmentOrder;
import com.chiyu.dto.TreatmentOrderCommands.ChargeCommand;
import com.chiyu.dto.TreatmentOrderCommands.OrderCommand;
import com.chiyu.dto.TreatmentOrderCommands.QuoteCommand;
import com.chiyu.dto.TreatmentOrderCommands.StatusCommand;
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
import java.util.List;

/** 处置单：开单、完成、收费、作废。金额与技耗拆分一律由服务端重算。 */
@Tag(name = "处置单")
@RestController
@RequestMapping("/api/v1/clinic/treatment-orders")
public class TreatmentOrderController {

    private final TreatmentOrderService service;

    public TreatmentOrderController(TreatmentOrderService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.CLINIC_TREATMENT_VIEW)
    @GetMapping
    public R<List<TreatmentOrder>> list(
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return R.ok(service.list(patientId, status, from, to));
    }

    @RequiresPerm(Perm.CLINIC_TREATMENT_VIEW)
    @GetMapping("/{id}")
    public R<OrderDetail> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @RequiresPerm(Perm.CLINIC_TREATMENT_MANAGE)
    @Audited(action = "CLINIC_TREATMENT_CREATE", targetType = "TREATMENT_ORDER")
    @PostMapping
    public R<OrderDetail> create(@RequestBody OrderCommand cmd) {
        return R.ok(service.create(cmd));
    }

    @RequiresPerm(Perm.CLINIC_TREATMENT_MANAGE)
    @Audited(action = "CLINIC_TREATMENT_UPDATE", targetType = "TREATMENT_ORDER", targetIdArg = 0)
    @PutMapping("/{id}")
    public R<OrderDetail> update(@PathVariable Long id, @RequestBody OrderCommand cmd) {
        return R.ok(service.update(id, cmd));
    }

    @RequiresPerm(Perm.CLINIC_TREATMENT_MANAGE)
    @Audited(action = "CLINIC_TREATMENT_STATUS", targetType = "TREATMENT_ORDER", targetIdArg = 0)
    @PostMapping("/{id}/status")
    public R<TreatmentOrder> changeStatus(@PathVariable Long id, @RequestBody StatusCommand cmd) {
        return R.ok(service.changeStatus(id, cmd.status()));
    }

    @RequiresPerm(Perm.CLINIC_TREATMENT_MANAGE)
    @Audited(action = "CLINIC_TREATMENT_VOID", targetType = "TREATMENT_ORDER", targetIdArg = 0)
    @PostMapping("/{id}/void")
    public R<TreatmentOrder> voidOrder(@PathVariable Long id) {
        return R.ok(service.changeStatus(id, "VOID"));
    }

    /** 收费会同步生成收费单，需要 billing 权限之外的处置单权限，两处都在服务端校验金额。 */
    @RequiresPerm(Perm.CLINIC_TREATMENT_MANAGE)
    @Audited(action = "CLINIC_TREATMENT_CHARGE", targetType = "TREATMENT_ORDER", targetIdArg = 0)
    @PostMapping("/{id}/charge")
    public R<BillDetail> charge(@PathVariable Long id, @RequestBody(required = false) ChargeCommand cmd) {
        return R.ok(service.charge(id, cmd));
    }

    @RequiresPerm(Perm.CLINIC_TREATMENT_VIEW)
    @PostMapping("/quote")
    public R<Quote> quote(@RequestBody QuoteCommand cmd) {
        return R.ok(service.quote(cmd));
    }
}
