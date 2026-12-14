package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.dto.MarketingCommands.PointsAdjustCommand;
import com.chiyu.dto.MarketingCommands.PointsRateCommand;
import com.chiyu.dto.MarketingCommands.ShareRewardCommand;
import com.chiyu.points.PointsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 门店积分：患者余额、手工增减与兑换比例。 */
@Tag(name = "门店积分")
@RestController
@RequestMapping("/api/v1/admin/marketing/points")
@RequiresPerm(Perm.MARKETING_VIEW)
public class PointsAdminController {

    private final PointsService service;

    public PointsAdminController(PointsService service) {
        this.service = service;
    }

    @Operation(summary = "患者积分账户", description = "余额、门店兑换比例与最近 20 条流水")
    @GetMapping
    public R<PointsService.PointsAccount> account(@RequestParam Long clinicPatientId) {
        return R.ok(service.account(clinicPatientId));
    }

    @Operation(summary = "手工增减积分", description = "amount 为正表示发放，为负表示扣除")
    @RequiresPerm(Perm.MARKETING_MANAGE)
    @Audited(action = "POINTS_ADJUST", targetType = "PATIENT_POINTS")
    @PostMapping("/adjust")
    public R<PointsService.PointsAccount> adjust(@RequestBody PointsAdjustCommand cmd) {
        return R.ok(service.adjust(cmd.clinicPatientId(), cmd.amount(), cmd.remark()));
    }

    @Operation(summary = "积分兑换比例", description = "多少积分抵 1 元，默认 100")
    @GetMapping("/rate")
    public R<Integer> rate() {
        return R.ok(service.currentRate());
    }

    @Operation(summary = "保存积分兑换比例")
    @RequiresPerm(Perm.MARKETING_MANAGE)
    @Audited(action = "POINTS_RATE_UPDATE", targetType = "TENANT")
    @PostMapping("/rate")
    public R<Integer> updateRate(@RequestBody PointsRateCommand cmd) {
        return R.ok(service.updateRate(cmd.pointsPerYuan() == null ? 0 : cmd.pointsPerYuan()));
    }

    @Operation(summary = "分享奖励积分", description = "好友通过分享首次进入时给推荐人的积分数，默认 100")
    @GetMapping("/share-reward")
    public R<Integer> shareReward() {
        return R.ok(service.currentShareRewardPoints());
    }

    @Operation(summary = "保存分享奖励积分")
    @RequiresPerm(Perm.MARKETING_MANAGE)
    @Audited(action = "SHARE_REWARD_UPDATE", targetType = "TENANT")
    @PostMapping("/share-reward")
    public R<Integer> updateShareReward(@RequestBody ShareRewardCommand cmd) {
        return R.ok(service.updateShareRewardPoints(cmd.points() == null ? 0 : cmd.points()));
    }
}
