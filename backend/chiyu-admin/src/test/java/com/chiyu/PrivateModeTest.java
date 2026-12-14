package com.chiyu;

import com.chiyu.common.tenant.PrivateMode;
import com.chiyu.merchant.ServiceGuard;
import com.chiyu.module.ModuleCatalog;
import com.chiyu.module.TenantModuleService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 单诊所私有化模式验证。
 * <p>
 * 私有化模式把 SaaS 的计费治理（租户授权、模块订阅、服务期、AI 额度）短路，
 * 但必须保留登录、角色与审计。这里验证短路行为与配置边界。
 */
@SpringBootTest
@ActiveProfiles("local")
@TestPropertySource(properties = "chiyu.private.fixed-tenant-id=1001")
class PrivateModeTest {

    @Autowired
    private PrivateMode privateMode;

    @Autowired
    private TenantModuleService moduleService;

    @Autowired
    private ServiceGuard serviceGuard;

    @AfterEach
    void clearContext() {
        com.chiyu.common.tenant.TenantContext.clear();
    }

    @Test
    @DisplayName("私有化模式启用时固定租户为配置值")
    void fixedTenantIsExposed() {
        assertThat(privateMode.isEnabled()).isTrue();
        assertThat(privateMode.fixedTenantId()).isEqualTo(1001L);
        assertThat(privateMode.skipBillingGates()).isTrue();
    }

    @Test
    @DisplayName("私有化模式下所有模块视为已启用")
    void allModulesEnabled() {
        assertThat(moduleService.enabledModules(1001L))
                .containsExactlyInAnyOrderElementsOf(ModuleCatalog.allModuleCodes());
        assertThat(moduleService.isEnabled(1001L, ModuleCatalog.AI_INBOUND)).isTrue();
    }

    @Test
    @DisplayName("私有化模式下服务状态恒为可用，不受合同期与额度影响")
    void serviceAlwaysUsable() {
        ServiceGuard.ServiceState state = serviceGuard.state(1001L);
        assertThat(state.usable()).isTrue();
        assertThat(state.status()).isEqualTo(ServiceGuard.Status.VALID);
    }

    @Test
    @DisplayName("非法租户配置启动即失败")
    void invalidConfigRejected() {
        assertThatThrownBy(() -> new PrivateMode("not-a-number"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("必须是数字");
        assertThatThrownBy(() -> new PrivateMode("0"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("必须大于 0");
    }

    @Test
    @DisplayName("未配置租户 ID 时为 SaaS 模式")
    void saasModeByDefault() {
        PrivateMode saas = new PrivateMode("");
        assertThat(saas.isEnabled()).isFalse();
        assertThat(saas.fixedTenantId()).isNull();
        assertThat(saas.skipBillingGates()).isFalse();
    }
}
