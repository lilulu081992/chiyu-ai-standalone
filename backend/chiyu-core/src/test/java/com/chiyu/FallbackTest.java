package com.chiyu;

import com.chiyu.callcontrol.CallControlProvider;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Tenant;
import com.chiyu.fallback.FallbackService;
import com.chiyu.fallback.SimpleFallbackGuard;
import com.chiyu.repository.TenantMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 降级与熔断验证。
 * <p>
 * L3 是服务模式的保险丝：触发后必须真的把呼叫转移关掉，让电话回到门店原号码。
 * 如果这条不成立，一次故障就可能直接丢掉客户。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class FallbackTest {

    @Autowired
    private FallbackService fallbackService;

    @Autowired
    private CallControlProvider callControl;

    @Autowired
    private TenantMapper tenantMapper;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("熔断器：连续 3 次失败才熔断，中途成功会清零")
    void guardTripsOnlyOnConsecutiveFailures() {
        SimpleFallbackGuard guard = new SimpleFallbackGuard(3);

        assertThat(guard.recordFailure("ASR")).isFalse();
        assertThat(guard.recordFailure("ASR")).isFalse();
        assertThat(guard.isTripped()).isFalse();

        // 一次成功清零
        guard.recordSuccess("ASR");
        assertThat(guard.recordFailure("ASR")).isFalse();
        assertThat(guard.isTripped()).isFalse();

        // 再连续三次
        guard.recordFailure("ASR");
        guard.recordFailure("ASR");
        assertThat(guard.recordFailure("ASR")).isTrue();
        assertThat(guard.isTripped()).isTrue();
        assertThat(guard.tripReason()).contains("ASR");
    }

    @Test
    @DisplayName("L3 触发后，门店呼叫转移被关闭，电话回到原号码")
    void l3DisablesTransfer() {
        Tenant store = tenantMapper.selectById(1001L);
        callControl.enableTransfer(store.getId(), store.getPublicPhone(), store.getTransferNumber());
        assertThat(callControl.queryState(1001L)).isEqualTo(CallControlProvider.TransferState.ENABLED);

        fallbackService.trip("SPEECH", "语音服务连续不可用");

        assertThat(fallbackService.isTripped()).isTrue();
        assertThat(callControl.queryState(1001L)).isEqualTo(CallControlProvider.TransferState.DISABLED);

        Tenant after = tenantMapper.selectById(1001L);
        assertThat(after.getTransferEnabled()).isEqualTo(0);
    }

    @Test
    @DisplayName("L3 触发后，对话层改用固定话术而不是继续尝试理解")
    void l3SwitchesToFixedScript() {
        assertThat(fallbackService.shouldUseFixedScript()).isFalse();
        fallbackService.trip("SPEECH", "模拟故障");
        assertThat(fallbackService.shouldUseFixedScript()).isTrue();
    }

    @Test
    @DisplayName("恢复后重新开启转移，熔断状态清零")
    void recoverReopensTransfer() {
        fallbackService.trip("SPEECH", "模拟故障");
        assertThat(callControl.queryState(1001L)).isEqualTo(CallControlProvider.TransferState.DISABLED);

        int opened = fallbackService.recover();

        assertThat(opened).isGreaterThan(0);
        assertThat(fallbackService.isTripped()).isFalse();
        assertThat(callControl.queryState(1001L)).isEqualTo(CallControlProvider.TransferState.ENABLED);

        Tenant after = tenantMapper.selectById(1001L);
        assertThat(after.getTransferEnabled()).isEqualTo(1);
    }
}
