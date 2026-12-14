package com.chiyu;

import com.chiyu.assistant.LlmCallResult;
import com.chiyu.assistant.LlmClient;
import com.chiyu.assistant.LlmDialogueIntentResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * v26：AI 电话意图分类器的白名单与置信度边界。
 */
class DialogueModelResolverTest {

    private LlmDialogueIntentResolver resolverReturning(String json) {
        LlmClient fake = new LlmClient() {
            @Override public String chat(String s, String u) { return json; }
            @Override public boolean available() { return true; }
            @Override public String name() { return "test"; }
        };
        return new LlmDialogueIntentResolver(fake, new ObjectMapper());
    }

    @Test
    @DisplayName("合法业务意图：采信")
    void acceptBusinessIntent() {
        String json = "{\"intent\":\"BOOK\",\"confidence\":0.91}";
        assertThat(resolverReturning(json).resolve("想约下周洗牙")).isEqualTo("BOOK");
    }

    @Test
    @DisplayName("模型输出急诊/转人工：一律拒绝，这两个意图只能由关键词守卫产生")
    void rejectSafetyIntents() {
        assertThat(resolverReturning("{\"intent\":\"EMERGENCY\",\"confidence\":0.99}")
                .resolve("牙疼")).isNull();
        assertThat(resolverReturning("{\"intent\":\"TRANSFER\",\"confidence\":0.99}")
                .resolve("转人工")).isNull();
    }

    @Test
    @DisplayName("低置信度、非法标签、非 JSON：全部拒绝，触发规则降级")
    void rejectLowConfidenceAndGarbage() {
        assertThat(resolverReturning("{\"intent\":\"PRICE\",\"confidence\":0.4}")
                .resolve("多少钱")).isNull();
        assertThat(resolverReturning("{\"intent\":\"DROP_TABLE\",\"confidence\":0.99}")
                .resolve("??")).isNull();
        assertThat(resolverReturning("我不能输出 JSON，价格是 999 元")
                .resolve("??")).isNull();
    }
}
