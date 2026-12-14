package com.chiyu.dto;

/**
 * 初始凭据。<b>只在开通与重置密码时返回一次</b>。
 * 系统只存摘要，无法反查明文，丢了只能重置。
 * 前端必须明确提示运营"现在就把密码交给客户"。
 */
public record InitialCredential(String username, String initialPassword, String notice) {
}
