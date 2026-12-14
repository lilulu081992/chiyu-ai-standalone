package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** 忘记密码第二步：校验短信验证码，换一次性重置凭证 */
public record ForgotVerifyRequest(
        @NotBlank(message = "请输入登录账号或手机号") String account,
        @NotBlank(message = "请输入验证码")
        @Pattern(regexp = "\\d{6}", message = "验证码为 6 位数字") String code) {
}
