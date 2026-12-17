package com.chiyu.assistant;

import com.chiyu.common.BizException;
import com.chiyu.dto.AssistantCommands.Intent;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 语义词典意图解析（v23，v47 扩充全量指标）。
 * <p>
 * 纯内存匹配：只把自然语言映射成 {@code metric / year / chart / valueMode / days} 标签，
 * <b>不查库、不拼 SQL、不产出任何数字</b>。规则与指标注册表同源，避免两套词表漂移。
 * <p>
 * v47 修复：原来只有 3 个指标有词条，且 "每月/趋势" 这类通用词排在 income.monthly 首位，
 * 导致「今年每月到店人次趋势」被误判成实收趋势。现在改为<b>按命中词长度打分</b>，
 * 长词（"到店人次"）优先于通用词（"每月"），并把 12 个注册指标全部纳入词典，
 * 未配 Key 的门店也能用内置规则查全量报表。
 */
@Component
public class IntentResolver {

    /** 指标关键词：命中多个时取得分最高的，得分并列才提示歧义。 */
    private static final Map<String, List<String>> METRIC_WORDS = new LinkedHashMap<>();
    static {
        METRIC_WORDS.put("store.monthly", List.of(
                "这个月生意", "本月经营", "本月总览", "说说数据", "这个月怎么样", "经营总览"));
        METRIC_WORDS.put("income.monthly", List.of(
                "实收", "收入", "营收", "流水", "收多少钱", "收款", "每月实收", "每月收入", "总收入"));
        METRIC_WORDS.put("patient.source", List.of(
                "患者来源", "来源分布", "来源", "渠道", "从哪儿来", "从哪里来", "老带新", "自然到店", "抖音", "美团"));
        METRIC_WORDS.put("inventory.expiry", List.of(
                "临期", "过期", "快过期", "快到期", "效期", "耗材", "库房", "库存预警"));
        METRIC_WORDS.put("doctor.performance", List.of(
                "医生业绩", "业绩排行", "医生排行", "各位医生", "医生", "业绩"));
        METRIC_WORDS.put("customer.price", List.of(
                "客单价", "平均每单", "每单多少钱", "每笔均价"));
        METRIC_WORDS.put("revisit.rate", List.of(
                "复诊率", "复诊"));
        METRIC_WORDS.put("receivable.outstanding", List.of(
                "欠费", "欠款", "没收回", "未收回", "应收款"));
        METRIC_WORDS.put("visit.monthly", List.of(
                "到店人次", "到店人数", "每月到店", "就诊人数", "来了多少人", "每月就诊", "到店趋势"));
        METRIC_WORDS.put("patient.new.monthly", List.of(
                "初诊人数", "每月初诊", "初诊", "新患者", "首次到店"));
        METRIC_WORDS.put("patient.created.monthly", List.of(
                "患者建档", "新建档", "建档人数", "建档"));
        METRIC_WORDS.put("appointment.monthly", List.of(
                "预约数", "每月预约", "预约趋势", "约了多少", "预约"));
        // 下面这类词只作弱信号：任何具体指标命中时都不能靠它们抢占指标。
        METRIC_WORDS.put("__GENERIC__", List.of("每月", "每个月", "月度", "趋势", "走势"));
    }

    /**
     * 解析问句。多指标同分返回歧义提示，不擅自选一个；完全不命中返回可问示例。
     */
    public Intent resolve(String question) {
        String q = question == null ? "" : question.trim();
        if (q.isEmpty()) {
            throw unknown();
        }
        Map<String, Integer> scores = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> e : METRIC_WORDS.entrySet()) {
            int score = 0;
            for (String word : e.getValue()) {
                if (q.contains(word)) {
                    score += word.length();
                }
            }
            if (score > 0) {
                scores.put(e.getKey(), score);
            }
        }
        // 通用词只作为兜底：有具体指标命中时直接忽略它们。
        Integer generic = scores.remove("__GENERIC__");
        if (scores.isEmpty() && generic != null) {
            scores.put("income.monthly", generic);
        }
        if (scores.isEmpty()) {
            throw unknown();
        }
        int best = scores.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        List<String> winners = scores.entrySet().stream()
                .filter(e -> e.getValue() == best)
                .map(Map.Entry::getKey)
                .toList();
        if (winners.size() > 1) {
            throw new BizException(40043,
                    "想查哪个指标？你提到了多个报表（" + String.join(" / ", winners) + "），请分开问");
        }
        String metric = winners.get(0);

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
                        + "今年每月预约数 / 今年每月实收趋势 / 今年复诊率怎么样 / "
                        + "今年医生业绩排行 / 患者从哪儿来 / 快过期的耗材 / 还有哪些欠费没收回");
    }
}
