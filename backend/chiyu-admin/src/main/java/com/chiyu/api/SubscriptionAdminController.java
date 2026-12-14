package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.dto.MerchantSubscriptionsView;
import com.chiyu.dto.StoreSubscriptionCommand;
import com.chiyu.merchant.TenantSubscriptionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台维护门店订阅。计费单位是门店：同一商户下可给不同门店买不同套餐。
 */
@Tag(name = "门店订阅", description = "门店套餐、服务期、模块与 AI 分钟额度")
@RestController
@RequestMapping("/api/v1/admin/merchants/{id}/subscriptions")
@RequiresPerm(Perm.MERCHANT_VIEW)
public class SubscriptionAdminController {

    private final TenantSubscriptionService subscriptionService;

    public SubscriptionAdminController(TenantSubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @Operation(summary = "门店订阅列表", description = "逐门店展示套餐、模块、本月 AI 用量与预计超量")
    @GetMapping
    public R<MerchantSubscriptionsView> view(@PathVariable Long id) {
        return R.ok(subscriptionService.view(id));
    }

    @Operation(summary = "保存门店订阅", description = "可批量应用到多个门店；关闭 AI 接听会立即回落门店号码")
    @RequiresPerm(Perm.MERCHANT_MANAGE)
    @Audited(action = "TENANT_SUBSCRIPTION", targetType = "MERCHANT", targetIdArg = 0)
    @PostMapping
    public R<MerchantSubscriptionsView> save(@PathVariable Long id,
                                             @Valid @RequestBody StoreSubscriptionCommand cmd) {
        return R.ok(subscriptionService.apply(id, cmd));
    }
}
