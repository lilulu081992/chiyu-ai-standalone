package com.chiyu.dto;

/**
 * 门店小程序码及入口参数，图片以 Base64 返回，便于控制台预览和下载。
 */
public record StoreMiniAppCodeView(
        Long storeId,
        String storeName,
        String page,
        String scene,
        String mimeType,
        String imageBase64) {
}
