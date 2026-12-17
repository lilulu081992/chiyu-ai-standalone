package com.chiyu.dto;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 首屏经营指标统一视图（v50）。
 * <p>
 * 同一份数字服务三个入口：门店概览首屏、对账报表「本月 KPI」、AI 助理 store.monthly。
 * 带同期对比（上月、去年同月）、数据生成时间与每个指标的口径说明，
 * 避免老板看到「四个数互相对不上，还不敢信」。
 */
public record OverviewMetricsView(
        Long storeId,
        String storeName,
        String month,
        StoreMonthlyView current,
        StoreMonthlyView previousMonth,
        StoreMonthlyView lastYearSameMonth,
        LocalDateTime updatedAt,
        Map<String, String> caliber) {
}
