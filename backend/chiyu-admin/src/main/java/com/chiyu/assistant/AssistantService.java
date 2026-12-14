package com.chiyu.assistant;

import com.chiyu.auth.AuthContext;
import com.chiyu.auth.Perm;
import com.chiyu.auth.PermissionRegistry;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.dto.AssistantCommands.ChartResult;
import com.chiyu.dto.AssistantCommands.Classification;
import com.chiyu.dto.AssistantCommands.Intent;
import com.chiyu.dto.AssistantCommands.QueryCommand;
import com.chiyu.dto.AssistantCommands.QueryScope;
import com.chiyu.dto.AssistantCommands.SearchResult;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 报表助理编排服务（v23）。
 * <p>
 * 流程：问句 → 意图标签 → 指标存在性 → 指标级权限 → 数据范围 → 执行 → 结果。
 * 关键安全约束：
 * <ol>
 *   <li>只接收 question/year/chart，不接收 tenantId/doctorId；</li>
 *   <li>权限按 metric 动态校验（不是只靠入口一个权限点）；</li>
 *   <li>数据范围由 {@link DataScopeResolver} 从登录态推导，服务端强制。</li>
 * </ol>
 */
@Service
public class AssistantService {

    private final IntentResolver intentResolver;
    private final MetricRegistry metricRegistry;
    private final DataScopeResolver scopeResolver;
    private final PermissionRegistry permissionRegistry;
    private final ClassificationService classificationService;
    private final AssistantSearchService searchService;

    public AssistantService(IntentResolver intentResolver, MetricRegistry metricRegistry,
                            DataScopeResolver scopeResolver, PermissionRegistry permissionRegistry,
                            ClassificationService classificationService, AssistantSearchService searchService) {
        this.intentResolver = intentResolver;
        this.metricRegistry = metricRegistry;
        this.scopeResolver = scopeResolver;
        this.permissionRegistry = permissionRegistry;
        this.classificationService = classificationService;
        this.searchService = searchService;
    }

    /**
     * v23 原有入口：本地词典解析 → 报表。保留给旧前端与回归测试。
     */
    public ChartResult query(QueryCommand cmd) {
        if (cmd == null || cmd.question() == null || cmd.question().isBlank()) {
            throw new BizException(400, "请先输入想问的问题");
        }
        Intent intent = intentResolver.resolve(cmd.question());
        return executeReport(intent, cmd.chart() == null ? intent.chart() : cmd.chart());
    }

    /**
     * v24 统一入口：先让大模型分类（REPORT / SEARCH），分类不可用时回落本地词典。
     * <p>
     * 返回 {@link ChartResult}（报表）或 {@link SearchResult}（检索），前端按类型字段渲染。
     * 无论哪条路径，tenantId/doctorId 都不取自入参，权限与数据范围由服务端强制。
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
            // 模型失败/未通过校验：本地词典降级；词典也不认识时给明确引导
            Intent intent = intentResolver.resolve(cmd.question());
            return executeReport(intent, cmd.chart() == null ? intent.chart() : cmd.chart());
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
            return executeReport(intent, cmd.chart() == null ? c.chart() : cmd.chart());
        }
        // 模型给了 UNKNOWN 或未知指标：不编造，回落词典；词典也不认识就抛引导
        Intent intent = intentResolver.resolve(cmd.question());
        return executeReport(intent, cmd.chart() == null ? intent.chart() : cmd.chart());
    }

    /**
     * 未配置门店 Key：禁用大模型调用，固定报表仍走本地词典（规则兜底），
     * 并在结果里给出明确提示；词典识别不了的问题（多为患者/病历检索）直接引导配置。
     */
    private Object fallbackWithoutKey(String question, String requestedChart) {
        try {
            Intent intent = intentResolver.resolve(question);
            ChartResult result = executeReport(intent, requestedChart == null ? intent.chart() : requestedChart);
            return result.withWarning("未配置门店 API Key，本次使用内置规则匹配；"
                    + "在 AI 助理点「设置」填写门店 Key 即可启用智能问答与患者/病历检索");
        } catch (BizException e) {
            if (e.getCode() == 40042) {
                throw new BizException(40044,
                        "这个问题需要 AI 智能识别，请先在 AI 助理点「设置」配置门店 API Key 后重试");
            }
            throw e;
        }
    }

    /** 报表执行：指标存在性 → 指标级权限 → 数据范围 → 固定方法执行 */
    private ChartResult executeReport(Intent intent, String requestedChart) {
        if (!metricRegistry.contains(intent.metric())) {
            throw new BizException(40042, "这个问题我暂时答不了，换个问法试试");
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
                intent.valueMode(), intent.days());
        return metricRegistry.execute(intent.metric(), effective, scope);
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
