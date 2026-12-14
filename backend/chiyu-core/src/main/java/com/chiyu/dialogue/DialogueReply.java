package com.chiyu.dialogue;

import java.util.Map;

/**
 * 一轮对话的处理结果。
 */
public record DialogueReply(
        String reply,
        Intent intent,
        DialogueState state,
        Map<String, String> slots,
        Long appointmentId,
        /** LLM / STRUCTURED / RULE / FALLBACK */
        String source,
        boolean needTransfer
) {
}
