package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.List;

/**
 * 平台为门店调整订阅。
 * <p>
 * {@code tenantIds} 为空表示该商户全部门店一起应用；
 * {@code moduleCodes} 为空时按套餐默认模块，非空时以显式勾选为准（强制模块自动补齐）。
 */
public record StoreSubscriptionCommand(
        @NotBlank(message = "请选择套餐") String skuCode,
        List<Long> tenantIds,
        LocalDate serviceStart,
        @NotNull(message = "请填写服务到期日") LocalDate serviceEnd,
        Boolean autoRenew,
        List<String> moduleCodes) {
}
