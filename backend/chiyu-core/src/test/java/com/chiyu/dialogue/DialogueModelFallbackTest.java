package com.chiyu.dialogue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * v26：AI 电话接入模型后的安全护栏与降级测试（纯单元，不启 Spring）。
 * <p>
 * 核心验证：模型只做业务意图分类，急诊/转人工关键词永远优先；
 * 模型不可用时完全回落原规则，对话流程不变。
 */
class DialogueModelFallbackTest {

    private DialogueEngine engineReturning(String modelIntent) {
        DialogueIntentResolver resolver = text -> modelIntent;
        return new DialogueEngine(null, null, null, null, null, null, null, null, null, resolver);
    }

    @Test
    @DisplayName("模型说 BOOK，但出现急诊词时必须转人工（安全护栏优先）")
    void emergencyKeywordBeatsModel() {
        assertThat(engineReturning("BOOK").detectIntent("我牙疼得厉害")).isEqualTo(Intent.EMERGENCY);
        assertThat(engineReturning("PRICE").detectIntent("牙龈出血了")).isEqualTo(Intent.EMERGENCY);
    }

    @Test
    @DisplayName("模型说 PRICE，但用户要求转人工时必须转人工")
    void transferKeywordBeatsModel() {
        assertThat(engineReturning("PRICE").detectIntent("转人工")).isEqualTo(Intent.TRANSFER);
        assertThat(engineReturning("BOOK").detectIntent("找个人接电话")).isEqualTo(Intent.TRANSFER);
    }

    @Test
    @DisplayName("无安全关键词时采用模型给出的业务意图")
    void modelIntentUsed() {
        assertThat(engineReturning("SCHEDULE").detectIntent("下周有哪些医生出诊")).isEqualTo(Intent.SCHEDULE);
        assertThat(engineReturning("BOOK").detectIntent("我想看看牙")).isEqualTo(Intent.BOOK);
    }

    @Test
    @DisplayName("模型返回 null（未配置/超时/不信任）时回落原规则，对话不受影响")
    void modelFailureFallsBackToRule() {
        DialogueEngine engine = engineReturning(null);
        assertThat(engine.detectIntent("多少钱")).isEqualTo(Intent.PRICE);
        assertThat(engine.detectIntent("你们在哪")).isEqualTo(Intent.HOURS_ADDRESS);
        assertThat(engine.detectIntent("预约洗牙")).isEqualTo(Intent.BOOK);
        assertThat(engine.detectIntent("随便聊聊")).isEqualTo(Intent.UNKNOWN);
    }

    @Test
    @DisplayName("模型返回非法意图名时回落规则，不把未知标签带进状态机")
    void illegalModelIntentFallsBack() {
        assertThat(engineReturning("DROP_TABLE").detectIntent("多少钱")).isEqualTo(Intent.PRICE);
    }
}
