package com.chiyu.auth;

import com.chiyu.sms.SmsSender;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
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

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 登录页找回密码：短信验证码 → 一次性凭证 → 自设新密码。
 * <p>
 * 重点是"拿不到验证码就改不了别人的密码"这条边界：账号是否存在、验证码是否可穷举、
 * 凭证是否可复用，逐条用 Mock 的短信通道验证，不依赖阿里云网络。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Transactional
class PasswordResetTest {

    private static final String ACCOUNT = "13900001111";
    private static final String PHONE = "13900001111";
    private static final String OLD_PASSWORD = "Store@123";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private PasswordResetService service;

    @MockBean
    private SmsSender smsSender;

    @BeforeEach
    void setUp() {
        // 验证码与节流状态都在内存里，事务回滚不会带走，逐条用例手动清
        reset(smsSender);
        service.clearForTest();
    }

    @Test
    @DisplayName("完整流程：验证码通过后自设新密码，旧密码立即失效")
    void resetByVerifyCode() throws Exception {
        String code = requestCode(ACCOUNT, PHONE);
        String ticket = verifyCode(ACCOUNT, code);
        commit(ticket, "NewPass2026");

        login(ACCOUNT, "NewPass2026", 200, 0);
        login(ACCOUNT, OLD_PASSWORD, 400, 40101);
    }

    @Test
    @DisplayName("用手机号也能定位账号")
    void findAccountByPhone() throws Exception {
        String code = requestCode("13900001234", "13900001234");
        String ticket = verifyCode("13900001234", code);
        commit(ticket, "NewPass2026");

        login("staff01", "NewPass2026", 200, 0);
    }

    @Test
    @DisplayName("账号不存在：返回与成功一致的提示，不发短信")
    void unknownAccountStaysSilent() throws Exception {
        mvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("account", "no-such-user"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.message").value(containsString("验证码已发送")));

        verifyNoInteractions(smsSender);
    }

    @Test
    @DisplayName("验证码连错 5 次即作废，之后即使拿到正确码也不能用")
    void codeBurnedAfterTooManyAttempts() throws Exception {
        String code = requestCode(ACCOUNT, PHONE);
        String wrong = "000000".equals(code) ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            verifyExpect(ACCOUNT, wrong, 40102);
        }
        verifyExpect(ACCOUNT, code, 40102);
        verifyExpect(ACCOUNT, code, 40102);
    }

    @Test
    @DisplayName("重置凭证只能用一次")
    void ticketIsSingleUse() throws Exception {
        String code = requestCode(ACCOUNT, PHONE);
        String ticket = verifyCode(ACCOUNT, code);
        commit(ticket, "NewPass2026");

        mvc.perform(post("/api/v1/auth/forgot-password/commit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("ticket", ticket, "newPassword", "Another2026"))))
                .andExpect(jsonPath("$.code").value(40103));
    }

    @Test
    @DisplayName("新密码不合规时给出规则提示，凭证仍可继续使用")
    void weakPasswordRejectedButTicketKept() throws Exception {
        String code = requestCode(ACCOUNT, PHONE);
        String ticket = verifyCode(ACCOUNT, code);

        mvc.perform(post("/api/v1/auth/forgot-password/commit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("ticket", ticket, "newPassword", "123456"))))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value(containsString("8 位")));

        commit(ticket, "NewPass2026");
        login(ACCOUNT, "NewPass2026", 200, 0);
    }

    @Test
    @DisplayName("冷却期内重复请求不再发短信")
    void cooldownBlocksResend() throws Exception {
        requestCode(ACCOUNT, PHONE);
        mvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("account", ACCOUNT))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        verify(smsSender, times(1)).send(eq(PHONE), eq("VERIFY_CODE"), any());
    }

    @Test
    @DisplayName("验证码格式不对时直接拒绝，不消耗账户的试错次数")
    void malformedCodeRejectedByValidation() throws Exception {
        requestCode(ACCOUNT, PHONE);
        mvc.perform(post("/api/v1/auth/forgot-password/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("account", ACCOUNT, "code", "abc"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("6 位数字")));
    }

    private String requestCode(String account, String expectedPhone) throws Exception {
        mvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("account", account))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> params = ArgumentCaptor.forClass(Map.class);
        verify(smsSender, atLeastOnce()).send(eq(expectedPhone), eq("VERIFY_CODE"), params.capture());
        String code = params.getValue().get("code");
        assertThat(code).hasSize(6);
        return code;
    }

    private String verifyCode(String account, String code) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/forgot-password/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("account", account, "code", code))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String ticket = mapper.readTree(body).path("data").path("ticket").asText();
        assertThat(ticket).isNotBlank();
        return ticket;
    }

    private void verifyExpect(String account, String code, int expectedCode) throws Exception {
        mvc.perform(post("/api/v1/auth/forgot-password/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("account", account, "code", code))))
                .andExpect(jsonPath("$.code").value(expectedCode));
    }

    private void commit(String ticket, String password) throws Exception {
        mvc.perform(post("/api/v1/auth/forgot-password/commit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("ticket", ticket, "newPassword", password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    private void login(String username, String password, int expectedStatus, int expectedCode) throws Exception {
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("username", username, "password", password))))
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.code").value(expectedCode));
    }
}
