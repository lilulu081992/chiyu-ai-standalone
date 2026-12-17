package com.chiyu.api;

import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.dto.StoreFinanceView;
import com.chiyu.dto.StoreMonthlyView;
import com.chiyu.merchant.SubscriptionBillingService;
import com.chiyu.merchant.TenantSubscriptionService;
import com.chiyu.metering.MeteringService;
import com.chiyu.ops.OpsOverviewService;
import com.chiyu.ops.StoreMonthlyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;

/**
 * 门店概览的「钱」与「经营」：套餐额度、本期用量账单、最近一期结算单，
 * 以及本月到店、初诊复诊、预约与实收。
 * <p>
 * 作用域严格限定在当前门店（{@link TenantContext#require()}），
 * 与 {@code /api/v1/admin/**} 的平台视角区分开：
 * <ul>
 *   <li>权限点用 {@link Perm#USAGE_VIEW}（商户管理员与门店员工都有）——
 *       这是"看自己的账"，不是"管别人的账"，所以不能挂 {@link Perm#MERCHANT_VIEW}；</li>
 *   <li>金额是否展示按角色决定：前端按角色隐藏卡片，后端在服务层把金额置空，
 *       两道都做，避免"前端藏了、接口还能拿到"。</li>
 * </ul>
 */
@Tag(name = "门店财务", description = "单店套餐额度、本月账单、本期结算与本月运营")
@RestController
@RequestMapping("/api/v1/ops")
public class StoreFinanceController {

    private final TenantSubscriptionService subscriptionService;
    private final SubscriptionBillingService billingService;
    private final MeteringService meteringService;
    private final StoreMonthlyService monthlyService;
    private final OpsOverviewService overviewService;

    public StoreFinanceController(TenantSubscriptionService subscriptionService,
                                 SubscriptionBillingService billingService,
                                 MeteringService meteringService,
                                 StoreMonthlyService monthlyService,
                                 OpsOverviewService overviewService) {
        this.subscriptionService = subscriptionService;
        this.billingService = billingService;
        this.meteringService = meteringService;
        this.monthlyService = monthlyService;
        this.overviewService = overviewService;
    }

    @Operation(summary = "门店套餐与结算", description = "当前门店的套餐额度、当月用量账单、最近一期结算单（可能为空）")
    @RequiresPerm(Perm.USAGE_VIEW)
    @GetMapping("/store-finance")
    public R<StoreFinanceView> view(@RequestParam(required = false) String month) {
        Long tenantId = TenantContext.require();
        String statMonth = month == null || month.isBlank() ? YearMonth.now().toString() : month;
        return R.ok(new StoreFinanceView(
                subscriptionService.storeFinance(tenantId),
                meteringService.bill(tenantId, statMonth),
                billingService.latestOf(tenantId)));
    }

    @Operation(summary = "门店本月运营", description = "到店人数与人次、初诊/复诊、预约与到诊、本期实收与欠费")
    @RequiresPerm(Perm.USAGE_VIEW)
    @GetMapping("/store-monthly")
    public R<StoreMonthlyView> monthly(@RequestParam(required = false) String month) {
        return R.ok(monthlyService.monthly(month));
    }

    @Operation(summary = "首屏经营指标统一视图", description = "本月指标 + 上月/去年同月对比 + 更新时间 + 口径说明，概览/对账/AI 同源")
    @RequiresPerm(Perm.USAGE_VIEW)
    @GetMapping("/overview-metrics")
    public R<com.chiyu.dto.OverviewMetricsView> overviewMetrics(@RequestParam(required = false) String month) {
        return R.ok(overviewService.overview(month));
    }
}
