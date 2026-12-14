package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.dto.CampaignAdminView;
import com.chiyu.dto.CampaignClaimView;
import com.chiyu.dto.CampaignCommand;
import com.chiyu.marketing.MarketingAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 租户营销活动后台。
 * <p>
 * 作用域是当前租户：活动保存后立即进入患者小程序的
 * {@code /api/v1/public/patient/campaigns} 数据源，无需额外发布步骤。
 */
@Tag(name = "营销活动", description = "代金券/积分活动的创建、上下线、发放统计与领取记录")
@RestController
@RequestMapping("/api/v1/admin/marketing")
@RequiresPerm(Perm.MARKETING_VIEW)
public class MarketingAdminController {

    private final MarketingAdminService marketingAdminService;

    public MarketingAdminController(MarketingAdminService marketingAdminService) {
        this.marketingAdminService = marketingAdminService;
    }

    @Operation(summary = "活动列表", description = "本租户全部活动，支持名称/编码/奖励搜索与状态筛选")
    @GetMapping("/campaigns")
    public R<List<CampaignAdminView>> list(@RequestParam(required = false) String keyword,
                                           @RequestParam(required = false) Integer status) {
        return R.ok(marketingAdminService.list(keyword, status));
    }

    @Operation(summary = "发放概览", description = "进行中活动数、累计领取、剩余库存")
    @GetMapping("/campaigns/stats")
    public R<Map<String, Object>> stats() {
        return R.ok(marketingAdminService.stats());
    }

    @Operation(summary = "新建活动", description = "支持代金券与积分；保存后患者小程序立即可见")
    @RequiresPerm(Perm.MARKETING_MANAGE)
    @Audited(action = "MARKETING_CREATE", targetType = "MARKETING")
    @PostMapping("/campaigns")
    public R<CampaignAdminView> create(@Valid @RequestBody CampaignCommand cmd) {
        return R.ok(marketingAdminService.create(cmd));
    }

    @Operation(summary = "编辑活动", description = "已有领取时奖励内容锁定，只能调整时间、库存与文案")
    @RequiresPerm(Perm.MARKETING_MANAGE)
    @Audited(action = "MARKETING_UPDATE", targetType = "MARKETING", targetIdArg = 0)
    @PostMapping("/campaigns/{id}")
    public R<CampaignAdminView> update(@PathVariable Long id,
                                       @Valid @RequestBody CampaignCommand cmd) {
        return R.ok(marketingAdminService.update(id, cmd));
    }

    @Operation(summary = "上线/下线", description = "下线后患者小程序不再展示该活动，已领取的奖励不受影响")
    @RequiresPerm(Perm.MARKETING_MANAGE)
    @Audited(action = "MARKETING_STATUS", targetType = "MARKETING", targetIdArg = 0)
    @PostMapping("/campaigns/{id}/status")
    public R<CampaignAdminView> status(@PathVariable Long id, @RequestParam int status) {
        return R.ok(marketingAdminService.setStatus(id, status));
    }

    @Operation(summary = "领取记录", description = "按领取时间倒序，最多 200 条；手机号脱敏展示")
    @GetMapping("/campaigns/{id}/claims")
    public R<List<CampaignClaimView>> claims(@PathVariable Long id) {
        return R.ok(marketingAdminService.claims(id));
    }
}
