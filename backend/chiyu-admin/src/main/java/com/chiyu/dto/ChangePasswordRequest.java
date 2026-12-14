package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;

/** 修改密码。首登强制改密与常规改密共用此接口。 */
public record ChangePasswordRequest(
        @NotBlank(message = "不能为空") String oldPassword,
        @NotBlank(message = "不能为空") String newPassword) {
}
