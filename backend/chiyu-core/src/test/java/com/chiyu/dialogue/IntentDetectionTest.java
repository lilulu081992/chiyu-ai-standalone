package com.chiyu.dialogue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 意图识别单元测试（纯逻辑，不依赖 Spring 上下文）。
 * <p>
 * v2 只有 5 个业务意图，这里逐一验证边界，尤其验证优先级：
 * 转人工 &gt; 急诊 &gt; 价格 &gt; 预约 &gt; 医生 &gt; 门店信息。
 */
class IntentDetectionTest {

    private final DialogueEngine engine =
            new DialogueEngine(null, null, null, null, null, null, null, null, null);

    @Test
    @DisplayName("价格类问法识别为 PRICE")
    void priceIntent() {
        assertThat(engine.detectIntent("种植牙多少钱")).isEqualTo(Intent.PRICE);
        assertThat(engine.detectIntent("你们洗牙什么价格")).isEqualTo(Intent.PRICE);
        assertThat(engine.detectIntent("正畸费用大概多少")).isEqualTo(Intent.PRICE);
    }

    @Test
    @DisplayName("预约类问法识别为 BOOK")
    void bookIntent() {
        assertThat(engine.detectIntent("我想预约洗牙")).isEqualTo(Intent.BOOK);
        assertThat(engine.detectIntent("帮我约一下周三")).isEqualTo(Intent.BOOK);
    }

    @Test
    @DisplayName("急诊类问法识别为 EMERGENCY，优先级高于价格与预约")
    void emergencyIntent() {
        assertThat(engine.detectIntent("我牙疼得厉害")).isEqualTo(Intent.EMERGENCY);
        assertThat(engine.detectIntent("牙龈肿痛怎么办")).isEqualTo(Intent.EMERGENCY);
        assertThat(engine.detectIntent("牙出血了")).isEqualTo(Intent.EMERGENCY);
        // 同时含「多少钱」与「疼」时，安全优先
        assertThat(engine.detectIntent("牙疼治疗多少钱")).isEqualTo(Intent.EMERGENCY);
        // 同时含「预约」与「疼」时，安全优先
        assertThat(engine.detectIntent("牙疼想预约")).isEqualTo(Intent.EMERGENCY);
    }

    @Test
    @DisplayName("要求转人工识别为 TRANSFER，且优先级最高")
    void transferIntent() {
        assertThat(engine.detectIntent("我要转人工")).isEqualTo(Intent.TRANSFER);
        assertThat(engine.detectIntent("找个人跟我说")).isEqualTo(Intent.TRANSFER);
        // 即便同时提到急诊，用户明确要人接就直接转
        assertThat(engine.detectIntent("牙疼，转人工")).isEqualTo(Intent.TRANSFER);
    }

    @Test
    @DisplayName("地址与营业时间合并为 HOURS_ADDRESS")
    void hoursAddressIntent() {
        assertThat(engine.detectIntent("你们在哪")).isEqualTo(Intent.HOURS_ADDRESS);
        assertThat(engine.detectIntent("几点上班")).isEqualTo(Intent.HOURS_ADDRESS);
        assertThat(engine.detectIntent("有停车位吗")).isEqualTo(Intent.HOURS_ADDRESS);
        assertThat(engine.detectIntent("坐地铁怎么走")).isEqualTo(Intent.HOURS_ADDRESS);
    }

    @Test
    @DisplayName("医生与出诊问法识别为 SCHEDULE")
    void scheduleIntent() {
        assertThat(engine.detectIntent("李主任什么时候出诊")).isEqualTo(Intent.SCHEDULE);
        assertThat(engine.detectIntent("你们有正畸专家吗")).isEqualTo(Intent.SCHEDULE);
    }

    @Test
    @DisplayName("空输入按问候处理")
    void emptyIsGreeting() {
        assertThat(engine.detectIntent("")).isEqualTo(Intent.GREETING);
        assertThat(engine.detectIntent(null)).isEqualTo(Intent.GREETING);
    }

    @Test
    @DisplayName("无关内容识别为 UNKNOWN，不猜测")
    void unknownIntent() {
        assertThat(engine.detectIntent("今天天气不错")).isEqualTo(Intent.UNKNOWN);
    }
}
