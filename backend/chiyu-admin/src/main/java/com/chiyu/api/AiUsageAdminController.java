package com.chiyu.api;

import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.dto.AiUsageView;
import com.chiyu.metering.AiUsageAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 平台 AI 用量：按门店查看分钟、超量与封顶状态。
 */
@Tag(name = "AI 用量", description = "跨门店 AI 通话分钟、超量与预计费用")
@RestController
@RequestMapping("/api/v1/admin/ai-usage")
@RequiresPerm(Perm.AIUSAGE_VIEW)
public class AiUsageAdminController {

    private final AiUsageAdminService usageService;

    public AiUsageAdminController(AiUsageAdminService usageService) {
        this.usageService = usageService;
    }

    @Operation(summary = "AI 用量列表", description = "默认当月，可传 month=yyyy-MM")
    @GetMapping
    public R<List<AiUsageView>> list(@RequestParam(required = false) String month) {
        return R.ok(usageService.list(month));
    }

    @Operation(summary = "重算某门店用量", description = "按流水重算月度汇总，用于对账")
    @PostMapping("/{tenantId}/settle")
    public R<AiUsageView> settle(@PathVariable Long tenantId,
                                 @RequestParam(required = false) String month) {
        return R.ok(usageService.settle(tenantId, month));
    }
}
