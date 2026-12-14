package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/**
 * 开通账号参数。
 * <p>
 * {@code username} 建议直接用手机号：客户记不住新账号，而手机号本来就要留。
 * {@code tenantIds} 为空表示"仅当前门店"；平台侧开通时用它指定可管门店范围。
 */
public record AccountCommand(
        @NotBlank(message = "不能为空") String username,
        String displayName,
        String phone,
        @NotBlank(message = "不能为空") String roleCode,
        List<Long> tenantIds) {
}
