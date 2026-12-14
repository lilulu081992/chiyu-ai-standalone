package com.chiyu.api;

import com.chiyu.common.R;
import com.chiyu.dto.PatientRequests;
import com.chiyu.dto.PatientViews;
import com.chiyu.patient.PatientAuthSupport;
import com.chiyu.patient.PatientService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 患者登录与资料。
 * <p>
 * 挂在 {@code /public} 白名单下，登录本身不需要令牌；绑定手机号与 me 由控制器
 * 自行校验 PATIENT 令牌，不使用员工侧的 AuthInterceptor。
 */
@Tag(name = "患者端-认证", description = "微信登录、手机号绑定、当前患者资料")
@RestController
@RequestMapping("/api/v1/public/patient/auth")
public class PatientAuthController {

    private final PatientService patientService;
    private final PatientAuthSupport authSupport;

    public PatientAuthController(PatientService patientService, PatientAuthSupport authSupport) {
        this.patientService = patientService;
        this.authSupport = authSupport;
    }

    @Operation(summary = "微信登录", description = "code2session 换 openid，首次登录自动建患者档案")
    @PostMapping("/login")
    public R<PatientViews.LoginResult> login(@RequestBody(required = false) PatientRequests.Login req) {
        return R.ok(patientService.login(req));
    }

    @Operation(summary = "绑定手机号", description = "传微信手机号授权 code，或本地演示直接传手机号；落库前脱敏")
    @PostMapping("/bind-phone")
    public R<PatientViews.Profile> bindPhone(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody(required = false) PatientRequests.BindPhone req) {
        Long patientId = authSupport.requirePatientId(authorization);
        return R.ok(patientService.bindPhone(patientId, req));
    }

    @Operation(summary = "当前患者资料", description = "返回昵称、头像与脱敏手机号")
    @GetMapping("/me")
    public R<PatientViews.Profile> me(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        Long patientId = authSupport.requirePatientId(authorization);
        return R.ok(patientService.profile(patientId));
    }
}
