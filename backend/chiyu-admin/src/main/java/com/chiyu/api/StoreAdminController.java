package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.auth.TenantOptional;
import com.chiyu.common.R;
import com.chiyu.dto.StoreAdminView;
import com.chiyu.dto.StoreCommand;
import com.chiyu.dto.StoreMiniAppCodeView;
import com.chiyu.merchant.MiniAppCodeService;
import com.chiyu.merchant.StoreAdminService;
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
 * 平台门店管理。
 * <p>
 * 平台跨商户维护全部门店；商户侧仍从商户详情进入，
 * 这样“合同门店数上限”和“自动授权管理员”不会被绕过。
 */
@Tag(name = "门店管理", description = "跨商户查看、维护与停用门店")
@RestController
@RequestMapping("/api/v1/admin/stores")
@TenantOptional
@RequiresPerm(Perm.STORE_MANAGE)
public class StoreAdminController {

    private final StoreAdminService storeAdminService;
    private final MiniAppCodeService miniAppCodeService;

    public StoreAdminController(StoreAdminService storeAdminService,
                                MiniAppCodeService miniAppCodeService) {
        this.storeAdminService = storeAdminService;
        this.miniAppCodeService = miniAppCodeService;
    }

    @Operation(summary = "门店列表", description = "平台查看全部门店，支持按门店/商户/号码搜索")
    @GetMapping
    public R<List<StoreAdminView>> list(@RequestParam(required = false) String keyword) {
        return R.ok(storeAdminService.list(keyword));
    }

    @Operation(summary = "门店详情", description = "编辑表单回显用，避免列表未加载时拿不到字段")
    @GetMapping("/{id}")
    public R<StoreAdminView> detail(@PathVariable Long id) {
        return R.ok(storeAdminService.detail(id));
    }

    @Operation(summary = "保存门店资料", description = "门店名称、公布号码必填；转移落地号码选填")
    @Audited(action = "STORE_UPDATE", targetType = "STORE", targetIdArg = 0)
    @PostMapping("/{id}")
    public R<StoreAdminView> update(@PathVariable Long id, @Valid @RequestBody StoreCommand cmd) {
        return R.ok(storeAdminService.update(id, cmd));
    }

    @Operation(summary = "启用/停用门店", description = "停用同时关闭呼叫转移，电话回落到门店原号码")
    @Audited(action = "STORE_STATUS", targetType = "STORE", targetIdArg = 0)
    @PostMapping("/{id}/status")
    public R<StoreAdminView> status(@PathVariable Long id, @RequestParam int status) {
        return R.ok(storeAdminService.setStatus(id, status));
    }

    @Operation(summary = "生成门店小程序码", description = "小程序码 scene 携带 storeId，扫码进入该门店首页")
    @Audited(action = "STORE_MINIAPP_CODE", targetType = "STORE", targetIdArg = 0)
    @PostMapping("/{id}/miniapp-code")
    public R<StoreMiniAppCodeView> miniAppCode(@PathVariable Long id) {
        return R.ok(miniAppCodeService.generate(id));
    }

    @Operation(summary = "新增门店", description = "走商户合同上限校验，并自动授权该商户现有管理员")
    @Audited(action = "STORE_CREATE", targetType = "STORE")
    @PostMapping
    public R<StoreAdminView> create(@RequestParam Long merchantId,
                                    @Valid @RequestBody StoreCommand cmd) {
        return R.ok(storeAdminService.create(merchantId, cmd));
    }
}
