package com.chiyu.dialogue;

/**
 * 电话对话的意图识别 SPI（v26）。
 * <p>
 * 放在 core 是为了让 core 的对话引擎不反向依赖 admin 模块。
 * 实现由 admin 注入（LlmDialogueIntentResolver）；未装配时对话引擎自动回落纯规则。
 * <p>
 * 安全约定：本接口<b>只返回意图名</b>，不返回话术、不返回数字、不返回任何业务数据。
 * 急诊与转人工由 DialogueEngine 的关键词守卫独立判定，实现方不得返回这两个意图。
 */
public interface DialogueIntentResolver {

    /**
     * 返回 {@link Intent} 枚举名；null 或不可信值表示不采信，调用方回落规则引擎。
     */
    String resolve(String text);
}
