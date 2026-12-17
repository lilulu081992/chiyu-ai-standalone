package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.clinic.MembershipService;
import com.chiyu.clinic.MembershipService.MemberProfile;
import com.chiyu.common.R;
import com.chiyu.domain.MembershipRule;
import com.chiyu.dto.MembershipCommands.RuleCommand;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

/** 会员等级：门店规则维护 + 患者会员状态与建议折扣。 */
@Tag(name = "会员等级")
@RestController
@RequestMapping("/api/v1/clinic/members")
public class MemberController {

    private final MembershipService membershipService;

    public MemberController(MembershipService membershipService) {
        this.membershipService = membershipService;
    }

    @RequiresPerm(Perm.CLINIC_MEMBER_VIEW)
    @GetMapping("/rules")
    public R<List<MembershipRule>> rules() {
        return R.ok(membershipService.rules());
    }

    @RequiresPerm(Perm.CLINIC_MEMBER_MANAGE)
    @Audited(action = "CLINIC_MEMBER_RULE_CREATE", targetType = "MEMBERSHIP_RULE")
    @PostMapping("/rules")
    public R<MembershipRule> createRule(@RequestBody RuleCommand cmd) {
        return R.ok(membershipService.createRule(cmd));
    }

    @RequiresPerm(Perm.CLINIC_MEMBER_MANAGE)
    @Audited(action = "CLINIC_MEMBER_RULE_UPDATE", targetType = "MEMBERSHIP_RULE", targetIdArg = 0)
    @PutMapping("/rules/{id}")
    public R<MembershipRule> updateRule(@PathVariable Long id, @RequestBody RuleCommand cmd) {
        return R.ok(membershipService.updateRule(id, cmd));
    }

    @RequiresPerm(Perm.CLINIC_MEMBER_MANAGE)
    @Audited(action = "CLINIC_MEMBER_RULE_DISABLE", targetType = "MEMBERSHIP_RULE", targetIdArg = 0)
    @PostMapping("/rules/{id}/disable")
    public R<MembershipRule> disableRule(@PathVariable Long id) {
        return R.ok(membershipService.disableRule(id));
    }

    /** 患者会员状态；带 amount 时返回该金额下的建议折扣金额，供开单填优惠。 */
    @RequiresPerm(Perm.CLINIC_MEMBER_VIEW)
    @GetMapping("/patients/{id}")
    public R<MemberProfile> profile(@PathVariable Long id,
                                    @RequestParam(required = false) BigDecimal amount) {
        return R.ok(membershipService.profile(id, amount));
    }

    @RequiresPerm(Perm.CLINIC_MEMBER_MANAGE)
    @Audited(action = "CLINIC_MEMBER_RECALC", targetType = "CLINIC_PATIENT", targetIdArg = 0)
    @PostMapping("/patients/{id}/recalc")
    public R<MemberProfile> recalc(@PathVariable Long id) {
        return R.ok(membershipService.recalc(id));
    }
}
