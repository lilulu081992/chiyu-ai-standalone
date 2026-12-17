package com.chiyu.api;

import com.chiyu.auth.AuthService;
import com.chiyu.auth.PasswordResetService;
import com.chiyu.auth.TenantOptional;
import com.chiyu.common.R;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.dto.ChangePasswordRequest;
import com.chiyu.dto.ForgotCommitRequest;
import com.chiyu.dto.ForgotPasswordRequest;
import com.chiyu.dto.ForgotVerifyRequest;
import com.chiyu.dto.LoginRequest;
import com.chiyu.dto.LoginResponse;
import com.chiyu.dto.MeResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 登录与登录态。{@code /login} 在拦截器白名单里，其余需要令牌。
 */
@Tag(name = "认证", description = "登录、当前登录态、修改密码")
@RestController
@RequestMapping("/api/v1/auth")
@TenantOptional
public class AuthController {

    private final AuthService authService;
    private final PasswordResetService passwordResetService;

    public AuthController(AuthService authService, PasswordResetService passwordResetService) {
        this.authService = authService;
        this.passwordResetService = passwordResetService;
    }

    @Operation(summary = "登录", description = "账号密码换令牌。连续 5 次失败锁定 15 分钟")
    @PostMapping("/login")
    public R<LoginResponse> login(@Valid @RequestBody LoginRequest req) {
        return R.ok(authService.login(req));
    }

    @Operation(summary = "体验登录", description = "官网「在线体验」入口：给体验账号签发令牌，不需要密码；未配置体验账号时不开放")
    @PostMapping("/demo-login")
    public R<LoginResponse> demoLogin() {
        return R.ok(authService.demoLogin());
    }

    @Operation(summary = "忘记密码-通道状态", description = "页面打开时即可判定短信是否可用，避免用户填完账号才发现走不通")
    @GetMapping("/forgot-password/status")
    public R<Map<String, Object>> forgotStatus() {
        boolean ready = passwordResetService.verifyCodeDeliverable();
        return R.ok(Map.of("smsReady", ready,
                "message", ready ? "短信通道可用" : "短信通道尚未开通，请联系平台管理员重置密码"));
    }

    @Operation(summary = "忘记密码-获取验证码",
            description = "向账号绑定手机号发送 6 位验证码。账号不存在/未绑手机/发送失败都返回同一结果，防账号枚举")
    @PostMapping("/forgot-password")
    public R<Map<String, Object>> forgotPassword(@Valid @RequestBody ForgotPasswordRequest req,
                                                 HttpServletRequest http) {
        int retryAfter = passwordResetService.start(req.account(), clientIp(http));
        return R.ok(Map.of(
                "retryAfter", retryAfter,
                "smsReady", passwordResetService.verifyCodeDeliverable(),
                "message", "如果该账号已绑定手机号，验证码已发送，请查收短信"));
    }

    @Operation(summary = "忘记密码-校验验证码", description = "验证码正确则返回一次性重置凭证，10 分钟内有效")
    @PostMapping("/forgot-password/verify")
    public R<Map<String, Object>> forgotVerify(@Valid @RequestBody ForgotVerifyRequest req) {
        String ticket = passwordResetService.verify(req.account(), req.code());
        return R.ok(Map.of("ticket", ticket));
    }

    @Operation(summary = "忘记密码-设置新密码", description = "凭一次性凭证设置新密码；成功后其他设备登录态立即失效")
    @PostMapping("/forgot-password/commit")
    public R<String> forgotCommit(@Valid @RequestBody ForgotCommitRequest req) {
        passwordResetService.commit(req.ticket(), req.newPassword());
        return R.ok("密码已重置，请用新密码登录");
    }

    /**
     * 取真实客户端 IP。nginx 用 {@code $proxy_add_x_forwarded_for} 追加，
     * 最右侧是本机看到的地址，左侧可被客户端伪造，所以取最后一个。
     */
    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String[] parts = forwarded.split(",");
            for (int i = parts.length - 1; i >= 0; i--) {
                String candidate = parts[i].trim();
                if (!candidate.isEmpty()) {
                    return candidate;
                }
            }
        }
        return request.getRemoteAddr();
    }

    @Operation(summary = "当前登录态", description = "返回可操作门店、权限点集合、是否需强制改密")
    @GetMapping("/me")
    public R<MeResponse> me() {
        return R.ok(authService.me(TenantContext.get()));
    }

    @Operation(summary = "修改密码", description = "首次登录强制改密也走这里")
    @PostMapping("/password")
    public R<String> changePassword(@Valid @RequestBody ChangePasswordRequest req) {
        authService.changePassword(req.oldPassword(), req.newPassword());
        return R.ok("密码已修改");
    }

    @Operation(summary = "退出登录", description = "清空当前会话，令牌立即失效")
    @PostMapping("/logout")
    public R<String> logout() {
        authService.logout();
        return R.ok("已退出登录");
    }
}
