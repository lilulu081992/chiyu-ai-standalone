package com.chiyu.api;

import com.chiyu.common.R;
import com.chiyu.dto.PatientRequests;
import com.chiyu.dto.PatientViews;
import com.chiyu.marketing.MarketingService;
import com.chiyu.patient.PatientAuthSupport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 患者端营销活动：到店礼、分享有礼的详情、领奖与领取记录。
 * <p>
 * 全部要求患者登录：领奖需要绑定到具体患者才能防重复，
 * 详情也要求登录是为了直接返回该患者的 claimed 状态，减少一次往返。
 */
@Tag(name = "患者端-营销活动", description = "活动详情、领取奖励、我的福利")
@RestController
@RequestMapping("/api/v1/public/patient/campaigns")
public class PatientCampaignController {

    private final MarketingService marketingService;
    private final PatientAuthSupport authSupport;

    public PatientCampaignController(MarketingService marketingService, PatientAuthSupport authSupport) {
        this.marketingService = marketingService;
        this.authSupport = authSupport;
    }

    @Operation(summary = "门店活动列表", description = "患者首页使用；返回到店礼、分享有礼等全部进行中活动")
    @GetMapping
    public R<List<PatientViews.Campaign>> list(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam Long storeId) {
        Long patientId = authSupport.requirePatientId(authorization);
        return R.ok(marketingService.activeList(storeId, patientId));
    }

    @Operation(summary = "门店当前活动", description = "到店入口使用；返回活动详情与当前患者领取状态")
    @GetMapping("/active")
    public R<PatientViews.Campaign> active(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam Long storeId) {
        Long patientId = authSupport.requirePatientId(authorization);
        return R.ok(marketingService.active(storeId, patientId));
    }

    @Operation(summary = "活动详情", description = "分享卡片进入时按活动 ID 打开")
    @GetMapping("/{id}")
    public R<PatientViews.Campaign> detail(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long id) {
        Long patientId = authSupport.requirePatientId(authorization);
        return R.ok(marketingService.detail(id, patientId));
    }

    @Operation(summary = "领取奖励", description = "填写姓名手机号领取积分或代金券；同一患者同一活动只能领一次")
    @PostMapping("/{id}/claim")
    public R<PatientViews.CampaignClaim> claim(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long id,
            @RequestBody(required = false) PatientRequests.Claim req) {
        Long patientId = authSupport.requirePatientId(authorization);
        return R.ok(marketingService.claim(patientId, id, req));
    }

    @Operation(summary = "我的福利", description = "按领取时间倒序，最多 50 条")
    @GetMapping("/claims")
    public R<List<PatientViews.CampaignClaim>> claims(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        Long patientId = authSupport.requirePatientId(authorization);
        return R.ok(marketingService.claims(patientId));
    }
}
