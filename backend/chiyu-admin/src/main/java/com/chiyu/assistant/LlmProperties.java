package com.chiyu.assistant;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * AI 助理的大模型配置（v24）。
 * <p>
 * 沿用项目既有 provider 模式（speech / sms / call-control）：
 * <ul>
 *   <li>{@code mock}：不联网，意图解析走本地语义词典，无 Key 也能跑；</li>
 *   <li>{@code http}：接 DeepSeek OpenAI 兼容接口，Key 只从环境变量取，不写死在配置里。</li>
 * </ul>
 * 无论哪一档，大模型都<b>只做意图分类</b>，不产出 SQL、不产出数字、不碰数据库。
 */
@Component
@ConfigurationProperties(prefix = "chiyu.assistant.llm")
public class LlmProperties {

    /** mock / http */
    private String provider = "mock";
    /** DeepSeek OpenAI 兼容网关根地址 */
    private String baseUrl = "https://api.deepseek.com";
    /** 模型名，分类任务用 chat 版即可，不需要 reasoner */
    private String model = "deepseek-chat";
    /** 连接与读取超时（毫秒）。分类是轻量请求，8 秒足够，超时即降级词典 */
    private int timeoutMs = 8000;
    /** 分类任务要稳定输出，温度固定 0 */
    private double temperature = 0.0;

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(int timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public double getTemperature() {
        return temperature;
    }

    public void setTemperature(double temperature) {
        this.temperature = temperature;
    }
}
