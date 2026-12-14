package com.chiyu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.common.BizException;
import com.chiyu.domain.FallbackEvent;
import com.chiyu.domain.Merchant;
import com.chiyu.domain.Tenant;
import com.chiyu.merchant.MerchantService;
import com.chiyu.merchant.ServiceGuard;
import com.chiyu.repository.FallbackEventMapper;
import com.chiyu.repository.MerchantMapper;
import com.chiyu.repository.TenantMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 服务期守卫验证。守的是一条产品承诺：
 * <b>服务到期或被停用时，电话必须回到门店原号码，绝不能让诊所接不到患者电话。</b>
 * <p>
 * 用「康乐齿科 / 1003」这组数据做试验，它不参与其他用例。
 */
@SpringBootTest
@ActiveProfiles("local")
class ServiceExpiryTest {

    private static final Long MERCHANT_ID = 7002L;
    private static final Long TENANT_ID = 1003L;

    @Autowired
    private ServiceGuard serviceGuard;

    @Autowired
    private MerchantService merchantService;

    @Autowired
    private MerchantMapper merchantMapper;

    @Autowired
    private TenantMapper tenantMapper;

    @Autowired
    private FallbackEventMapper fallbackEventMapper;

    @AfterEach
    void restore() {
        // 恢复原状态，避免影响其他用例
        merchantMapper.update(null, new LambdaUpdateWrapper<Merchant>()
                .eq(Merchant::getId, MERCHANT_ID)
                .set(Merchant::getStatus, 1)
                .set(Merchant::getServiceEnd, LocalDate.of(2026, 12, 31)));
    }

    @Test
    @DisplayName("服务期内状态为 VALID，不拦截来电")
    void validService() {
        // 国贸店所属商户服务期到 2027-06-30，属于正常服务中
        ServiceGuard.ServiceState state = serviceGuard.state(1001L);
        assertThat(state.usable()).isTrue();
        assertThat(state.status()).isEqualTo(ServiceGuard.Status.VALID);
        assertThat(serviceGuard.assertAvailable(1001L).usable()).isTrue();
    }

    @Test
    @DisplayName("服务到期：拒绝来电，并把呼叫转移关掉，写 L3 降级记录")
    void expiredServiceFallsBackToOwnPhone() {
        // 先把转移打开，模拟"服务期内正常接听"
        tenantMapper.update(null, new LambdaUpdateWrapper<Tenant>()
                .eq(Tenant::getId, TENANT_ID)
                .set(Tenant::getTransferEnabled, 1));
        setServiceEnd(LocalDate.now().minusDays(1));

        ServiceGuard.ServiceState state = serviceGuard.state(TENANT_ID);
        assertThat(state.status()).isEqualTo(ServiceGuard.Status.EXPIRED);
        assertThat(state.usable()).isFalse();

        assertThatThrownBy(() -> serviceGuard.assertCallAvailable(TENANT_ID))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("服务已到期")
                .hasMessageContaining("原号码");

        // 电话必须已经回到门店
        assertThat(tenantMapper.selectById(TENANT_ID).getTransferEnabled()).isZero();
        assertThat(latestEvent().getLevel()).isEqualTo("L3");
        assertThat(latestEvent().getDependency()).isEqualTo("SERVICE");
    }

    @Test
    @DisplayName("即将到期（30 天内）仍可用，只是提示续费")
    void expiringStillUsable() {
        setServiceEnd(LocalDate.now().plusDays(10));
        ServiceGuard.ServiceState state = serviceGuard.state(TENANT_ID);
        assertThat(state.status()).isEqualTo(ServiceGuard.Status.EXPIRING);
        assertThat(state.usable()).isTrue();
    }

    @Test
    @DisplayName("停用商户：立刻把旗下门店电话还回去")
    void disableMerchantFallsBackAllStores() {
        tenantMapper.update(null, new LambdaUpdateWrapper<Tenant>()
                .eq(Tenant::getId, TENANT_ID)
                .set(Tenant::getTransferEnabled, 1));

        var view = merchantService.setStatus(MERCHANT_ID, 0);
        assertThat(view.statusText()).isEqualTo("已停用");
        assertThat(tenantMapper.selectById(TENANT_ID).getTransferEnabled()).isZero();
        assertThatThrownBy(() -> serviceGuard.assertAvailable(TENANT_ID))
                .hasMessageContaining("商户已停用");
    }

    private void setServiceEnd(LocalDate end) {
        merchantMapper.update(null, new LambdaUpdateWrapper<Merchant>()
                .eq(Merchant::getId, MERCHANT_ID)
                .set(Merchant::getServiceEnd, end));
    }

    private FallbackEvent latestEvent() {
        return fallbackEventMapper.selectList(new LambdaQueryWrapper<FallbackEvent>()
                        .eq(FallbackEvent::getTenantId, TENANT_ID)
                        .orderByDesc(FallbackEvent::getId)
                        .last("LIMIT 1"))
                .stream().findFirst().orElseThrow();
    }
}
