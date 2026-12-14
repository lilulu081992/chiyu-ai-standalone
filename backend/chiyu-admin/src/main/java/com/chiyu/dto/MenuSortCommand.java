package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 菜单排序项：批量提交"编码 → 新排序值"。
 * <p>
 * 前端上移/下移后会把整张表重新编号一次性提交，避免两项 sort 相同导致顺序不稳定。
 */
public record MenuSortCommand(
        @NotBlank(message = "菜单编码不能为空") String code,
        Integer sort) {
}
