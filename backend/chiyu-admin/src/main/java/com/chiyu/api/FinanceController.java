package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.AccountTxn;
import com.chiyu.dto.OpsCommands.BalancePayCommand;
import com.chiyu.dto.OpsCommands.RechargeCommand;
import com.chiyu.ops.FinanceService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

/** 财务：日结、经营报表、欠费与预交款。 */
@Tag(name = "财务与经营")
@RestController
@RequestMapping("/api/v1/ops/finance")
public class FinanceController {

    private final FinanceService service;

    public FinanceController(FinanceService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.OPS_FINANCE_VIEW)
    @GetMapping("/daily")
    public R<Map<String, Object>> daily(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "false") boolean includeVoid) {
        return R.ok(service.daily(date, includeVoid));
    }

    @RequiresPerm(Perm.OPS_FINANCE_VIEW)
    @GetMapping("/overview")
    public R<Map<String, Object>> overview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return R.ok(service.overview(from, to));
    }

    @RequiresPerm(Perm.OPS_FINANCE_VIEW)
    @GetMapping("/outstanding")
    public R<Map<String, Object>> outstanding() {
        return R.ok(service.outstanding());
    }

    @RequiresPerm(Perm.OPS_FINANCE_VIEW)
    @GetMapping("/account/{clinicPatientId}")
    public R<Map<String, Object>> account(@PathVariable Long clinicPatientId) {
        return R.ok(service.account(clinicPatientId));
    }

    @RequiresPerm(Perm.OPS_FINANCE_MANAGE)
    @Audited(action = "OPS_ACCOUNT_RECHARGE", targetType = "PATIENT_ACCOUNT", targetIdArg = 0)
    @PostMapping("/account/{clinicPatientId}/recharge")
    public R<AccountTxn> recharge(@PathVariable Long clinicPatientId, @RequestBody RechargeCommand cmd) {
        return R.ok(service.recharge(clinicPatientId, cmd));
    }

    @RequiresPerm(Perm.OPS_FINANCE_MANAGE)
    @Audited(action = "OPS_ACCOUNT_PAY", targetType = "PATIENT_ACCOUNT", targetIdArg = 0)
    @PostMapping("/account/{clinicPatientId}/pay")
    public R<AccountTxn> pay(@PathVariable Long clinicPatientId, @RequestBody BalancePayCommand cmd) {
        return R.ok(service.payByBalance(clinicPatientId, cmd));
    }
}
