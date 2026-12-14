package com.chiyu.dto;

import java.util.Map;

/**
 * 一轮对话的返回结果。
 */
public record TurnResponse(
        Long sessionId,
        String reply,
        String intent,
        String state,
        Map<String, String> slots,
        Long appointmentId,
        boolean needTransfer,
        String source
) {
}
