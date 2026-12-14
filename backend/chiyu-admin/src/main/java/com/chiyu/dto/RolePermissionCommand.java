package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/** 调整角色授权：整体覆盖该角色的权限点集合 */
public record RolePermissionCommand(
        @NotBlank(message = "不能为空") String roleCode,
        List<String> permCodes) {
}
