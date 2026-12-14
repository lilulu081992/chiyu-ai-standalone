package com.chiyu.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.chiyu.dialogue.DialogueIntentResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * AI 电话的大模型意图识别（v26）。
 * <p>
 * 只输出 4 个业务意图标签之一，<b>绝不返回 EMERGENCY / TRANSFER</b>——
 * 急诊与转人工由 DialogueEngine 的关键词守卫独立判定，模型不得覆盖这条安全底线。
 * 模型也不返回价格、排班、话术，这些继续由结构化数据提供。
 * <p>
 * 模型不可用、置信度不足、输出越界时一律返回 null，对话引擎自动回落原规则引擎，
 * 因此配置前后现有电话流程完全兼容。
 */
@Component
public class LlmDialogueIntentResolver implements DialogueIntentResolver {

    private static final Logger log = LoggerFactory.getLogger(LlmDialogueIntentResolver.class);

    private static final Set<String> ALLOWED =
            Set.of("PRICE", "HOURS_ADDRESS", "SCHEDULE", "BOOK");
    private static final double MIN_CONFIDENCE = 0.75;

    private static final String SYSTEM_PROMPT = """
            你是口腔诊所电话助手的"意图分类器"，不是客服，也不是医生。
            只输出一个 JSON 对象，不要任何解释、markdown 或多余文字。

            严禁：报价格、编造数字、输出患者信息、输出 SQL、做诊断或医疗建议。
            特别注意：疼痛/出血/外伤等急诊词，以及"转人工"请求，都由系统独立的安全守卫处理。
            你的输出里永远不允许出现 EMERGENCY 或 TRANSFER。

            intent 只能是以下之一：
            - PRICE：问价格、费用、多少钱
            - HOURS_ADDRESS：问营业时间、地址、停车、怎么走
            - SCHEDULE：问医生、出诊、排班
            - BOOK：想预约、挂号、约时间
            - UNKNOWN：其他或不确定

            输出格式：{"intent":"BOOK","confidence":0.9}
            confidence 为你对分类的把握（0 到 1）。拿不准就输出 UNKNOWN 并给低置信度。
            """;

    private final LlmClient llm;
    private final ObjectMapper mapper;

    public LlmDialogueIntentResolver(LlmClient llm, ObjectMapper mapper) {
        this.llm = llm;
        this.mapper = mapper;
    }

    @Override
    public String resolve(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        LlmCallResult result = llm.chatWithResult(SYSTEM_PROMPT, text, "DIALOGUE_INTENT");
        if (result == null || !result.success() || result.content() == null) {
            return null;
        }
        try {
            String raw = result.content().trim();
            if (raw.startsWith("```")) {
                int nl = raw.indexOf('\n');
                if (nl > 0) raw = raw.substring(nl + 1);
                raw = raw.replaceFirst("```\\s*$", "").trim();
            }
            JsonNode node = mapper.readTree(raw);
            String intent = node.hasNonNull("intent") ? node.get("intent").asText().toUpperCase() : null;
            double confidence = node.path("confidence").asDouble(0.0);
            if (confidence < MIN_CONFIDENCE || intent == null || !ALLOWED.contains(intent)) {
                return null;
            }
            return intent;
        } catch (Exception e) {
            // 不记原始响应：电话原话可能是患者隐私
            return null;
        }
    }
}
