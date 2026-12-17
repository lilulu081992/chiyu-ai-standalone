package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.clinic.TriageService;
import com.chiyu.clinic.TriageService.TriageBoard;
import com.chiyu.clinic.TriageService.TriageItem;
import com.chiyu.common.R;
import com.chiyu.dto.TriageCommands.PriorityCommand;
import com.chiyu.dto.TriageCommands.StatusCommand;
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

/** 分诊叫号：到诊排队、叫下一位、接诊、过号、重呼。 */
@Tag(name = "分诊叫号")
@RestController
@RequestMapping("/api/v1/clinic/triage")
public class TriageController {

    private final TriageService triageService;

    public TriageController(TriageService triageService) {
        this.triageService = triageService;
    }

    @RequiresPerm(Perm.CLINIC_TRIAGE_VIEW)
    @GetMapping
    public R<TriageBoard> board(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return R.ok(triageService.board(date));
    }

    /** 叫下一位：重复点击返回同一位患者，不会跳号。 */
    @RequiresPerm(Perm.CLINIC_TRIAGE_MANAGE)
    @Audited(action = "CLINIC_TRIAGE_CALL_NEXT", targetType = "CLINIC_VISIT")
    @PostMapping("/call-next")
    public R<TriageItem> callNext(@RequestParam(required = false) String room) {
        return R.ok(triageService.callNext(room));
    }

    @RequiresPerm(Perm.CLINIC_TRIAGE_MANAGE)
    @Audited(action = "CLINIC_TRIAGE_STATUS", targetType = "CLINIC_VISIT", targetIdArg = 0)
    @PostMapping("/visits/{id}/status")
    public R<TriageItem> changeStatus(@PathVariable Long id, @RequestBody StatusCommand cmd) {
        return R.ok(triageService.changeStatus(id, cmd.status()));
    }

    @RequiresPerm(Perm.CLINIC_TRIAGE_MANAGE)
    @Audited(action = "CLINIC_TRIAGE_PRIORITY", targetType = "CLINIC_VISIT", targetIdArg = 0)
    @PostMapping("/visits/{id}/priority")
    public R<TriageItem> setPriority(@PathVariable Long id, @RequestBody PriorityCommand cmd) {
        return R.ok(triageService.setPriority(id, cmd.priority()));
    }

    /** 补入队：给 v43 之前的存量就诊分配号票，重复调用返回原号。 */
    @RequiresPerm(Perm.CLINIC_TRIAGE_MANAGE)
    @Audited(action = "CLINIC_TRIAGE_ENQUEUE", targetType = "CLINIC_VISIT", targetIdArg = 0)
    @PostMapping("/visits/{id}/enqueue")
    public R<TriageItem> enqueue(@PathVariable Long id) {
        return R.ok(triageService.enqueue(id));
    }
}
