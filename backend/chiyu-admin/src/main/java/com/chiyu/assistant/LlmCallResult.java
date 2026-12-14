package com.chiyu.assistant;

/**
 * 一次大模型调用的结果与计量（v25）。
 * <p>
 * 只含分类文本与 token 计数，<b>不含任何凭证、请求原文或响应正文</b>，
 * 因此可以安全地用于用量统计与内部传递。
 *
 * @param content           模型输出的文本，失败为 null
 * @param success           是否拿到可解析响应
 * @param promptTokens      输入 token
 * @param completionTokens  输出 token
 * @param errorCode         固定错误码，禁止放异常详情或敏感信息
 */
public record LlmCallResult(String content, boolean success,
                            int promptTokens, int completionTokens, String errorCode) {

    public static LlmCallResult ok(String content, int promptTokens, int completionTokens) {
        return new LlmCallResult(content, true, promptTokens, completionTokens, null);
    }

    public static LlmCallResult fail(String errorCode) {
        return new LlmCallResult(null, false, 0, 0, errorCode);
    }
}
