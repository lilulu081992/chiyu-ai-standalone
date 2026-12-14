package com.chiyu.assistant;

/**
 * 大模型客户端抽象（v24 → v25 增强）。
 * <p>
 * 与 {@code SpeechProvider} 同一设计意图：供应商可替换，业务代码不感知。
 * 本接口只暴露"给一段 system + user，拿回一段文本"，刻意不提供任何
 * 工具调用 / 函数调用 / Ability 入口——从接口层面杜绝"大模型去查库"。
 * <p>
 * v25 新增 {@link #chatWithResult(String, String)} 用于携带 token 计量；
 * 默认方法兼容旧实现（测试里的假客户端无需改动）。
 */
public interface LlmClient {

    /**
     * 发起一次对话补全，返回模型输出的文本（通常是 JSON 字符串）。
     * 调用方负责按严格 schema 解析与校验，解析失败必须能安全降级。
     */
    String chat(String systemPrompt, String userPrompt);

    /**
     * v25：带计量的调用。真实客户端应覆写以返回 token 用量与固定错误码。
     */
    default LlmCallResult chatWithResult(String systemPrompt, String userPrompt) {
        return chatWithResult(systemPrompt, userPrompt, "CLASSIFY");
    }

    /**
     * v26：带场景标识的调用，用于用量按场景区分（CLASSIFY 报表 / DIALOGUE_INTENT 电话）。
     * 默认实现忽略场景标记，兼容未升级的测试替身与旧实现。
     */
    default LlmCallResult chatWithResult(String systemPrompt, String userPrompt, String callType) {
        String content = chat(systemPrompt, userPrompt);
        return content == null ? LlmCallResult.fail("EMPTY_RESPONSE")
                : LlmCallResult.ok(content, 0, 0);
    }

    /** 当前客户端是否可用。不可用时节流，上层直接走本地词典 */
    boolean available();

    /** 供应商名称，写入日志便于定位 */
    String name();
}
