package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.CouponRedeemLog;
import com.chiyu.domain.MarketingClaim;
import com.chiyu.dto.MarketingCommands.CouponGrantCommand;
import com.chiyu.marketing.CouponRedeemService;
import com.chiyu.marketing.CouponRedeemService.CouponQuote;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

/** 门店代金券查询与核销记录；实际占用和核销由收费单状态驱动。 */
@Tag(name = "代金券核销")
@RestController
@RequestMapping("/api/v1/admin/marketing/coupons")
@RequiresPerm(Perm.MARKETING_VIEW)
public class CouponAdminController {

    private final CouponRedeemService service;

    public CouponAdminController(CouponRedeemService service) {
        this.service = service;
    }

    @Operation(summary = "患者可用代金券", description = "按门诊患者档案和订单金额筛选，排除过期、已占用和已核销券")
    @GetMapping("/available")
    public R<List<MarketingClaim>> available(@RequestParam Long clinicPatientId,
                                             @RequestParam(defaultValue = "0") BigDecimal amount) {
        return R.ok(service.available(clinicPatientId, amount));
    }

    @Operation(summary = "校验券码", description = "只校验并返回抵扣金额，不改变券状态")
    @GetMapping("/validate")
    public R<CouponQuote> validate(@RequestParam Long clinicPatientId,
                                   @RequestParam BigDecimal amount,
                                   @RequestParam String code) {
        return R.ok(service.quote(code, clinicPatientId, amount));
    }

    @Operation(summary = "核销记录", description = "按券或账单查询，最多 200 条")
    @GetMapping("/redeem-logs")
    public R<List<CouponRedeemLog>> logs(@RequestParam(required = false) Long claimId,
                                         @RequestParam(required = false) Long billId) {
        return R.ok(service.logs(claimId, billId));
    }

    @Operation(summary = "患者代金券", description = "档案页展示该患者全部代金券，含已使用与已作废")
    @GetMapping("/by-patient")
    public R<List<MarketingClaim>> byPatient(@RequestParam Long clinicPatientId) {
        return R.ok(service.patientCoupons(clinicPatientId));
    }

    @Operation(summary = "手工发券", description = "门店直接给已关联小程序的发券，不挂营销活动")
    @RequiresPerm(Perm.MARKETING_MANAGE)
    @Audited(action = "COUPON_GRANT", targetType = "MARKETING_CLAIM")
    @PostMapping("/grant")
    public R<MarketingClaim> grant(@RequestBody CouponGrantCommand cmd) {
        return R.ok(service.grantManual(cmd.clinicPatientId(), cmd.amount(),
                cmd.minSpend(), cmd.validDays(), cmd.remark()));
    }

    @Operation(summary = "扣除代金券", description = "仅未使用的券可扣除；已占用或已核销需先处理账单")
    @RequiresPerm(Perm.MARKETING_MANAGE)
    @Audited(action = "COUPON_REVOKE", targetType = "MARKETING_CLAIM", targetIdArg = 0)
    @PostMapping("/revoke")
    public R<MarketingClaim> revoke(@RequestParam Long claimId) {
        return R.ok(service.revoke(claimId));
    }
}
