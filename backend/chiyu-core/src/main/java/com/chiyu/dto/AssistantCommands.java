package com.chiyu.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * AI 报表助理的 API 契约。
 * <p>
 * 核心约定：AI（或语义词典）只产出 {@link Intent} 这类枚举标签，不产出 SQL、不产出数字；
 * 数字一律由执行层的 Java 方法查库计算后写入 {@link ChartResult}。
 * <p>
 * 放在 core 模块是为了让 ops 服务（FinanceService 等）与 assistant 服务都能引用，
 * 不产生模块循环依赖。
 */
public final class AssistantCommands {

    private AssistantCommands() {
    }

    /** 前端提交的问句；不接受 tenantId / doctorId，防止伪造越权 */
    public record QueryCommand(String question, Integer year, String chart) {
    }

    /**
     * 数据范围：由服务端从登录态推导，前端不可指定。
     *
     * @param tenantId 当前门店，来自 TenantContext（已由拦截器校验授权）
     * @param scope    ALL 全店 / OWN 仅本人
     * @param doctorId OWN 时的医生 ID，来自 sys_user_tenant
     */
    public record QueryScope(Long tenantId, String scope, Long doctorId) {
        public boolean isOwn() {
            return "OWN".equals(scope);
        }
    }

    /**
     * 解析后的意图：只有枚举标签与原文限定词，没有任何数据访问能力。
     * <p>
     * period / doctorKeyword / storeKeyword 仅用于告诉调用方"用户问句里带了什么限定"，
     * 指标方法本身仍只按服务端推导的 year 与 QueryScope 取数，不能信任这些词去查别店/别人的数据。
     */
    public record Intent(String metric, Integer year, String chart, String valueMode, Integer days,
                         String period, String doctorKeyword, String storeKeyword) {
        public Intent(String metric, Integer year, String chart, String valueMode, Integer days) {
            this(metric, year, chart, valueMode, days, null, null, null);
        }

        /** 保留原有 5 参构造，同时把新解析出的限定词带上 */
        public Intent withQualifiers(String period, String doctorKeyword, String storeKeyword) {
            return new Intent(metric, year, chart, valueMode, days, period, doctorKeyword, storeKeyword);
        }
    }

    // ---- v24：大模型分类结果 ----

    /** 意图大类：报表 / 检索。LLM 必须先分大类，再给具体标签 */
    public enum IntentKind { REPORT, SEARCH }

    /**
     * 大模型输出的统一分类结果（v24）。
     * <p>
     * 全部是字符串标签，<b>无任何数据访问能力、无 SQL、无具体数字</b>。
     * 检索类 keyword 是患者姓名/病历号/关键词的原文，后端据此调用固定查询方法；
     * 报表类字段语义与 {@link Intent} 一致。是否采信由服务端白名单校验决定。
     */
    public record Classification(
            String kind,        // REPORT / SEARCH
            String metric,      // 报表指标 ID
            Integer year,
            String chart,
            String valueMode,
            Integer days,
            String searchType,  // PATIENT / RECORD
            String keyword,     // 检索关键词原文
            double confidence) {

        public boolean isReport() {
            return "REPORT".equalsIgnoreCase(kind);
        }

        public boolean isSearch() {
            return "SEARCH".equalsIgnoreCase(kind);
        }
    }

    /** 检索命中的一条患者记录（v24）。敏感字段已按展示口径处理 */
    public record SearchHit(
            Long patientId,
            String chartNo,
            String name,
            String phoneMasked,
            String source,
            String lastVisitDate,
            String summary) {
    }

    /** 检索结果（v24）。与 ChartResult 一样，只由后端查库产出 */
    public record SearchResult(
            String searchType,
            String keyword,
            List<SearchHit> hits,
            int total,
            String caliber,
            String scope,
            LocalDateTime generatedAt) {
    }

    /** 图表系列 */
    public record Series(String name, List<BigDecimal> values) {
    }

    /**
     * 统一结果对象。图形（labels/series）与表格（rows）必须来自同一份查询结果，
     * 保证"切表看数"与图形完全一致。
     */
    public record ChartResult(String metric, String title, String unit, String chart,
                              List<String> labels, List<Series> series,
                              List<Map<String, Object>> rows, String caliber,
                              String scope, LocalDateTime generatedAt, List<String> warnings) {

        public static ChartResult of(String metric, String title, String unit, String chart,
                                     List<String> labels, List<Series> series,
                                     List<Map<String, Object>> rows, String caliber,
                                     QueryScope scope) {
            return new ChartResult(metric, title, unit, chart, labels, series, rows, caliber,
                    scope.scope(), LocalDateTime.now(), List.of());
        }

        /** 追加一条前端可见提示（如"未配置 Key，当前为规则匹配"），不改动数字本身 */
        public ChartResult withWarning(String warning) {
            java.util.List<String> next = new java.util.ArrayList<>(
                    warnings == null ? List.of() : warnings);
            next.add(warning);
            return new ChartResult(metric, title, unit, chart, labels, series, rows,
                    caliber, scope, generatedAt, next);
        }
    }
}
