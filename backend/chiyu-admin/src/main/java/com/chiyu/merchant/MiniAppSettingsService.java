package com.chiyu.merchant;

import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.MiniAppSettingsView;
import com.chiyu.dto.StoreMiniAppCodeView;
import com.chiyu.module.ModuleCatalog;
import com.chiyu.module.TenantModuleService;
import com.chiyu.repository.TenantMapper;
import org.springframework.stereotype.Service;

/**
 * 门店自助查看小程序入口。
 * <p>
 * 作用域严格取自登录态 {@link TenantContext#require()}，只能看/生成自己门店的小程序码。
 */
@Service
public class MiniAppSettingsService {

    private static final String ENTRY_PAGE = "pages/home/index";

    private final TenantMapper tenantMapper;
    private final TenantModuleService moduleService;
    private final MiniAppCodeService miniAppCodeService;

    public MiniAppSettingsService(TenantMapper tenantMapper,
                                  TenantModuleService moduleService,
                                  MiniAppCodeService miniAppCodeService) {
        this.tenantMapper = tenantMapper;
        this.moduleService = moduleService;
        this.miniAppCodeService = miniAppCodeService;
    }

    public MiniAppSettingsView settings() {
        Long storeId = TenantContext.require();
        Tenant store = tenantMapper.selectById(storeId);
        if (store == null) {
            throw new BizException(40441, "门店不存在");
        }
        return new MiniAppSettingsView(storeId, store.getName(), store.getAddress(),
                store.getPublicPhone(),
                moduleService.isEnabled(storeId, ModuleCatalog.MINIAPP),
                moduleService.isEnabled(storeId, ModuleCatalog.MARKETING),
                moduleService.isEnabled(storeId, ModuleCatalog.AI_INBOUND),
                ENTRY_PAGE, "storeId=" + storeId);
    }

    public StoreMiniAppCodeView qrcode() {
        return miniAppCodeService.generate(TenantContext.require());
    }
}
