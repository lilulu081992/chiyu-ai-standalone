package com.chiyu.dto;

/**
 * 开通商户的结果：商户视图 + 管理员初始凭据。
 * 初始密码只在这个响应里出现一次。
 */
public record MerchantProvisionResult(MerchantView merchant, InitialCredential credential) {
}
