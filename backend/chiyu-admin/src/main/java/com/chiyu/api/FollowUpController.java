package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.FollowUpRule;
import com.chiyu.domain.FollowUpTask;
import com.chiyu.dto.OpsCommands.CompleteFollowUpCommand;
import com.chiyu.dto.OpsCommands.FollowUpCommand;
import com.chiyu.dto.OpsCommands.RuleCommand;
import com.chiyu.ops.FollowUpService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 回访随访：任务、规则、AI 外呼队列与来电弹屏。 */
@Tag(name = "回访随访")
@RestController
@RequestMapping("/api/v1/ops/followups")
public class FollowUpController {

    private final FollowUpService service;

    public FollowUpController(FollowUpService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.OPS_FOLLOWUP_VIEW)
    @GetMapping
    public R<Map<String, Object>> tasks(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer limit) {
        if (status != null && !status.isBlank()) {
            String s = status.trim().toUpperCase(java.util.Locale.ROOT);
            if (!java.util.Set.of("PENDING", "DONE", "CANCELLED", "COMPLETED").contains(s)) {
                throw new com.chiyu.common.BizException(400,
                        "回访任务状态不合法：" + status + "（可选 PENDING / DONE / CANCELLED）");
            }
        }
        return R.ok(service.tasksPage(status, channel, from, to, page, limit));
    }

    @RequiresPerm(Perm.OPS_FOLLOWUP_VIEW)
    @GetMapping("/{id}")
    public R<FollowUpTask> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @RequiresPerm(Perm.OPS_FOLLOWUP_VIEW)
    @GetMapping("/ai-queue")
    public R<List<FollowUpTask>> aiQueue() {
        return R.ok(service.aiQueue());
    }

    @RequiresPerm(Perm.OPS_FOLLOWUP_VIEW)
    @GetMapping("/popup")
    public R<Map<String, Object>> popup(@RequestParam String phone) {
        return R.ok(service.popup(phone));
    }

    @RequiresPerm(Perm.OPS_FOLLOWUP_MANAGE)
    @Audited(action = "OPS_FOLLOWUP_CREATE", targetType = "FOLLOW_UP_TASK")
    @PostMapping
    public R<FollowUpTask> create(@RequestBody FollowUpCommand cmd) {
        return R.ok(service.create(cmd));
    }

    @RequiresPerm(Perm.OPS_FOLLOWUP_MANAGE)
    @Audited(action = "OPS_FOLLOWUP_GENERATE", targetType = "CLINIC_VISIT", targetIdArg = 0)
    @PostMapping("/generate/{visitId}")
    public R<List<FollowUpTask>> generate(@PathVariable Long visitId) {
        return R.ok(service.generate(visitId));
    }

    @RequiresPerm(Perm.OPS_FOLLOWUP_MANAGE)
    @Audited(action = "OPS_FOLLOWUP_COMPLETE", targetType = "FOLLOW_UP_TASK", targetIdArg = 0)
    @PostMapping("/{id}/complete")
    public R<FollowUpTask> complete(@PathVariable Long id, @RequestBody CompleteFollowUpCommand cmd) {
        return R.ok(service.complete(id, cmd));
    }

    @RequiresPerm(Perm.OPS_FOLLOWUP_MANAGE)
    @Audited(action = "OPS_FOLLOWUP_CANCEL", targetType = "FOLLOW_UP_TASK", targetIdArg = 0)
    @PostMapping("/{id}/cancel")
    public R<FollowUpTask> cancel(@PathVariable Long id, @RequestParam(required = false) String reason) {
        return R.ok(service.cancel(id, reason));
    }

    @RequiresPerm(Perm.OPS_FOLLOWUP_VIEW)
    @GetMapping("/rules")
    public R<List<FollowUpRule>> rules() {
        return R.ok(service.rules());
    }

    @RequiresPerm(Perm.OPS_FOLLOWUP_MANAGE)
    @Audited(action = "OPS_FOLLOWUP_RULE_SAVE", targetType = "FOLLOW_UP_RULE")
    @PostMapping("/rules")
    public R<FollowUpRule> saveRule(@RequestBody RuleCommand cmd) {
        return R.ok(service.saveRule(cmd));
    }

    @RequiresPerm(Perm.OPS_FOLLOWUP_MANAGE)
    @Audited(action = "OPS_FOLLOWUP_RULE_DELETE", targetType = "FOLLOW_UP_RULE", targetIdArg = 0)
    @DeleteMapping("/rules/{id}")
    public R<Void> deleteRule(@PathVariable Long id) {
        service.deleteRule(id);
        return R.ok(null);
    }
}
