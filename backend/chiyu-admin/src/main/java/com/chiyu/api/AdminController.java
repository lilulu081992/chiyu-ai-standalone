package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.auth.TenantOptional;
import com.chiyu.common.R;
import com.chiyu.dto.AccountCommand;
import com.chiyu.dto.AccountUpdateCommand;
import com.chiyu.dto.AccountView;
import com.chiyu.dto.CreateMerchantCommand;
import com.chiyu.dto.InitialCredential;
import com.chiyu.dto.MerchantDetail;
import com.chiyu.dto.MerchantProvisionResult;
import com.chiyu.dto.MerchantUpdateCommand;
import com.chiyu.dto.MerchantView;
import com.chiyu.dto.StoreCommand;
import com.chiyu.dto.StoreView;
import com.chiyu.merchant.AccountService;
import com.chiyu.merchant.MerchantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 运营后台：商户开通与合同维护。
 * <p>
 * 这里全部是平台侧动作。商户账号即使猜到路径也进不来——
 * 类上要求 {@code merchant:view}，而该权限点只授予 PLATFORM_ADMIN。
 */
@Tag(name = "商户管理", description = "开通商户、加开门店、续费、停用、开通账号")
@RestController
@RequestMapping("/api/v1/admin")
@RequiresPerm(Perm.MERCHANT_VIEW)
@TenantOptional
public class AdminController {

    private final MerchantService merchantService;
    private final AccountService accountService;

    public AdminController(MerchantService merchantService, AccountService accountService) {
        this.merchantService = merchantService;
        this.accountService = accountService;
    }

    @Operation(summary = "商户列表", description = "支持按名称、编号、联系人、电话模糊搜索")
    @GetMapping("/merchants")
    public R<List<MerchantView>> merchants(@RequestParam(required = false) String keyword) {
        return R.ok(merchantService.list(keyword));
    }

    @Operation(summary = "商户详情", description = "含门店列表与账号列表")
    @GetMapping("/merchants/{id}")
    public R<MerchantDetail> detail(@PathVariable Long id) {
        return R.ok(merchantService.detail(id));
    }

    @Operation(summary = "开通商户",
            description = "一次完成建档 + 首店 + 管理员账号。返回的初始密码只出现这一次")
    @RequiresPerm(Perm.MERCHANT_MANAGE)
    @Audited(action = "MERCHANT_CREATE", targetType = "MERCHANT")
    @PostMapping("/merchants")
    public R<MerchantProvisionResult> create(@Valid @RequestBody CreateMerchantCommand cmd) {
        return R.ok(merchantService.create(cmd));
    }

    @Operation(summary = "加开门店", description = "受合同门店数上限约束，超限直接报错")
    @RequiresPerm(Perm.STORE_MANAGE)
    @Audited(action = "STORE_CREATE", targetType = "TENANT", targetIdArg = 0)
    @PostMapping("/merchants/{id}/stores")
    public R<StoreView> addStore(@PathVariable Long id, @Valid @RequestBody StoreCommand cmd) {
        return R.ok(merchantService.addStore(id, cmd));
    }

    @Operation(summary = "编辑商户资料", description = "修改商户名称与联系人；编号、服务期与门店数上限走各自入口")
    @RequiresPerm(Perm.MERCHANT_MANAGE)
    @Audited(action = "MERCHANT_UPDATE", targetType = "MERCHANT", targetIdArg = 0)
    @PostMapping("/merchants/{id}")
    public R<MerchantView> updateMerchant(@PathVariable Long id,
                                          @Valid @RequestBody MerchantUpdateCommand cmd) {
        return R.ok(merchantService.updateProfile(id, cmd));
    }

    @Operation(summary = "续费", description = "在原到期日基础上顺延；已过期则从今天起算")
    @RequiresPerm(Perm.MERCHANT_MANAGE)
    @Audited(action = "MERCHANT_RENEW", targetType = "MERCHANT", targetIdArg = 0)
    @PostMapping("/merchants/{id}/renew")
    public R<MerchantView> renew(@PathVariable Long id, @RequestParam int months) {
        return R.ok(merchantService.renewService(id, months));
    }

    @Operation(summary = "修改服务到期日", description = "补录合同或缩短服务期时用")
    @RequiresPerm(Perm.MERCHANT_MANAGE)
    @PostMapping("/merchants/{id}/service-end")
    public R<MerchantView> updateServiceEnd(@PathVariable Long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return R.ok(merchantService.updateServiceEnd(id, date));
    }

    @Operation(summary = "调整门店数上限", description = "合同变更后同步")
    @RequiresPerm(Perm.MERCHANT_MANAGE)
    @PostMapping("/merchants/{id}/quota")
    public R<MerchantView> updateQuota(@PathVariable Long id, @RequestParam int storeQuota) {
        return R.ok(merchantService.updateQuota(id, storeQuota));
    }

    @Operation(summary = "停用/启用商户", description = "停用会立即关闭旗下所有门店的呼叫转移")
    @RequiresPerm(Perm.MERCHANT_MANAGE)
    @Audited(action = "MERCHANT_STATUS", targetType = "MERCHANT", targetIdArg = 0)
    @PostMapping("/merchants/{id}/status")
    public R<MerchantView> setStatus(@PathVariable Long id, @RequestParam int status) {
        return R.ok(merchantService.setStatus(id, status));
    }

    @Operation(summary = "为商户开通账号", description = "可指定该商户下的门店范围，默认全部门店")
    @RequiresPerm(Perm.ACCOUNT_MANAGE)
    @Audited(action = "ACCOUNT_CREATE", targetType = "ACCOUNT", targetIdArg = 0)
    @PostMapping("/merchants/{id}/accounts")
    public R<InitialCredential> createAccount(@PathVariable Long id,
                                              @Valid @RequestBody AccountCommand cmd) {
        List<Long> scope = cmd.tenantIds() == null || cmd.tenantIds().isEmpty()
                ? merchantService.storeIdsOf(id)
                : cmd.tenantIds();
        List<Long> allowed = merchantService.storeIdsOf(id);
        if (!allowed.containsAll(scope)) {
            throw new com.chiyu.common.BizException(40024, "所选门店不属于该商户");
        }
        return R.ok(accountService.createForTenants(scope, cmd));
    }

    @Operation(summary = "重置账号密码", description = "新密码只返回一次，同时解除登录锁定")
    @RequiresPerm(Perm.ACCOUNT_MANAGE)
    @Audited(action = "ACCOUNT_RESET_PASSWORD", targetType = "ACCOUNT", targetIdArg = 0)
    @PostMapping("/accounts/{userId}/reset-password")
    public R<InitialCredential> resetPassword(@PathVariable Long userId) {
        return R.ok(accountService.resetPassword(userId));
    }

    @Operation(summary = "停用/启用账号")
    @RequiresPerm(Perm.ACCOUNT_MANAGE)
    @Audited(action = "ACCOUNT_STATUS", targetType = "ACCOUNT", targetIdArg = 0)
    @PostMapping("/accounts/{userId}/status")
    public R<String> setAccountStatus(@PathVariable Long userId, @RequestParam int status) {
        accountService.setStatus(userId, status);
        return R.ok(status == 1 ? "账号已启用" : "账号已停用");
    }

    @Operation(summary = "搜索账号", description = "跨商户按登录名/姓名/手机号搜索，用于客户报障排查")
    @RequiresPerm(Perm.ACCOUNT_MANAGE)
    @GetMapping("/accounts")
    public R<List<AccountView>> searchAccounts(@RequestParam(required = false) String keyword) {
        return R.ok(accountService.search(keyword));
    }

    @Operation(summary = "编辑账号", description = "改姓名、手机号、角色与可管门店；字段为空表示不修改")
    @RequiresPerm(Perm.ACCOUNT_MANAGE)
    @Audited(action = "ACCOUNT_UPDATE", targetType = "ACCOUNT", targetIdArg = 0)
    @PostMapping("/accounts/{userId}")
    public R<AccountView> updateAccount(@PathVariable Long userId,
                                        @RequestBody AccountUpdateCommand cmd) {
        return R.ok(accountService.update(userId, cmd));
    }

    @Operation(summary = "解锁账号", description = "清除登录失败次数与锁定时间")
    @RequiresPerm(Perm.ACCOUNT_MANAGE)
    @Audited(action = "ACCOUNT_UNLOCK", targetType = "ACCOUNT", targetIdArg = 0)
    @PostMapping("/accounts/{userId}/unlock")
    public R<String> unlockAccount(@PathVariable Long userId) {
        accountService.unlock(userId);
        return R.ok("账号已解锁，可以重新登录");
    }
}
