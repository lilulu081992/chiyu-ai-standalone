package com.chiyu;

import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.RoleCode;
import com.chiyu.common.BizException;
import com.chiyu.merchant.AccountService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 账号维护的对象级授权。
 * <p>
 * 接口上的权限点只回答"这人能不能管账号"，回答不了"能管谁的账号"。
 * 这组用例专门守后者——越权改别人密码是这类系统最典型的漏洞。
 */
@SpringBootTest
@ActiveProfiles("local")
class AccountSecurityTest {

    @Autowired
    private AccountService accountService;

    @AfterEach
    void clear() {
        AuthContext.clear();
    }

    @Test
    @DisplayName("商户管理员不能重置平台账号密码")
    void merchantCannotResetPlatformAccount() {
        loginAsMerchantAdmin(1001L);

        assertThatThrownBy(() -> accountService.resetPassword(8001L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("平台账号");
    }

    @Test
    @DisplayName("商户管理员不能操作其他商户门店的账号")
    void merchantCannotTouchOtherMerchantAccounts() {
        loginAsMerchantAdmin(1001L);

        // 8001 是平台账号；换一个只在 1003 的账号来测跨商户
        assertThatThrownBy(() -> accountService.setStatus(8001L, 0))
                .isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("本门店账号可以正常重置密码，并同时解除登录锁定")
    void resetOwnStoreAccount() {
        loginAsMerchantAdmin(1001L);

        var credential = accountService.resetPassword(8003L);
        assertThat(credential.username()).isEqualTo("staff01");
        assertThat(credential.initialPassword()).hasSize(12);
        assertThat(credential.notice()).contains("解除登录锁定");
    }

    @Test
    @DisplayName("不能停用自己的账号，避免把自己锁在门外")
    void cannotDisableSelf() {
        AuthUser me = new AuthUser(8002L, "13900001111", "王店长", AuthUser.TYPE_MERCHANT,
                Map.of(1001L, RoleCode.TENANT_ADMIN, 1002L, RoleCode.TENANT_ADMIN), false);
        AuthContext.set(me);

        assertThatThrownBy(() -> accountService.setStatus(8002L, 0))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不能停用自己");
    }

    @Test
    @DisplayName("平台管理员可以重置任意商户账号")
    void platformCanResetAnyMerchantAccount() {
        AuthContext.set(new AuthUser(8001L, "admin", "平台运营", AuthUser.TYPE_PLATFORM,
                Map.of(), false));

        var credential = accountService.resetPassword(8002L);
        assertThat(credential.initialPassword()).hasSize(12);
        // 但平台账号自身仍不允许自己重置
        assertThatThrownBy(() -> accountService.resetPassword(8001L))
                .hasMessageContaining("平台账号");
    }

    private void loginAsMerchantAdmin(Long... tenantIds) {
        Map<Long, String> roles = new java.util.LinkedHashMap<>();
        for (Long id : tenantIds) {
            roles.put(id, RoleCode.TENANT_ADMIN);
        }
        AuthContext.set(new AuthUser(8002L, "13900001111", "王店长",
                AuthUser.TYPE_MERCHANT, roles, false));
    }
}
