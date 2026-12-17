package com.chiyu.assistant;

import com.chiyu.auth.AuthContext;
import com.chiyu.auth.Perm;
import com.chiyu.auth.PermissionRegistry;
import com.chiyu.catalog.CatalogService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.dto.AssistantCommands.ChartResult;
import com.chiyu.dto.AssistantCommands.Classification;
import com.chiyu.dto.AssistantCommands.Intent;
import com.chiyu.dto.AssistantCommands.QueryCommand;
import com.chiyu.dto.AssistantCommands.QueryScope;
import com.chiyu.dto.AssistantCommands.SearchResult;
import com.chiyu.dto.AssistantCommands.Series;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI 报表助理编排服务（v23，v47 强化降级与问句限定）。
 * <p>
 * 流程：问句 → 意图标签 → 指标存在性 → 指标级权限 → 数据范围 → 执行 → 结果。
 * 关键安全约束：
 * <ol>
 *   <li>只接收 question/year/chart，不接收 tenantId/doctorId；</li>
 *   <li>权限按 metric 动态校验（不是只靠入口一个权限点）；</li>
 *   <li>数据范围由 {@link DataScopeResolver} 从登录态推导，服务端强制；</li>
 *   <li>问句里的门店/医生词只用于提示或收窄展示，绝不用来跨门店/跨医生取数。</li>
 * </ol>
 */
@Service
public class AssistantService {

    /** 这些指标默认给全年趋势：用户问"上个月/这个月"时必须明确说明当前展示口径。 */
    private static final Set<String> ANNUAL_TREND_METRICS = Set.of(
            "income.monthly", "visit.monthly", "patient.new.monthly", "patient.created.monthly",
            "appointment.monthly", "customer.price", "revisit.rate", "doctor.performance");

    private final IntentResolver intentResolver;
    private final MetricRegistry metricRegistry;
    private final DataScopeResolver scopeResolver;
    private final PermissionRegistry permissionRegistry;
    private final ClassificationService classificationService;
    private final AssistantSearchService searchService;
    private final QuestionQualifierParser qualifierParser;
    private final CatalogService catalogService;

    public AssistantService(IntentResolver intentResolver, MetricRegistry metricRegistry,
                            DataScopeResolver scopeResolver, PermissionRegistry permissionRegistry,
                            ClassificationService classificationService, AssistantSearchService searchService,
                            QuestionQualifierParser qualifierParser, CatalogService catalogService) {
        this.intentResolver = intentResolver;
        this.metricRegistry = metricRegistry;
        this.scopeResolver = scopeResolver;
        this.permissionRegistry = permissionRegistry;
        this.classificationService = classificationService;
        this.searchService = searchService;
        this.qualifierParser = qualifierParser;
        this.catalogService = catalogService;
    }

    /**
     * v23 原有入口：本地词典解析 → 报表。保留给旧前端与回归测试。
     */
    public ChartResult query(QueryCommand cmd) {
        if (cmd == null || cmd.question() == null || cmd.question().isBlank()) {
            throw new BizException(400, "请先输入想问的问题");
        }
        Intent intent = withQualifiers(intentResolver.resolve(cmd.question()), cmd.question());
        return applyQualifiers(executeReport(intent, cmd.chart() == null ? intent.chart() : cmd.chart()), intent);
    }

    /**
     * v24 统一入口：先让大模型分类（REPORT / SEARCH），未配 Key 时走本地规则词典。
     * <p>
     * v47 修复：模型分类失败时不再静默回退到另一个指标，而是明确拒绝并引导改写。
     * 未配 Key 时规则型指标照常可用，只有真正需要智能识别的检索类问题才提示配置 Key。
     */
    public Object ask(QueryCommand cmd) {
        if (cmd == null || cmd.question() == null || cmd.question().isBlank()) {
            throw new BizException(400, "请先输入想问的问题");
        }
        ClassificationService.ClassificationOutcome outcome =
                classificationService.classifyWithStatus(cmd.question());
        Classification c = outcome.classification();
        if (c == null) {
            if (outcome.noKey()) {
                return fallbackWithoutKey(cmd.question(), cmd.chart());
            }
            // 模型失败/未通过白名单：明确拒绝，不猜另一个指标
            throw unrecognized();
        }
        if (c.isSearch()) {
            requireSearchPerm();
            if ("RECORD".equals(c.searchType())) {
                return searchService.searchRecord(c.keyword(), null);
            }
            return searchService.searchPatient(c.keyword(), null);
        }
        if (c.isReport() && metricRegistry.contains(c.metric())) {
            Intent intent = new Intent(c.metric(), c.year(), c.chart(), c.valueMode(), c.days());
            intent = withQualifiers(intent, cmd.question());
            ChartResult result = executeReport(intent, cmd.chart() == null ? c.chart() : cmd.chart());
            return applyQualifiers(result, intent);
        }
        // 模型给了 UNKNOWN 或未知指标：不编造，也不回退到词典里的另一个指标
        throw unrecognized();
    }

    /**
     * 未配置门店 Key：禁用大模型调用，全部规则型指标仍走本地词典（含提示），
     * 只有词典完全识别不了的问题才引导配置 Key。
     */
    private Object fallbackWithoutKey(String question, String requestedChart) {
        Intent intent;
        try {
            intent = withQualifiers(intentResolver.resolve(question), question);
        } catch (BizException e) {
            if (e.getCode() == 40042 || e.getCode() == 40043) {
                throw new BizException(40044,
                        "这个问题需要 AI 智能识别，请先在 AI 助理点「设置」配置门店 API Key 后重试；"
                                + "也可以换一种问法，例如「今年每月实收趋势」「今年复诊率怎么样」");
            }
            throw e;
        }
        ChartResult result = executeReport(intent, requestedChart == null ? intent.chart() : requestedChart);
        result = applyQualifiers(result, intent);
        return result.withWarning("未配置门店 API Key，本次使用内置规则匹配；"
                + "在 AI 助理点「设置」填写门店 Key 即可启用智能问答与患者/病历检索");
    }

    /** 报表执行：指标存在性 → 指标级权限 → 数据范围 → 固定方法执行 */
    private ChartResult executeReport(Intent intent, String requestedChart) {
        if (!metricRegistry.contains(intent.metric())) {
            throw unrecognized();
        }
        String needed = metricRegistry.permOf(intent.metric());
        Long tenantId = TenantContext.require();
        String role = AuthContext.require().roleIn(tenantId);
        if (!permissionRegistry.permsOf(role).contains(needed)) {
            throw new BizException(403, "没有该报表的查看权限，请联系管理员");
        }
        QueryScope scope = scopeResolver.resolve();
        Intent effective = new Intent(intent.metric(), intent.year(),
                metricRegistry.chartOf(intent.metric(), requestedChart),
                intent.valueMode(), intent.days(),
                intent.period(), intent.doctorKeyword(), intent.storeKeyword());
        return metricRegistry.execute(intent.metric(), effective, scope);
    }

    private Intent withQualifiers(Intent intent, String question) {
        QuestionQualifierParser.Qualifiers q = qualifierParser.parse(question);
        return intent.withQualifiers(q.period(), q.doctorKeyword(), q.storeKeyword());
    }

    /**
     * 问句限定的落点：能安全支持的（医生业绩按姓名收窄）直接收窄结果，
     * 其余明确给出"当前按什么口径展示"的提示，避免老板误读。
     */
    private ChartResult applyQualifiers(ChartResult result, Intent intent) {
        List<String> warnings = new ArrayList<>(
                result.warnings() == null ? List.of() : result.warnings());

        String period = intent.period();
        if (period != null && ("本月".equals(period) || "上个月".equals(period))
                && ANNUAL_TREND_METRICS.contains(intent.metric())) {
            warnings.add("问句限定为「" + period + "」，当前指标按 " + intent.year()
                    + " 年全年趋势展示；暂不支持只回答单月，可在财务对账页按月份筛选");
        }

        String store = intent.storeKeyword();
        if (store != null) {
            String current = currentStoreName();
            String core = stripSuffix(store, "店", "分院", "门诊");
            if (current == null || (!current.contains(core) && !store.contains(current))) {
                // v50：不静默按当前门店数据回答另一家店的问句——明确拒绝并告诉用户怎么切店
                throw new BizException(409,
                        "当前数据范围是「" + (current == null ? "当前门店" : current) + "」，"
                                + "问句提到的「" + store + "」属于其它门店；"
                                + "请先在右上角切换到「" + store + "」后再问，AI 不会跨门店取数");
            }
        }

        String doctor = intent.doctorKeyword();
        if (doctor != null) {
            if ("doctor.performance".equals(intent.metric())) {
                return filterDoctor(result, doctor, warnings);
            }
            warnings.add("问句提到医生「" + doctor + "」，当前指标不支持按医生单独筛选，已按当前可见范围展示");
        }

        if (warnings.equals(result.warnings())) {
            return result;
        }
        return copy(result, result.labels(), result.series(), result.rows(), warnings, result.caliber());
    }

    /** 医生业绩：按医生姓名在已授权结果里收窄，不重新查库、不扩大 DataScope。 */
    private ChartResult filterDoctor(ChartResult result, String doctor, List<String> warnings) {
        String core = stripSuffix(doctor, "医生", "主任", "大夫", "医师");
        if (core.isEmpty()) {
            core = doctor;
        }
        List<Integer> keep = new ArrayList<>();
        for (int i = 0; i < result.rows().size(); i++) {
            String label = String.valueOf(result.rows().get(i).getOrDefault("label", ""));
            if (label.contains(core)) {
                keep.add(i);
            }
        }
        if (keep.isEmpty()) {
            throw new BizException(40043, "没有找到医生「" + doctor + "」的业绩数据，请确认姓名或先在「医生管理」中添加");
        }
        List<String> labels = keep.stream().map(result.labels()::get).toList();
        List<Series> series = result.series().stream()
                .map(s -> new Series(s.name(), keep.stream().map(i -> s.values().get(i)).toList()))
                .toList();
        List<Map<String, Object>> rows = keep.stream().map(result.rows()::get).toList();
        warnings.add("已按问句筛选医生「" + doctor + "」；数据来源与全店排行相同，仅收窄展示");
        return copy(result, labels, series, rows, warnings,
                result.caliber() + "；已按问句筛选医生「" + doctor + "」");
    }

    private ChartResult copy(ChartResult source, List<String> labels, List<Series> series,
                             List<Map<String, Object>> rows, List<String> warnings, String caliber) {
        return new ChartResult(source.metric(), source.title(), source.unit(), source.chart(),
                labels, series, rows, caliber, source.scope(), source.generatedAt(), warnings);
    }

    private String currentStoreName() {
        try {
            return catalogService.currentStore().getName();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String stripSuffix(String value, String... suffixes) {
        for (String suffix : suffixes) {
            if (value.length() > suffix.length() && value.endsWith(suffix)) {
                return value.substring(0, value.length() - suffix.length());
            }
        }
        return value;
    }

    private BizException unrecognized() {
        return new BizException(40043,
                "这次没有理解清楚你的问题，请换一种问法，例如「今年每月实收趋势」"
                        + "「今年复诊率怎么样」「这个月有多少患者建档」；也可以直接点下方推荐问题");
    }

    private void requireSearchPerm() {
        Long tenantId = TenantContext.require();
        String role = AuthContext.require().roleIn(tenantId);
        if (!permissionRegistry.permsOf(role).contains(Perm.ASSISTANT_SEARCH)) {
            throw new BizException(403, "没有患者/病历检索权限，请联系管理员");
        }
    }

    /** 引导问法：按当前用户权限过滤，医生只看与其相关的问题 */
    public List<Map<String, Object>> suggestions() {
        Long tenantId = TenantContext.require();
        String role = AuthContext.require().roleIn(tenantId);
        var perms = permissionRegistry.permsOf(role);

        List<Map<String, Object>> all = new java.util.ArrayList<>(List.of(
                suggestion("这个月生意怎么样，说说数据", "store.monthly", Perm.OPS_FINANCE_VIEW, "本月总览"),
                suggestion("今年每月到店人次趋势", "visit.monthly", Perm.REPORT_VIEW, "到店趋势"),
                suggestion("今年每月初诊人数", "patient.new.monthly", Perm.REPORT_VIEW, "初诊人数"),
                suggestion("这个月有多少患者建档", "patient.created.monthly", Perm.REPORT_VIEW, "新建档"),
                suggestion("今年每月预约数", "appointment.monthly", Perm.REPORT_VIEW, "预约趋势"),
                suggestion("今年每个月的实收趋势做个折线图", "income.monthly", Perm.OPS_FINANCE_VIEW, "月度趋势"),
                suggestion("今年患者都是从哪儿来的，画个饼图", "patient.source", Perm.REPORT_VIEW, "来源分布"),
                suggestion("有哪些快过期的耗材", "inventory.expiry", Perm.OPS_INVENTORY_VIEW, "效期预警"),
                suggestion("今年各位医生的业绩排行", "doctor.performance", Perm.OPS_FINANCE_VIEW, "医生业绩"),
                suggestion("今年客单价趋势", "customer.price", Perm.OPS_FINANCE_VIEW, "客单价"),
                suggestion("今年复诊率怎么样", "revisit.rate", Perm.REPORT_VIEW, "复诊率"),
                suggestion("还有哪些欠费没收回", "receivable.outstanding", Perm.OPS_FINANCE_VIEW, "欠费明细")));
        if (perms.contains(Perm.ASSISTANT_SEARCH)) {
            all.add(suggestion("帮我找一下张慧敏的档案", "search.patient", Perm.ASSISTANT_SEARCH, "找患者"));
            all.add(suggestion("查一下根管治疗的病历", "search.record", Perm.ASSISTANT_SEARCH, "找病历"));
        }
        return all.stream().filter(s -> perms.contains(s.get("perm"))).toList();
    }

    private Map<String, Object> suggestion(String question, String metric, String perm, String label) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("question", question);
        m.put("metric", metric);
        m.put("perm", perm);
        m.put("label", label);
        return m;
    }
}
