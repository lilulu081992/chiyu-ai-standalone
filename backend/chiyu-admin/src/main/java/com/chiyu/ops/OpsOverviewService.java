package com.chiyu.ops;

import com.chiyu.catalog.CatalogService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.OverviewMetricsView;
import com.chiyu.dto.StoreMonthlyView;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 首屏经营指标统一口径（v50）：一次取本月 + 上月 + 去年同月，
 * 同时给出更新时间与口径说明，供概览 / 对账 / AI 三条入口共用。
 */
@Service
public class OpsOverviewService {

    private final StoreMonthlyService monthlyService;
    private final CatalogService catalogService;

    public OpsOverviewService(StoreMonthlyService monthlyService, CatalogService catalogService) {
        this.monthlyService = monthlyService;
        this.catalogService = catalogService;
    }

    public OverviewMetricsView overview(String month) {
        YearMonth ym = parseMonth(month);
        Long tenantId = TenantContext.require();
        Tenant store = catalogService.currentStore();
        StoreMonthlyView current = monthlyService.monthly(ym.toString());
        StoreMonthlyView prev = monthlyService.monthly(ym.minusMonths(1).toString());
        StoreMonthlyView lastYear = monthlyService.monthly(ym.minusYears(1).toString());

        Map<String, String> caliber = new LinkedHashMap<>();
        caliber.put("visitPatients", "就诊人数：本月有到诊记录（排除已取消）的患者按人去重");
        caliber.put("visitTimes", "就诊人次：本月到诊记录条数（同一患者来两次计两次）");
        caliber.put("firstVisitPatients", "初诊人数：全部历史里第一次到店日期落在本月的患者");
        caliber.put("revisitPatients", "复诊人数：本月到店且史上首次到店不在本月的患者，按人去重");
        caliber.put("revisitRate", "复诊率 = 复诊人数 ÷ 就诊人数 × 100%");
        caliber.put("appointmentCount", "预约数：按预约日期归月，排除已取消与改约原单");
        caliber.put("arrivalRate", "预约到诊率 = 已产生到诊记录的预约数 ÷ 本月预约数 × 100%");
        caliber.put("billCount", "账单笔数：按开单日期归月，排除已作废账单");
        caliber.put("received", "实收 = 已收金额 − 已退金额，按开单月汇总且排除作废单");
        caliber.put("receivable", "应收：账单应收合计（排除作废单）");
        caliber.put("outstanding", "欠费 = 应收 − 实收，负数按 0 计（预交多收不算欠费）");
        caliber.put("avgTicket", "客单价 = 本月实收 ÷ 本月已收款账单数（净已收 > 0 的账单），未收款新单不摊薄客单价");
        caliber.put("snapshotUsage", "月用量（通话/AI/预约）为 T+1 快照，更新于次日凌晨，与实时经营指标口径不同，不能直接对比");
        caliber.put("updatedAt", "页面本次读取数据库的时间；数据随业务提交实时变化");

        return new OverviewMetricsView(tenantId, store == null ? "当前门店" : store.getName(),
                ym.toString(), current, prev, lastYear, LocalDateTime.now(), caliber);
    }

    private YearMonth parseMonth(String month) {
        if (month == null || month.isBlank()) {
            return YearMonth.now();
        }
        try {
            return YearMonth.parse(month.trim());
        } catch (DateTimeParseException e) {
            throw new BizException(400, "月份格式应为 YYYY-MM，例如 2026-12");
        }
    }
}
