package com.chiyu.dto;

import java.util.List;

/** 商户详情：列表项 + 门店 + 账号 + 门店订阅 */
public record MerchantDetail(MerchantView merchant, List<StoreView> stores,
                             List<AccountView> accounts, MerchantSubscriptionsView subscriptions) {
}
