package com.chiyu.api;

import com.chiyu.auth.AuthContext;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.dto.AccountCommand;
import com.chiyu.dto.AccountView;
import com.chiyu.dto.InitialCredential;
import com.chiyu.merchant.AccountService;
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

/**
 * 商户自助：管理本门店的账号。
 * <p>
 * 与 {@code AdminController} 的差别是作用域：这里永远只作用于**当前选中的门店**，
 * 门店来自登录态授权，不由请求方指定。商户管理员因此不可能操作到别家门。
 */
@Tag(name = "账号管理", description = "商户管理员维护本门店账号")
@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @Operation(summary = "账号列表：平台看全平台，商户只看当前门店")
    @RequiresPerm(Perm.ACCOUNT_VIEW)
    @GetMapping
    public R<List<AccountView>> list() {
        // R4-06：平台管理员无租户头时应看到全平台账号，而不是 500；
        // 带租户头时按该门店筛选。商户账号强制只看当前授权门店。
        boolean platform = AuthContext.get() != null && AuthContext.get().isPlatform();
        if (platform) {
            Long tenantId = TenantContext.get();
            if (tenantId != null) {
                return R.ok(accountService.listForTenant(tenantId));
            }
            return R.ok(accountService.search(null));
        }
        return R.ok(accountService.listForTenant(TenantContext.require()));
    }

    @Operation(summary = "开通本门店账号", description = "只能开通商户管理员或门店员工，不能开通平台账号")
    @RequiresPerm(Perm.ACCOUNT_MANAGE)
    @PostMapping
    public R<InitialCredential> create(@Valid @RequestBody AccountCommand cmd) {
        return R.ok(accountService.createForTenants(List.of(TenantContext.require()), cmd));
    }

    @Operation(summary = "重置本门店账号密码")
    @RequiresPerm(Perm.ACCOUNT_MANAGE)
    @PostMapping("/{userId}/reset-password")
    public R<InitialCredential> resetPassword(@PathVariable Long userId) {
        return R.ok(accountService.resetPassword(userId));
    }

    @Operation(summary = "停用/启用本门店账号")
    @RequiresPerm(Perm.ACCOUNT_MANAGE)
    @PostMapping("/{userId}/status")
    public R<String> setStatus(@PathVariable Long userId, @RequestParam int status) {
        accountService.setStatus(userId, status);
        return R.ok(status == 1 ? "账号已启用" : "账号已停用");
    }
}
