package com.chiyu;

import com.chiyu.assistant.ClassificationService;
import com.chiyu.assistant.LlmClient;
import com.chiyu.dto.AssistantCommands.Classification;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * v24：大模型意图分类的安全边界测试（纯单元，不启 Spring）。
 * <p>
 * 核心验证：模型输出必须过白名单 + 置信度，任何越界标签一律拒绝返回 null（触发降级）。
 */
class AssistantLlmTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private ClassificationService serviceReturning(String json) {
        LlmClient fake = new LlmClient() {
            @Override public String chat(String systemPrompt, String userPrompt) { return json; }
            @Override public boolean available() { return true; }
            @Override public String name() { return "test"; }
        };
        return new ClassificationService(fake, mapper);
    }

    @Test
    @DisplayName("合法报表分类：通过白名单，字段解析正确")
    void validReport() {
        String json = "{\"kind\":\"REPORT\",\"metric\":\"income.monthly\",\"year\":2026,"
                + "\"chart\":\"line\",\"valueMode\":null,\"days\":null,"
                + "\"searchType\":null,\"keyword\":null,\"confidence\":0.95}";
        Classification c = serviceReturning(json).classify("今年每月实收");
        assertThat(c).isNotNull();
        assertThat(c.isReport()).isTrue();
        assertThat(c.metric()).isEqualTo("income.monthly");
        assertThat(c.year()).isEqualTo(2026);
        assertThat(c.chart()).isEqualTo("line");
    }

    @Test
    @DisplayName("合法检索分类：PATIENT + 关键词原文回填")
    void validSearch() {
        String json = "{\"kind\":\"SEARCH\",\"metric\":null,\"year\":null,\"chart\":null,"
                + "\"valueMode\":null,\"days\":null,\"searchType\":\"PATIENT\","
                + "\"keyword\":\"张慧敏\",\"confidence\":0.9}";
        Classification c = serviceReturning(json).classify("找张慧敏");
        assertThat(c).isNotNull();
        assertThat(c.isSearch()).isTrue();
        assertThat(c.searchType()).isEqualTo("PATIENT");
        assertThat(c.keyword()).isEqualTo("张慧敏");
    }

    @Test
    @DisplayName("白名单外指标：拒绝，返回 null 触发降级")
    void rejectUnknownMetric() {
        String json = "{\"kind\":\"REPORT\",\"metric\":\"drop_all_tables\",\"year\":2026,"
                + "\"chart\":null,\"valueMode\":null,\"days\":null,"
                + "\"searchType\":null,\"keyword\":null,\"confidence\":0.99}";
        assertThat(serviceReturning(json).classify("??")).isNull();
    }

    @Test
    @DisplayName("低置信度：拒绝")
    void rejectLowConfidence() {
        String json = "{\"kind\":\"REPORT\",\"metric\":\"income.monthly\",\"year\":2026,"
                + "\"chart\":null,\"valueMode\":null,\"days\":null,"
                + "\"searchType\":null,\"keyword\":null,\"confidence\":0.3}";
        assertThat(serviceReturning(json).classify("??")).isNull();
    }

    @Test
    @DisplayName("UNKNOWN 与非 JSON：拒绝，绝不让模型幻觉进入执行层")
    void rejectUnknownAndGarbage() {
        String unknown = "{\"kind\":\"UNKNOWN\",\"metric\":null,\"year\":null,\"chart\":null,"
                + "\"valueMode\":null,\"days\":null,\"searchType\":null,\"keyword\":null,\"confidence\":0.1}";
        assertThat(serviceReturning(unknown).classify("天气")).isNull();
        assertThat(serviceReturning("我是模型，SQL 如下：select * from payment").classify("??")).isNull();
    }

    @Test
    @DisplayName("markdown 代码围栏包裹的 JSON：兼容解析")
    void parseFencedJson() {
        String json = "```json\n{\"kind\":\"REPORT\",\"metric\":\"revisit.rate\",\"year\":2026,"
                + "\"chart\":null,\"valueMode\":null,\"days\":null,"
                + "\"searchType\":null,\"keyword\":null,\"confidence\":0.9}\n```";
        Classification c = serviceReturningNullIfNeeded(json);
        assertThat(c).isNotNull();
        assertThat(c.metric()).isEqualTo("revisit.rate");
    }

    // 复用同一个 client，以下辅助仅为可读性
    private Classification serviceReturningNullIfNeeded(String raw) {
        LlmClient client = new LlmClient() {
            public String chat(String s, String u) { return raw; }
            public boolean available() { return true; }
            public String name() { return "test"; }
        };
        return new ClassificationService(client, new com.fasterxml.jackson.databind.ObjectMapper())
                .classify("q");
    }
}
