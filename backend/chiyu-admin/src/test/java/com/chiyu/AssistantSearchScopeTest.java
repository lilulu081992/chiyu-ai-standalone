package com.chiyu;

import com.chiyu.assistant.AssistantService;
import com.chiyu.assistant.LlmCallResult;
import com.chiyu.assistant.LlmClient;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.RoleCode;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.dto.AssistantCommands.QueryCommand;
import com.chiyu.dto.AssistantCommands.SearchResult;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.clinic.ClinicPatientService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * v24：AI 助理检索的门店/医生隔离测试。
 * <p>
 * 用 MockBean 把大模型固定成"返回 PATIENT 检索分类"，绕开 mock 档的词典降级，
 * 从而真正走到检索通道，验证硬约束：只能看当前门店、医生只能看本人患者。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class AssistantSearchScopeTest {

    @Autowired private AssistantService assistantService;
    @Autowired private ClinicPatientService patientService;

    @MockBean private LlmClient llmClient;

    @BeforeEach
    void setUp() {
        when(llmClient.available()).thenReturn(true);
        // v25：分类改走带计量的 chatWithResult，mock 必须显式 stub，不能用接口默认方法
        when(llmClient.chatWithResult(anyString(), anyString())).thenAnswer(inv -> LlmCallResult.ok(
                "{\"kind\":\"SEARCH\",\"metric\":null,\"year\":null,\"chart\":null,"
                        + "\"valueMode\":null,\"days\":null,\"searchType\":\"PATIENT\","
                        + "\"keyword\":\"隔离测试\",\"confidence\":0.95}", 10, 5));
        TenantContext.set(1001L);
        AuthContext.set(new AuthUser(9001L, "tester", "测试", AuthUser.TYPE_PLATFORM,
                Map.of(1001L, RoleCode.PLATFORM_ADMIN), false));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        AuthContext.clear();
    }

    private ClinicPatient newPatient(String name) {
        return patientService.create(new PatientCommand(null, name, "138" + random8(), "女",
                LocalDate.of(1990, 1, 1), null, null, null, null, null,
                null, null, "自然到店", "成人", null));
    }

    private static String random8() {
        return String.valueOf(10000000 + (int) (Math.random() * 89999999));
    }

    @Test
    @DisplayName("门店隔离：只能搜到当前门店(1001)的患者，别店(1002)患者搜不到")
    void tenantIsolation() {
        String uniq = "隔离" + UUID.randomUUID().toString().substring(0, 6);
        newPatient(uniq); // 写入当前门店 1001

        // 切到 1002 门店上下文搜索同一关键词，应搜不到 1001 的患者
        TenantContext.set(1002L);
        AuthContext.set(new AuthUser(9001L, "tester", "测试", AuthUser.TYPE_PLATFORM,
                Map.of(1002L, RoleCode.PLATFORM_ADMIN), false));
        when(llmClient.chatWithResult(anyString(), anyString())).thenAnswer(inv -> LlmCallResult.ok(
                "{\"kind\":\"SEARCH\",\"searchType\":\"PATIENT\",\"keyword\":\"" + uniq + "\",\"confidence\":0.95}", 10, 5));

        SearchResult r = (SearchResult) assistantService.ask(new QueryCommand("找" + uniq, null, null));
        assertThat(r.searchType()).isEqualTo("PATIENT");
        assertThat(r.hits()).noneMatch(h -> uniq.equals(h.name()));
        assertThat(r.scope()).isEqualTo("ALL");
        assertThat(r.caliber()).contains("本门店");
    }

    @Test
    @DisplayName("本店管理员：能搜到本店患者")
    void tenantAdminCanSearchOwnStore() {
        String uniq = "隔离" + UUID.randomUUID().toString().substring(0, 6);
        newPatient(uniq);
        when(llmClient.chatWithResult(anyString(), anyString())).thenAnswer(inv -> LlmCallResult.ok(
                "{\"kind\":\"SEARCH\",\"searchType\":\"PATIENT\",\"keyword\":\"" + uniq + "\",\"confidence\":0.95}", 10, 5));

        SearchResult r = (SearchResult) assistantService.ask(new QueryCommand("找" + uniq, null, null));
        assertThat(r.hits()).anyMatch(h -> uniq.equals(h.name()));
    }
}
