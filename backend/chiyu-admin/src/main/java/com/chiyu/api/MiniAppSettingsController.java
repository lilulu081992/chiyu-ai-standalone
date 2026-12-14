package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.dto.MiniAppSettingsView;
import com.chiyu.dto.StoreMiniAppCodeView;
import com.chiyu.merchant.MiniAppSettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 门店小程序设置（增长包）。
 * <p>
 * 与平台“门店管理”里的跨门店小程序码不同，这里只面向当前门店，
 * 由 miniapp:view / miniapp:manage 控制，未订阅增长包时菜单与接口都不下发。
 */
@Tag(name = "小程序设置", description = "门店小程序码与开通状态")
@RestController
@RequestMapping("/api/v1/admin/miniapp")
@RequiresPerm(Perm.MINIAPP_VIEW)
public class MiniAppSettingsController {

    private final MiniAppSettingsService miniAppSettingsService;

    public MiniAppSettingsController(MiniAppSettingsService miniAppSettingsService) {
        this.miniAppSettingsService = miniAppSettingsService;
    }

    @Operation(summary = "小程序开通状态", description = "小程序/营销/AI 电话是否已开通，以及扫码入口参数")
    @GetMapping("/settings")
    public R<MiniAppSettingsView> settings() {
        return R.ok(miniAppSettingsService.settings());
    }

    @Operation(summary = "生成当前门店小程序码", description = "scene 固定为 storeId=当前门店，扫码进入本店首页")
    @RequiresPerm(Perm.MINIAPP_MANAGE)
    @Audited(action = "MINIAPP_CODE", targetType = "MINIAPP")
    @PostMapping("/qrcode")
    public R<StoreMiniAppCodeView> qrcode() {
        return R.ok(miniAppSettingsService.qrcode());
    }
}
