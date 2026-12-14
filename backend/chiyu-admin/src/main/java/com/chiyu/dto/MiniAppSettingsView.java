package com.chiyu.dto;

/**
 * 门店小程序设置：展示小程序/营销/AI 电话的开通状态与扫码入口参数。
 */
public record MiniAppSettingsView(
        Long storeId,
        String storeName,
        String address,
        String publicPhone,
        boolean miniappEnabled,
        boolean marketingEnabled,
        boolean aiPhoneEnabled,
        String entryPage,
        String scene) {
}
