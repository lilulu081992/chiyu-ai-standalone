package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.clinic.BillingService;
import com.chiyu.clinic.BillingService.BillDetail;
import com.chiyu.common.R;
import com.chiyu.domain.Bill;
import com.chiyu.dto.ClinicCommands.BillCommand;
import com.chiyu.dto.ClinicCommands.PayCommand;
import com.chiyu.dto.ClinicCommands.RefundCommand;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

/** 收费 / 退费 / 欠费。所有资金动作都留审计与流水。 */
@Tag(name = "收费管理")
@RestController
@RequestMapping("/api/v1/clinic/bills")
public class BillingController {

    private final BillingService service;

    public BillingController(BillingService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.CLINIC_BILL_VIEW)
    @GetMapping
    public R<List<Bill>> list(@RequestParam(required = false) Long patientId,
                              @RequestParam(required = false) String status,
                              @RequestParam(defaultValue = "false") boolean unpaidOnly) {
        return R.ok(service.list(patientId, status, unpaidOnly));
    }

    @RequiresPerm(Perm.CLINIC_BILL_VIEW)
    @GetMapping("/{id}")
    public R<BillDetail> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @RequiresPerm(Perm.CLINIC_BILL_MANAGE)
    @Audited(action = "CLINIC_BILL_CREATE", targetType = "BILL")
    @PostMapping
    public R<BillDetail> create(@RequestBody BillCommand cmd) {
        return R.ok(service.createManual(cmd));
    }

    @RequiresPerm(Perm.CLINIC_BILL_MANAGE)
    @Audited(action = "CLINIC_BILL_FROM_RECORD", targetType = "BILL", targetIdArg = 0)
    @PostMapping("/from-record/{recordId}")
    public R<BillDetail> createFromRecord(@PathVariable Long recordId,
                                          @RequestParam(required = false, defaultValue = "0") BigDecimal discount,
                                          @RequestParam(required = false) String couponCode,
                                          @RequestParam(required = false) Integer pointsUsed) {
        return R.ok(service.createFromRecord(recordId, discount, couponCode, pointsUsed));
    }

    @RequiresPerm(Perm.CLINIC_BILL_MANAGE)
    @Audited(action = "CLINIC_BILL_PAY", targetType = "BILL", targetIdArg = 0)
    @PostMapping("/{id}/pay")
    public R<Bill> pay(@PathVariable Long id, @RequestBody PayCommand cmd) {
        return R.ok(service.pay(id, cmd));
    }

    @RequiresPerm(Perm.CLINIC_BILL_MANAGE)
    @Audited(action = "CLINIC_BILL_REFUND", targetType = "BILL", targetIdArg = 0)
    @PostMapping("/{id}/refund")
    public R<Bill> refund(@PathVariable Long id, @RequestBody RefundCommand cmd) {
        return R.ok(service.refund(id, cmd));
    }

    @RequiresPerm(Perm.CLINIC_BILL_MANAGE)
    @Audited(action = "CLINIC_BILL_VOID", targetType = "BILL", targetIdArg = 0)
    @PostMapping("/{id}/void")
    public R<Bill> voidBill(@PathVariable Long id) {
        return R.ok(service.voidBill(id));
    }
}
