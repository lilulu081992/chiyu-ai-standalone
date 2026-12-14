package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;

/** 忘记密码：用登录账号或绑定手机号找回 */
public record ForgotPasswordRequest(
        @NotBlank(message = "请输入登录账号或手机号") String account) {
}
