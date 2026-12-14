package com.chiyu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.assistant.AssistantService;
import com.chiyu.assistant.AssistantUsageService;
import com.chiyu.assistant.TenantLlmConfigService;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.RoleCode;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.AiAssistantUsage;
import com.chiyu.domain.TenantLlmConfig;
import com.chiyu.dto.AssistantCommands.ChartResult;
import com.chiyu.dto.AssistantCommands.QueryCommand;
import com.chiyu.repository.AiAssistantUsageMapper;
import com.chiyu.repository.TenantLlmConfigMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v25：门店 Key 加密落库 + 用量门店隔离 + 无 Key 行为。
 */
@SpringBootTest
@ActiveProfiles("local")
@TestPropertySource(properties = "chiyu.assistant.llm.key-secret=unit-test-master-secret")
@Transactional
class AssistantKeyScopeTest {

    @Autowired private TenantLlmConfigService configService;
    @Autowired private TenantLlmConfigMapper configMapper;
    @Autowired private AssistantUsageService usageService;
    @Autowired private AiAssistantUsageMapper usageMapper;
    @Autowired private AssistantService assistantService;

    @BeforeEach
    void setUp() {
        switchTenant(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        AuthContext.clear();
    }

    private void switchTenant(Long tenantId) {
        TenantContext.set(tenantId);
        AuthContext.set(new AuthUser(9100L, "keytest", "Key测试", AuthUser.TYPE_PLATFORM,
                Map.of(tenantId, RoleCode.PLATFORM_ADMIN), false));
    }

    private String freshKey() {
        return "sk-" + UUID.randomUUID().toString().replace("-", "").substring(0, 32);
    }

    @Test
    @DisplayName("保存后数据库只有密文和掩码，明文不落库，接口状态不回显明文")
    void keyStoredAsCipherOnly() {
        String plain = freshKey();
        configService.save(new TenantLlmConfigService.ModelConfigCommand(null, null, null, plain));

        TenantLlmConfig row = configMapper.selectOne(new LambdaQueryWrapper<TenantLlmConfig>()
                .eq(TenantLlmConfig::getTenantId, 1001L));
        assertThat(row).isNotNull();
        assertThat(row.getKeyCipher()).isNotBlank().doesNotContain(plain);
        assertThat(row.getKeyMask()).doesNotContain(plain.substring(3));
        assertThat(configService.status().configured()).isTrue();
        assertThat(configService.status().mask()).doesNotContain(plain.substring(3));
        // 内存解密仅用于发请求
        assertThat(configService.activeConfig().apiKey()).isEqualTo(plain);
    }

    @Test
    @DisplayName("格式不合法的 Key 被拒绝")
    void rejectBadFormat() {
        String bad = "not-a-key-1234567890";
        assertThatThrownBy(() -> configService.save(
                new TenantLlmConfigService.ModelConfigCommand(null, null, null, bad)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("格式不正确");
    }

    @Test
    @DisplayName("模型与地址有默认值；自定义模型可保存，留空 Key 保留原密文")
    void modelDefaultsAndUpdateWithoutKey() {
        String key = freshKey();
        configService.save(new TenantLlmConfigService.ModelConfigCommand("HUNYUAN", null, null, key));
        var s1 = configService.status();
        assertThat(s1.provider()).isEqualTo("HUNYUAN");
        assertThat(s1.model()).isEqualTo("hunyuan");
        assertThat(s1.baseUrl()).contains("hunyuan");

        TenantLlmConfig before = configMapper.selectOne(new LambdaQueryWrapper<TenantLlmConfig>()
                .eq(TenantLlmConfig::getTenantId, 1001L));
        String cipherBefore = before.getKeyCipher();

        // 只改模型和地址，Key 留空：原密文必须原样保留
        configService.save(new TenantLlmConfigService.ModelConfigCommand(
                "CUSTOM", "my-model", "https://gw.example.com/v1", ""));
        TenantLlmConfig after = configMapper.selectOne(new LambdaQueryWrapper<TenantLlmConfig>()
                .eq(TenantLlmConfig::getTenantId, 1001L));
        assertThat(after.getKeyCipher()).isEqualTo(cipherBefore);
        assertThat(configService.status().model()).isEqualTo("my-model");
        assertThat(configService.status().baseUrl()).isEqualTo("https://gw.example.com/v1");
        assertThat(configService.activeConfig().apiKey()).isEqualTo(key);
    }

    @Test
    @DisplayName("非法模型名与非法接口地址被拒绝")
    void rejectBadModelAndUrl() {
        assertThatThrownBy(() -> configService.save(new TenantLlmConfigService.ModelConfigCommand(
                "CUSTOM", "bad model name", "https://gw.example.com", freshKey())))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("模型名格式不正确");

        assertThatThrownBy(() -> configService.save(new TenantLlmConfigService.ModelConfigCommand(
                "CUSTOM", "my-model", "ftp://gw.example.com", freshKey())))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("接口地址格式不正确");
    }

    @Test
    @DisplayName("用量按场景区分：报表与电话各记各的")
    void usageSceneIsolation() {
        AiAssistantUsage report = new AiAssistantUsage();
        report.setTenantId(1001L);
        report.setCallType("CLASSIFY");
        report.setStatus("SUCCESS");
        report.setPromptTokens(10);
        report.setCreatedAt(LocalDateTime.now());
        usageMapper.insert(report);

        AiAssistantUsage call = new AiAssistantUsage();
        call.setTenantId(1001L);
        call.setCallType("DIALOGUE_INTENT");
        call.setStatus("FAIL");
        call.setErrorCode("TIMEOUT");
        call.setCreatedAt(LocalDateTime.now());
        usageMapper.insert(call);

        var onlyReport = usageService.summary(null, "CLASSIFY");
        assertThat(onlyReport.totalCalls()).isEqualTo(1);
        assertThat(onlyReport.promptTokens()).isEqualTo(10);

        var onlyCall = usageService.summary(null, "DIALOGUE_INTENT");
        assertThat(onlyCall.totalCalls()).isEqualTo(1);
        assertThat(onlyCall.failCalls()).isEqualTo(1);

        assertThat(usageService.summary(null, "ALL").totalCalls()).isEqualTo(2);
    }

    @Test
    @DisplayName("停用后门店 Key 不再可用")
    void removeKey() {
        configService.save(new TenantLlmConfigService.ModelConfigCommand(null, null, null, freshKey()));
        configService.remove();
        assertThat(configService.status().configured()).isFalse();
        assertThat(configService.activeConfig()).isNull();
    }

    @Test
    @DisplayName("未配置 Key：固定报表仍走规则兜底，并在结果里给出明确提示")
    void reportFallsBackWithWarning() {
        Object r = assistantService.ask(new QueryCommand("今年每月实收趋势", null, null));
        assertThat(r).isInstanceOf(ChartResult.class);
        ChartResult chart = (ChartResult) r;
        assertThat(chart.warnings()).anyMatch(w -> w.contains("未配置门店 API Key"));
    }

    @Test
    @DisplayName("未配置 Key：检索类问题给出明确提示，而不是含糊的答不了")
    void searchGivesExplicitHint() {
        assertThatThrownBy(() -> assistantService.ask(new QueryCommand("帮我找张慧敏", null, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("配置门店 API Key");
    }

    @Test
    @DisplayName("用量严格按门店隔离：只统计当前租户，别店流水不可见")
    void usageTenantIsolation() {
        insertUsage(1001L, "SUCCESS", null, 10, 5);
        insertUsage(1001L, "FAIL", "TIMEOUT", 0, 0);
        switchTenant(1002L);
        insertUsage(1002L, "SUCCESS", null, 99, 99);

        switchTenant(1001L);
        AssistantUsageService.UsageSummary s = usageService.summary(null);
        assertThat(s.totalCalls()).isEqualTo(2);
        assertThat(s.successCalls()).isEqualTo(1);
        assertThat(s.failCalls()).isEqualTo(1);
        assertThat(s.promptTokens()).isEqualTo(10);
        assertThat(s.completionTokens()).isEqualTo(5);
        assertThat(s.daily()).hasSize(1);

        switchTenant(1002L);
        AssistantUsageService.UsageSummary other = usageService.summary(null);
        assertThat(other.totalCalls()).isEqualTo(1);
        assertThat(other.promptTokens()).isEqualTo(99);
    }

    private void insertUsage(Long tenantId, String status, String errorCode, int prompt, int completion) {
        AiAssistantUsage row = new AiAssistantUsage();
        row.setTenantId(tenantId);
        row.setUserId(9100L);
        row.setCallType("CLASSIFY");
        row.setStatus(status);
        row.setErrorCode(errorCode);
        row.setPromptTokens(prompt);
        row.setCompletionTokens(completion);
        row.setLatencyMs(100);
        row.setCreatedAt(LocalDateTime.now());
        usageMapper.insert(row);
    }
}
