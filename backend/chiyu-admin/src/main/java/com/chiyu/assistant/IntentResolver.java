package com.chiyu.assistant;

import com.chiyu.common.BizException;
import com.chiyu.dto.AssistantCommands.Intent;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 语义词典意图解析（v23，方案 A）。
 * <p>
 * 纯内存匹配：只把自然语言映射成 {@code metric / year / chart / valueMode / days} 标签，
 * <b>不查库、不拼 SQL、不产出任何数字</b>。规则与指标注册表同源，避免两套词表漂移。
 * 接入 LLM 时只需替换本类的实现，下游 MetricRegistry 与 DataScope 完全不动。
 */
@Component
public class IntentResolver {

    /** 指标关键词：命中任一即选中该指标，只写通用词，不含任何真实患者/医生名 */
    private static final Map<String, List<String>> METRIC_WORDS = new LinkedHashMap<>();
    static {
        METRIC_WORDS.put("income.monthly", List.of(
                "实收", "收入", "营收", "流水", "收多少钱", "收款", "每月", "每个月", "月度", "趋势", "走势"));
        METRIC_WORDS.put("patient.source", List.of(
                "患者来源", "来源", "渠道", "从哪儿来", "从哪里来", "老带新", "自然到店", "抖音", "美团"));
        METRIC_WORDS.put("inventory.expiry", List.of(
                "临期", "过期", "快过期", "快到期", "效期", "耗材", "库房", "库存预警"));
    }

    /**
     * 解析问句。多指标同时命中返回歧义提示，不擅自选一个；完全不命中返回可问示例。
     */
    public Intent resolve(String question) {
        String q = question == null ? "" : question.trim();
        if (q.isEmpty()) {
            throw unknown();
        }
        String metric = null;
        int hits = 0;
        for (Map.Entry<String, List<String>> e : METRIC_WORDS.entrySet()) {
            for (String word : e.getValue()) {
                if (q.contains(word)) {
                    metric = e.getKey();
                    hits++;
                    break;
                }
            }
        }
        if (hits == 0) {
            throw unknown();
        }
        if (hits > 1) {
            throw new BizException(40043, "想查哪个指标？可以分开问：每月实收趋势 / 患者来源分布 / 临期过期耗材");
        }

        Integer year = parseYear(q);
        String chart = null;
        if (q.contains("饼") || q.contains("占比")) {
            chart = "pie";
        } else if (q.contains("折线") || q.contains("曲线") || q.contains("图")) {
            chart = "line";
        } else if (q.contains("表") || q.contains("明细")) {
            chart = "table";
        }

        String valueMode = (q.contains("金额") || q.contains("多少钱") || q.contains("营收")) ? "amount" : "count";
        Integer days = null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\s*天").matcher(q);
        if (m.find()) {
            try {
                days = Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {
                days = null;
            }
        }
        return new Intent(metric, year, chart, valueMode, days);
    }

    private Integer parseYear(String q) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(20\\d{2})\\s*年").matcher(q);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {
                // 落到下面的相对年份
            }
        }
        int current = LocalDate.now().getYear();
        if (q.contains("去年")) {
            return current - 1;
        }
        if (q.contains("前年")) {
            return current - 2;
        }
        return current;
    }

    private BizException unknown() {
        return new BizException(40042,
                "这个问题我暂时答不了。我能查的是店里自己的数据，比如："
                        + "这个月生意怎么样 / 这个月有多少患者建档 / 今年每月到店人次 / "
                        + "今年每月预约数 / 今年每月实收趋势 / 患者从哪儿来 / 快过期的耗材");
    }
}
