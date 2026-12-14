package com.chiyu;

import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.RoleCode;
import com.chiyu.dto.AccountCommand;
import com.chiyu.dto.InitialCredential;
import com.chiyu.merchant.AccountService;
import com.chiyu.sms.SmsSender;
import com.chiyu.sms.SmsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 短信通知：开通账号、重置密码、忘记密码三条链路。
 * <p>
 * 短信通道本身用 Mock 替换，只验证"该发的时候发了、模板变量对不对"，
 * 不依赖阿里云网络，也不会真的给客户发短信。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Transactional
class SmsNotificationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AccountService accountService;

    @Autowired
    private SmsService smsService;

    @MockBean
    private SmsSender smsSender;

    @AfterEach
    void clear() {
        AuthContext.clear();
    }

    @Test
    @DisplayName("开通账号：初始密码通过短信发送给客户")
    @SuppressWarnings("unchecked")
    void createAccountSendsInitialPassword() {
        AuthContext.set(new AuthUser(8001L, "admin", "平台管理员",
                AuthUser.TYPE_PLATFORM, Map.of(), false));

        InitialCredential credential = accountService.createForTenants(List.of(1001L),
                new AccountCommand("13912345678", "测试店长", "13912345678",
                        RoleCode.TENANT_ADMIN, List.of(1001L)));

        ArgumentCaptor<Map<String, String>> params = ArgumentCaptor.forClass(Map.class);
        verify(smsSender).send(eq("13912345678"), eq("ACCOUNT_CREATED"), params.capture());
        assertThat(params.getValue()).containsEntry("username", "13912345678")
                .containsEntry("password", credential.initialPassword());
        assertThat(credential.notice()).contains("短信发送");
    }

    @Test
    @DisplayName("重置密码：新密码通过短信发送给账号绑定手机号")
    @SuppressWarnings("unchecked")
    void resetPasswordSendsNewPassword() {
        AuthContext.set(new AuthUser(8002L, "13900001111", "王店长",
                AuthUser.TYPE_MERCHANT,
                Map.of(1001L, RoleCode.TENANT_ADMIN, 1002L, RoleCode.TENANT_ADMIN), false));

        InitialCredential credential = accountService.resetPassword(8003L);

        ArgumentCaptor<Map<String, String>> params = ArgumentCaptor.forClass(Map.class);
        verify(smsSender).send(eq("13900001234"), eq("PASSWORD_RESET"), params.capture());
        assertThat(params.getValue()).containsEntry("password", credential.initialPassword());
        assertThat(credential.notice()).contains("短信发送");
    }

    @Test
    @DisplayName("开通账号：手机号格式不正确时直接拒绝，不创建账号也不发短信")
    void createAccountRejectsInvalidPhone() {
        AuthContext.set(new AuthUser(8001L, "admin", "平台管理员",
                AuthUser.TYPE_PLATFORM, Map.of(), false));

        assertThatThrownBy(() -> accountService.createForTenants(List.of(1001L),
                new AccountCommand("invalid-phone-user", "测试", "12345",
                        RoleCode.STAFF, List.of(1001L))))
                .hasMessageContaining("手机号格式不正确");
        verifyNoInteractions(smsSender);
    }

    @Test
    @DisplayName("短信出口统一校验手机号，非法号码不会提交给运营商")
    void smsServiceRejectsInvalidPhone() {
        assertThatThrownBy(() -> smsService.sendPasswordReset("12345", "Abc12345"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("手机号格式不正确");
        verifyNoInteractions(smsSender);
    }

    private void login(String username, String password, int expectedStatus, int expectedCode) throws Exception {
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("username", username, "password", password))))
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.code").value(expectedCode));
    }
}
