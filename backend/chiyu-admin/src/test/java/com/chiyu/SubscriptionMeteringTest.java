package com.chiyu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.common.BizException;
import com.chiyu.domain.AiUsageLedger;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.StoreSubscriptionCommand;
import com.chiyu.merchant.ServiceGuard;
import com.chiyu.merchant.TenantSubscriptionService;
import com.chiyu.metering.AiUsageService;
import com.chiyu.repository.AiUsageLedgerMapper;
import com.chiyu.repository.TenantMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 门店级订阅与 AI 计量：6 秒取整、短通话免计费、按话单幂等、封顶回落。
 */
@SpringBootTest
@ActiveProfiles("local")
class SubscriptionMeteringTest {

    @Autowired
    private AiUsageService aiUsageService;

    @Autowired
    private AiUsageLedgerMapper ledgerMapper;

    @Autowired
    private ServiceGuard serviceGuard;

    @Autowired
    private TenantMapper tenantMapper;

    @Autowired
    private TenantSubscriptionService tenantSubscriptionService;

    @Test
    @DisplayName("AI 计费：6 秒取整，不足 5 秒不计费，同一话单不重复计费")
    void billingRoundingAndIdempotency() {
        Long tenantId = 1002L;
        LocalDateTime answered = LocalDateTime.now().minusSeconds(10);
        String callId = "TEST-ROUND-" + System.nanoTime();
        try {
            AiUsageLedger first = aiUsageService.recordCall(tenantId, callId, 1,
                    answered, answered.plusSeconds(10), null);
            assertThat(first.getBillableSeconds()).isEqualTo(12);

            // 同一话单重复上报（转人工后又挂机）不应重复计费
            AiUsageLedger again = aiUsageService.recordCall(tenantId, callId, 1,
                    answered, answered.plusSeconds(20), null);
            assertThat(again.getId()).isEqualTo(first.getId());
            assertThat(again.getBillableSeconds()).isEqualTo(12);
            assertThat(ledgerMapper.selectCount(new LambdaQueryWrapper<AiUsageLedger>()
                    .eq(AiUsageLedger::getProviderCallId, callId))).isEqualTo(1);

            String shortId = "TEST-SHORT-" + System.nanoTime();
            AiUsageLedger tooShort = aiUsageService.recordCall(tenantId, shortId, 1,
                    answered, answered.plusSeconds(3), null);
            assertThat(tooShort.getBillableSeconds()).isZero();
            assertThat(tooShort.getExcludedReason()).isEqualTo("TOO_SHORT");

            ledgerMapper.delete(new LambdaQueryWrapper<AiUsageLedger>()
                    .eq(AiUsageLedger::getProviderCallId, shortId));
        } finally {
            ledgerMapper.delete(new LambdaQueryWrapper<AiUsageLedger>()
                    .eq(AiUsageLedger::getProviderCallId, callId));
        }
    }

    @Test
    @DisplayName("AI 分钟达到封顶：拒绝来电并把电话还给门店")
    void quotaCapFallsBackToOwnPhone() {
        Long tenantId = 1001L;
        String callId = "TEST-CAP-" + System.nanoTime();
        Tenant original = tenantMapper.selectById(tenantId);
        try {
            AiUsageLedger ledger = new AiUsageLedger();
            ledger.setTenantId(tenantId);
            ledger.setProviderCallId(callId);
            ledger.setDirection(1);
            ledger.setAnsweredAt(LocalDateTime.now());
            ledger.setEndedAt(LocalDateTime.now());
            ledger.setBillableSeconds(1000 * 60);
            ledger.setCreatedAt(LocalDateTime.now());
            ledgerMapper.insert(ledger);

            ServiceGuard.ServiceState state = serviceGuard.state(tenantId);
            assertThat(state.status()).isEqualTo(ServiceGuard.Status.AI_QUOTA_EXCEEDED);
            assertThat(state.usable()).isFalse();

            assertThatThrownBy(() -> serviceGuard.assertCallAvailable(tenantId))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("封顶")
                    .hasMessageContaining("原号码");
            assertThat(tenantMapper.selectById(tenantId).getTransferEnabled()).isZero();
        } finally {
            ledgerMapper.delete(new LambdaQueryWrapper<AiUsageLedger>()
                    .eq(AiUsageLedger::getProviderCallId, callId));
            tenantMapper.update(null, new LambdaUpdateWrapper<Tenant>()
                    .eq(Tenant::getId, tenantId)
                    .set(Tenant::getTransferEnabled, original.getTransferEnabled()));
        }
    }

    @Test
    @DisplayName("套餐依赖：营销活动必须同时开通患者小程序")
    void marketingRequiresMiniapp() {
        StoreSubscriptionCommand cmd = new StoreSubscriptionCommand("GROWTH", List.of(1001L),
                LocalDate.of(2026, 1, 1), LocalDate.of(2027, 6, 30), true,
                List.of("base", "kb", "clinic", "marketing"));
        assertThatThrownBy(() -> tenantSubscriptionService.apply(7001L, cmd))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("小程序");
    }
}
