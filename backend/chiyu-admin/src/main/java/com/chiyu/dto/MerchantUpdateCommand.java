package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 编辑商户资料。编号、服务期与门店数上限各有独立入口，这里只改合同主体信息。
 */
public record MerchantUpdateCommand(
        @NotBlank(message = "不能为空") String name,
        String contactName,
        String contactPhone) {
}
