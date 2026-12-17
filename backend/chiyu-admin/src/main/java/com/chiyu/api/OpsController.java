package com.chiyu.api;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.callcontrol.CallControlProvider;
import com.chiyu.callcontrol.TransferReconciler;
import com.chiyu.catalog.CatalogService;
import com.chiyu.common.R;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Tenant;
import com.chiyu.domain.UsageRecord;
import com.chiyu.fallback.FallbackService;
import com.chiyu.merchant.ServiceGuard;
import com.chiyu.metering.MeteringService;
import com.chiyu.notify.DailyReport;
import com.chiyu.report.DailyReportService;
import com.chiyu.repository.TenantMapper;
import com.chiyu.wxmp.WxMpProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 运营接口：呼叫转移开关、健康检查、降级恢复、日报、用量与账单。
 * <p>
 * 权限分为两档，界线是<b>作用域</b>而不是"运维"这个词：
 * <ul>
 *   <li>{@link Perm#OPS_CONTROL}（授予商户管理员）：只作用于当前门店，
 *       如 {@code transfer/enable|disable}，内部一律走 {@code TenantContext.require()}</li>
 *   <li>{@link Perm#OPS_PLATFORM}（仅平台管理员）：作用于全部门店，
 *       如 {@code recover}、{@code simulate-trip}、{@code transfer/reconcile}、{@code health}。
 *       这些方法内部会 {@code tenantMapper.selectList(null)} 遍历全库，
 *       一旦被商户角色拿到，单个店长就能关掉全平台诊所的电话</li>
 * </ul>
 * 新增接口时必须先确认作用域再选权限点，不要默认挂 {@code ops:control}。
 */
@Tag(name = "运营", description = "呼叫转移开关、健康检查、降级恢复、日报与账单")
@RestController
@RequestMapping("/api/v1/ops")
public class OpsController {

    private final CallControlProvider callControl;
    private final FallbackService fallbackService;
    private final DailyReportService dailyReportService;
    private final MeteringService meteringService;
    private final CatalogService catalogService;
    private final ServiceGuard serviceGuard;
    private final TenantMapper tenantMapper;
    private final TransferReconciler transferReconciler;
    private final WxMpProperties wxMpProperties;

    public OpsController(CallControlProvider callControl,
                         FallbackService fallbackService,
                         DailyReportService dailyReportService,
                         MeteringService meteringService,
                         CatalogService catalogService,
                         ServiceGuard serviceGuard,
                         TenantMapper tenantMapper,
                         TransferReconciler transferReconciler,
                         WxMpProperties wxMpProperties) {
        this.callControl = callControl;
        this.fallbackService = fallbackService;
        this.dailyReportService = dailyReportService;
        this.meteringService = meteringService;
        this.catalogService = catalogService;
        this.serviceGuard = serviceGuard;
        this.tenantMapper = tenantMapper;
        this.transferReconciler = transferReconciler;
        this.wxMpProperties = wxMpProperties;
    }

    @Operation(summary = "健康检查", description = "检查语音依赖与熔断状态。连续 3 次失败会自动关转移，属于平台级诊断，仅平台管理员可用")
    @RequiresPerm(Perm.OPS_PLATFORM)
    @GetMapping("/health")
    public R<Map<String, Object>> health() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("dependencies", fallbackService.healthCheckAll());
        result.put("tripped", fallbackService.isTripped());
        result.put("tripReason", fallbackService.tripReason());
        result.put("transferState", callControl.queryState(TenantContext.require()));
        return R.ok(result);
    }

    @Operation(summary = "开启呼叫转移", description = "把门店公布号码的遇忙/无应答转到本系统")
    @RequiresPerm(Perm.OPS_CONTROL)
    @Audited(action = "TRANSFER_ENABLE", targetType = "TENANT")
    @PostMapping("/transfer/enable")
    public R<String> enableTransfer() {
        Tenant store = catalogService.currentStore();
        // 服务到期或停用的商户不允许重新开启，否则等于绕过了服务期校验
        serviceGuard.assertCallAvailable(store.getId());
        CallControlProvider.TransferResult r =
                callControl.enableTransfer(store.getId(), store.getPublicPhone(), store.getTransferNumber());
        if (!r.success()) {
            return R.fail(500, r.message());
        }
        // 状态必须落库：这是运营界面上"电话现在在 AI 这边还是门店那边"的唯一依据
        tenantMapper.update(null, new LambdaUpdateWrapper<Tenant>()
                .eq(Tenant::getId, store.getId())
                .set(Tenant::getTransferEnabled, 1));
        return R.ok(r.message());
    }

    @Operation(summary = "关闭呼叫转移", description = "电话立刻回到门店原号码。这是保险丝，出问题先关它")
    @RequiresPerm(Perm.OPS_CONTROL)
    @Audited(action = "TRANSFER_DISABLE", targetType = "TENANT")
    @PostMapping("/transfer/disable")
    public R<String> disableTransfer() {
        Long tenantId = TenantContext.require();
        CallControlProvider.TransferResult r = callControl.disableTransfer(tenantId);
        tenantMapper.update(null, new LambdaUpdateWrapper<Tenant>()
                .eq(Tenant::getId, tenantId)
                .set(Tenant::getTransferEnabled, 0));
        return r.success() ? R.ok(r.message()) : R.fail(500, r.message());
    }

    @Operation(summary = "降级后恢复", description = "人工确认依赖正常后调用，重置熔断并重新开启转移。作用域是全部门店，仅平台管理员可用")
    @RequiresPerm(Perm.OPS_PLATFORM)
    @Audited(action = "FALLBACK_RECOVER", targetType = "SYSTEM")
    @PostMapping("/recover")
    public R<String> recover() {
        int opened = fallbackService.recover();
        return R.ok("已恢复，" + opened + " 家门店的呼叫转移重新开启");
    }

    @Operation(summary = "模拟触发 L3 熔断", description = "仅用于演练，验证电话能回退到原号码。会关闭全部门店的转移，仅平台管理员可用")
    @RequiresPerm(Perm.OPS_PLATFORM)
    @Audited(action = "FALLBACK_TRIP", targetType = "SYSTEM")
    @PostMapping("/simulate-trip")
    public R<String> simulateTrip(@RequestParam(defaultValue = "SPEECH") String dependency) {
        fallbackService.trip(dependency, "演练触发");
        return R.ok("已触发 L3，呼叫转移应已关闭");
    }

    @Operation(summary = "每日日报", description = "不传日期则生成今天")
    @RequiresPerm(Perm.REPORT_VIEW)
    @GetMapping("/report/daily")
    public R<DailyReport> dailyReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return R.ok(dailyReportService.build(date == null ? LocalDate.now() : date));
    }

    @Operation(summary = "生成并推送日报", description = "返回真实送达状态：已送达 / 无接收人 / 窗口过期 / 未接入 / 失败；可传 text 发送编辑后的文本")
    @RequiresPerm(Perm.REPORT_VIEW)
    @PostMapping("/report/daily/push")
    public R<com.chiyu.report.DailyPushResult> pushDailyReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String text,
            @org.springframework.web.bind.annotation.RequestBody(required = false) Map<String, Object> body) {
        // v50：返回真实回执。未接入公众号 / 无人绑定 / 窗口过期 / 发送失败时 delivered=false，
        // 前端据此禁用按钮或展示改进行动，绝不把「写了日志」说成「已推送」。
        LocalDate day = date;
        String edited = text;
        if (body != null) {
            if (day == null && body.get("date") != null) {
                try {
                    day = LocalDate.parse(String.valueOf(body.get("date")).trim());
                } catch (RuntimeException e) {
                    throw new com.chiyu.common.BizException(400, "日期格式应为 yyyy-MM-dd");
                }
            }
            if ((edited == null || edited.isBlank()) && body.get("text") != null) {
                edited = String.valueOf(body.get("text"));
            }
        }
        return R.ok(dailyReportService.sendWithResult(day == null ? LocalDate.now() : day, edited));
    }

    @Operation(summary = "日报推送历史", description = "按日期查询历史留档版本（系统原文与最终发送文本）")
    @RequiresPerm(Perm.REPORT_VIEW)
    @GetMapping("/report/daily/history")
    public R<List<com.chiyu.domain.DailyReportArchive>> dailyReportHistory(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return R.ok(dailyReportService.history(date));
    }

    @Operation(summary = "指定月份用量", description = "通话数、AI 处理数、预约数、转人工数；月份格式 YYYY-MM，无数据返回零值空态")
    @RequiresPerm(Perm.USAGE_VIEW)
    @GetMapping("/usage")
    public R<UsageRecord> usage(@RequestParam(required = false) String month) {
        return R.ok(meteringService.monthlyUsage(TenantContext.require(), month));
    }

    @Operation(summary = "月度账单", description = "固定月费 + 6% 税，用量明细随附")
    @RequiresPerm(Perm.USAGE_VIEW)
    @GetMapping("/bill")
    public R<MeteringService.Bill> bill(@RequestParam(required = false) String month) {
        String m = month == null || month.isBlank() ? YearMonth.now().toString() : month;
        return R.ok(meteringService.bill(TenantContext.require(), m));
    }

    @Operation(summary = "全部门店当月用量", description = "运营视角总览，仅平台管理员可调用")
    @RequiresPerm(Perm.MERCHANT_VIEW)
    @GetMapping("/usage/all")
    public R<List<UsageRecord>> usageAll() {
        return R.ok(meteringService.listCurrentMonth());
    }

    @Operation(summary = "转移状态对账",
            description = "逐店比对数据库与网关的真实转移状态；不一致时以网关为准并优先把电话还给门店。遍历全部门店，仅平台管理员可用")
    @RequiresPerm(Perm.OPS_PLATFORM)
    @Audited(action = "TRANSFER_RECONCILE", targetType = "SYSTEM")
    @PostMapping("/transfer/reconcile")
    public R<List<TransferReconciler.ReconcileResult>> reconcile() {
        return R.ok(transferReconciler.reconcileAll());
    }
}
