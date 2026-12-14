package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;

/** 忘记密码第三步：凭一次性凭证设置新密码 */
public record ForgotCommitRequest(
        @NotBlank(message = "重置会话已失效，请重新获取验证码") String ticket,
        @NotBlank(message = "请输入新密码") String newPassword) {
}
