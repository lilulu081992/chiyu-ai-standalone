package com.chiyu.api;

import com.chiyu.assistant.AssistantUsageService;
import com.chiyu.assistant.AssistantUsageService.UsageSummary;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 助理用量（v25）。
 * <p>
 * 所有门店用户都能看，但<b>只能看当前门店</b>：tenantId 由服务端从登录态取，
 * 不接受任何前端传参，Service 层显式带条件 + 租户插件双保险。
 */
@Tag(name = "AI 助理用量", description = "本门店大模型调用次数、成败与 token")
@RestController
@RequestMapping("/api/v1/assistant/usage")
@RequiresPerm(Perm.ASSISTANT_VIEW)
public class AssistantUsageController {

    private final AssistantUsageService usageService;

    public AssistantUsageController(AssistantUsageService usageService) {
        this.usageService = usageService;
    }

    @Operation(summary = "本店用量", description = "默认当月；month=yyyy-MM；scene=CLASSIFY/DIALOGUE_INTENT/ALL")
    @GetMapping
    public R<UsageSummary> summary(@RequestParam(required = false) String month,
                                   @RequestParam(required = false) String scene) {
        return R.ok(usageService.summary(month, scene));
    }
}
