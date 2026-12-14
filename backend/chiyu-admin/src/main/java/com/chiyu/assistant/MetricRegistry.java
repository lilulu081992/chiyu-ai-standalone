package com.chiyu.assistant;

import com.chiyu.auth.Perm;
import com.chiyu.dto.AssistantCommands.ChartResult;
import com.chiyu.dto.AssistantCommands.Intent;
import com.chiyu.dto.AssistantCommands.QueryScope;
import com.chiyu.ops.FinanceService;
import com.chiyu.ops.InventoryService;
import com.chiyu.ops.StoreMetricService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 指标注册表（v23）。
 * <p>
 * metric_id → 执行函数 + 所需权限 + 允许图表。这是"AI 不生成 SQL"的落点：
 * 所有数字只从这三个固定 Java 方法出来。指标放代码不放数据库，
 * 避免"库里有指标、代码没实现"的脱节。
 */
@Component
public class MetricRegistry {

    /**
     * 执行函数签名：(意图, 数据范围) → 结果对象。
     * 数据范围由服务端推导后传入，指标方法内部据此收窄查询。
     */
    @FunctionalInterface
    interface Executor {
        ChartResult execute(Intent intent, QueryScope scope);
    }

    private record Definition(String metric, String perm, List<String> charts, Executor executor) {
    }

    private final Map<String, Definition> definitions = new LinkedHashMap<>();

    public MetricRegistry(FinanceService financeService, InventoryService inventoryService,
                          StoreMetricService storeMetricService) {
        definitions.put("income.monthly", new Definition(
                "income.monthly", Perm.OPS_FINANCE_VIEW, List.of("line", "table"),
                (intent, scope) -> financeService.monthlyNet(
                        intent.year() == null ? java.time.LocalDate.now().getYear() : intent.year(), scope)));
        definitions.put("patient.source", new Definition(
                "patient.source", Perm.REPORT_VIEW, List.of("pie", "table"),
                (intent, scope) -> financeService.sourceMix(
                        intent.year() == null ? java.time.LocalDate.now().getYear() : intent.year(),
                        scope, intent.valueMode())));
        definitions.put("inventory.expiry", new Definition(
                "inventory.expiry", Perm.OPS_INVENTORY_VIEW, List.of("table"),
                (intent, scope) -> inventoryService.expiring(
                        intent.days() == null ? 30 : intent.days(), scope)));
        // v24 新增 4 个指标
        definitions.put("doctor.performance", new Definition(
                "doctor.performance", Perm.OPS_FINANCE_VIEW, List.of("bar", "table"),
                (intent, scope) -> financeService.doctorPerformance(
                        intent.year() == null ? java.time.LocalDate.now().getYear() : intent.year(), scope)));
        definitions.put("customer.price", new Definition(
                "customer.price", Perm.OPS_FINANCE_VIEW, List.of("line", "table"),
                (intent, scope) -> financeService.customerPrice(
                        intent.year() == null ? java.time.LocalDate.now().getYear() : intent.year(), scope)));
        definitions.put("revisit.rate", new Definition(
                "revisit.rate", Perm.REPORT_VIEW, List.of("line", "table"),
                (intent, scope) -> financeService.revisitRate(
                        intent.year() == null ? java.time.LocalDate.now().getYear() : intent.year(), scope)));
        definitions.put("receivable.outstanding", new Definition(
                "receivable.outstanding", Perm.OPS_FINANCE_VIEW, List.of("table"),
                (intent, scope) -> financeService.receivableOutstanding(scope)));
        // v26 新增 5 个门店运营指标：把概览页已经在算的口径接进字典，
        // 解决"这个月来了多少人/新进几个患者"这类最常问、原来答不了的问题。
        // 权限给 REPORT_VIEW：到店与预约的天数对前台无害；含金额的 store.monthly 单独要财务权限。
        definitions.put("visit.monthly", new Definition(
                "visit.monthly", Perm.REPORT_VIEW, List.of("line", "table"),
                (intent, scope) -> storeMetricService.visitMonthly(
                        intent.year() == null ? java.time.LocalDate.now().getYear() : intent.year(), scope)));
        definitions.put("patient.new.monthly", new Definition(
                "patient.new.monthly", Perm.REPORT_VIEW, List.of("line", "table"),
                (intent, scope) -> storeMetricService.newPatientMonthly(
                        intent.year() == null ? java.time.LocalDate.now().getYear() : intent.year(), scope)));
        definitions.put("patient.created.monthly", new Definition(
                "patient.created.monthly", Perm.REPORT_VIEW, List.of("line", "table"),
                (intent, scope) -> storeMetricService.createdMonthly(
                        intent.year() == null ? java.time.LocalDate.now().getYear() : intent.year(), scope)));
        definitions.put("appointment.monthly", new Definition(
                "appointment.monthly", Perm.REPORT_VIEW, List.of("line", "table"),
                (intent, scope) -> storeMetricService.appointmentMonthly(
                        intent.year() == null ? java.time.LocalDate.now().getYear() : intent.year(), scope)));
        definitions.put("store.monthly", new Definition(
                "store.monthly", Perm.OPS_FINANCE_VIEW, List.of("table"),
                (intent, scope) -> storeMetricService.storeOverview(scope)));
    }

    /** 指标是否存在（意图解析后先判存在，再做权限校验） */
    public boolean contains(String metric) {
        return metric != null && definitions.containsKey(metric);
    }

    /** 该指标所需权限点 */
    public String permOf(String metric) {
        Definition d = definitions.get(metric);
        return d == null ? null : d.perm();
    }

    /** 用户请求的图表类型是否在允许范围内；不在则用默认图表 */
    public String chartOf(String metric, String requested) {
        Definition d = definitions.get(metric);
        if (d == null) {
            return "table";
        }
        return requested != null && d.charts().contains(requested)
                ? requested : d.charts().get(0);
    }

    /**
     * 执行指标查询。
     * <p>
     * <b>只读事务</b>：AI 助理这条链路永远不能改数据。除了"实现上只写 select"之外，
     * 这里再上一层数据库级约束——连接置为 readOnly 后，Connector/J 会向 MySQL 下发
     * {@code SET SESSION TRANSACTION READ ONLY}，即使将来有人在指标里手滑写下
     * update/delete，也会被数据库直接拒绝，而不是悄悄改了账。
     */
    @Transactional(readOnly = true)
    public ChartResult execute(String metric, Intent intent, QueryScope scope) {
        Definition d = definitions.get(metric);
        if (d == null) {
            throw new com.chiyu.common.BizException(40044, "未注册的指标：" + metric);
        }
        return d.executor().execute(intent, scope);
    }

    /** AI 助理引导问法（按权限过滤在 AssistantService 完成） */
    public List<String> allMetrics() {
        return List.copyOf(definitions.keySet());
    }
}
