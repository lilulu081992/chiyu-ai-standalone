package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 门店（租户）开通参数。
 * <p>
 * {@code publicPhone} 是患者拨打的号码，{@code transferNumber} 是我们接入号。
 * 两者之间靠呼叫转移连接——这是服务模式免办资质、客户零改造的关键。
 */
public record StoreCommand(
        @NotBlank(message = "门店名称不能为空") String name,
        @NotBlank(message = "公布号码不能为空") String publicPhone,
        String transferNumber,
        String contactName,
        String contactPhone,
        String businessHours,
        String address,
        String parking,
        java.math.BigDecimal monthlyFee) {
}
