package com.chiyu.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.chiyu.dto.AssistantCommands.Classification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Set;

/**
 * 意图分类中枢（v24）。
 * <p>
 * 职责：把用户问句交给大模型做分类，把模型输出<b>按严格白名单</b>解析成
 * {@link Classification}。任何一步不合规（超时 / 非 JSON / 未知指标 / 未知检索类型 /
 * 置信度过低）都返回 null，由调用方降级到本地 {@link IntentResolver}。
 * <p>
 * 安全要点：
 * <ol>
 *   <li>system prompt 明确禁止模型输出 SQL、数字、患者数据；</li>
 *   <li>metric / searchType / chart 全部用枚举白名单比对，模型给的值不在表内一律丢弃；</li>
 *   <li>模型只输出"标签 + 关键词原文"，不参与任何查询与计算。</li>
 * </ol>
 */
@Service
public class ClassificationService {

    private static final Logger log = LoggerFactory.getLogger(ClassificationService.class);

    /** 与 MetricRegistry 注册的指标一致（v26 扩充后共 12 个）。新增指标必须同步这里 */
    private static final Set<String> ALLOWED_METRICS = Set.of(
            "income.monthly", "patient.source", "inventory.expiry",
            "doctor.performance", "customer.price", "revisit.rate", "receivable.outstanding",
            "visit.monthly", "patient.new.monthly", "patient.created.monthly",
            "appointment.monthly", "store.monthly");

    private static final Set<String> ALLOWED_SEARCH_TYPES = Set.of("PATIENT", "RECORD");
    private static final Set<String> ALLOWED_CHARTS = Set.of("line", "pie", "table", "bar");
    private static final Set<String> ALLOWED_VALUE_MODES = Set.of("count", "amount");

    private static final String SYSTEM_PROMPT = """
            你是口腔诊所后台报表助理的"意图分类器"，不是聊天机器人，也不是数据分析师。
            你的唯一任务是：读懂用户问句，输出一个 JSON 分类标签。严禁做以下任何事：
            - 严禁输出 SQL、表名、字段名；
            - 严禁编造或估算任何数字、金额、百分比；
            - 严禁输出任何患者姓名、医生姓名、真实业务数据；
            - 严禁回答与分类无关的问题（闲聊、天气、政策等），这类一律 kind=UNKNOWN。

            只输出一个 JSON 对象，不要任何解释文字、不要 markdown 代码块。字段规则：
            - kind: "REPORT"（查统计报表）或 "SEARCH"（查某个患者/病历）或 "UNKNOWN"（其他）；
            - 当 kind=REPORT 时填：
                metric 只能是以下之一：
                income.monthly（每月实收趋势）、patient.source（患者来源分布）、
                inventory.expiry（临期过期耗材）、doctor.performance（医生业绩排行）、
                customer.price（客单价）、revisit.rate（复诊率）、receivable.outstanding（欠费欠款）、
                visit.monthly（每月到店人次/就诊人数）、patient.new.monthly（每月初诊人数）、
                patient.created.monthly（每月新建档人数）、appointment.monthly（每月预约数）、
                store.monthly（本月经营总览：到店、初诊、复诊、预约、收费一次给全）；
                year 填 4 位年份整数，用户没说就填 null；
                chart 只能是 line / pie / table / bar，没要求就填 null；
                valueMode 只能是 count（按人数）或 amount（按金额），没要求填 null；
                days 填整数天数（如"30天内"填 30），没要求填 null；
                searchType 与 keyword 填 null；
            - 当 kind=SEARCH 时填：
                searchType 只能是 PATIENT（找患者档案）或 RECORD（找病历）；
                keyword 填用户要找的姓名/病历号/关键词原文（这是唯一允许原样回填的文字）；
                metric/year/chart/valueMode/days 全填 null；
            - confidence: 0 到 1 之间的小数，表示你对本次分类的把握。

            示例：
            用户："今年每月实收做个折线图"
            输出：{"kind":"REPORT","metric":"income.monthly","year":2026,"chart":"line","valueMode":null,"days":null,"searchType":null,"keyword":null,"confidence":0.95}

            用户："这个月有多少患者建档"
            输出：{"kind":"REPORT","metric":"patient.created.monthly","year":2026,"chart":null,"valueMode":null,"days":null,"searchType":null,"keyword":null,"confidence":0.9}

            用户："这个月来了多少人"
            输出：{"kind":"REPORT","metric":"visit.monthly","year":2026,"chart":null,"valueMode":null,"days":null,"searchType":null,"keyword":null,"confidence":0.9}

            用户："这个月生意怎么样，说说数据"
            输出：{"kind":"REPORT","metric":"store.monthly","year":null,"chart":"table","valueMode":null,"days":null,"searchType":null,"keyword":null,"confidence":0.9}

            用户："帮我找一下张慧敏的档案"
            输出：{"kind":"SEARCH","metric":null,"year":null,"chart":null,"valueMode":null,"days":null,"searchType":"PATIENT","keyword":"张慧敏","confidence":0.9}

            用户："今天天气怎么样"
            输出：{"kind":"UNKNOWN","metric":null,"year":null,"chart":null,"valueMode":null,"days":null,"searchType":null,"keyword":null,"confidence":0.1}
            """;

    private final LlmClient llm;
    private final ObjectMapper mapper;

    public ClassificationService(LlmClient llm, ObjectMapper mapper) {
        this.llm = llm;
        this.mapper = mapper;
    }

    /** 分类结果 + 调用状态，供上层区分"未配置 Key"与"模型答不好" */
    public record ClassificationOutcome(Classification classification, String errorCode) {
        public boolean noKey() {
            return "NO_KEY".equals(errorCode) || "NO_TENANT".equals(errorCode);
        }
    }

    /** v25：带调用状态的分类，真实计量由 LlmClient 内部完成 */
    public ClassificationOutcome classifyWithStatus(String question) {
        if (!llm.available()) {
            return new ClassificationOutcome(null, "NO_KEY");
        }
        LlmCallResult call = llm.chatWithResult(SYSTEM_PROMPT, question);
        if (call == null) {
            // 防御不规范客户端实现（如测试替身）返回 null，绝不让 NPE 打断降级链路
            return new ClassificationOutcome(null, "EMPTY_RESPONSE");
        }
        if (!call.success() || call.content() == null || call.content().isBlank()) {
            return new ClassificationOutcome(null, call.errorCode() == null ? "EMPTY_RESPONSE" : call.errorCode());
        }
        String raw = call.content();
        try {
            // 宽容处理模型可能包了 ```json ``` 的情况
            String json = stripCodeFence(raw.trim());
            JsonNode node = mapper.readTree(json);
            String valueMode = textOrNull(node, "valueMode");
            valueMode = "amount".equalsIgnoreCase(valueMode) ? "amount"
                    : ("count".equalsIgnoreCase(valueMode) ? "count" : null);
            Classification c = new Classification(
                    text(node, "kind"),
                    textOrNull(node, "metric"),
                    intOrNull(node, "year"),
                    textOrNull(node, "chart"),
                    valueMode,
                    intOrNull(node, "days"),
                    normalizeSearchType(textOrNull(node, "searchType")),
                    trimKeyword(textOrNull(node, "keyword")),
                    doubleOr(node, "confidence", 0.0));

            if (!valid(c)) {
                log.warn("大模型分类未通过白名单校验，降级本地词典");
                return new ClassificationOutcome(null, "REJECTED");
            }
            return new ClassificationOutcome(c, null);
        } catch (Exception e) {
            log.warn("大模型分类解析失败，降级本地词典：type={}", e.getClass().getSimpleName());
            return new ClassificationOutcome(null, "BAD_RESPONSE");
        }
    }

    /** 兼容旧调用方：返回 null 表示不可采信，必须降级本地词典 */
    public Classification classify(String question) {
        return classifyWithStatus(question).classification();
    }

    /** 白名单 + 置信度校验。任何不合法都拒绝，绝不"猜一个" */
    private boolean valid(Classification c) {
        if (c.confidence() < 0.6) {
            return false;
        }
        if (c.isReport()) {
            return c.metric() != null && ALLOWED_METRICS.contains(c.metric())
                    && (c.chart() == null || ALLOWED_CHARTS.contains(c.chart()))
                    && (c.valueMode() == null || ALLOWED_VALUE_MODES.contains(c.valueMode()))
                    && (c.year() == null || (c.year() >= 2000 && c.year() <= 2100))
                    && (c.days() == null || (c.days() > 0 && c.days() <= 365));
        }
        if (c.isSearch()) {
            return c.searchType() != null && ALLOWED_SEARCH_TYPES.contains(c.searchType())
                    && c.keyword() != null && !c.keyword().isBlank() && c.keyword().length() <= 64;
        }
        // UNKNOWN 交给本地词典兜底（可能模型误判，词典能识别就不算失败）
        return false;
    }

    private static String stripCodeFence(String s) {
        if (s.startsWith("```")) {
            int firstNl = s.indexOf('\n');
            if (firstNl > 0) {
                s = s.substring(firstNl + 1);
            }
            s = s.replaceFirst("```\\s*$", "").trim();
        }
        return s;
    }

    private static String normalizeSearchType(String s) {
        if (s == null) return null;
        if ("患者".equals(s) || "patient".equalsIgnoreCase(s)) return "PATIENT";
        if ("病历".equals(s) || "record".equalsIgnoreCase(s)) return "RECORD";
        return s.toUpperCase();
    }

    private static String trimKeyword(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String text(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.get(field).asText() : null;
    }

    private static String textOrNull(JsonNode node, String field) {
        return text(node, field);
    }

    private static Integer intOrNull(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return v != null && v.isNumber() ? v.asInt() : null;
    }

    private static double doubleOr(JsonNode node, String field, double def) {
        JsonNode v = node.get(field);
        return v != null && v.isNumber() ? v.asDouble() : def;
    }

    private static String abbreviate(String s) {
        if (s == null) return "";
        return s.length() > 200 ? s.substring(0, 200) + "..." : s;
    }
}
