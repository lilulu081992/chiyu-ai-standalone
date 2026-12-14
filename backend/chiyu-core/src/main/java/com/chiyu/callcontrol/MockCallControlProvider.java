package com.chiyu.callcontrol;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 呼叫控制的空实现（Stub），用内存状态模拟运营商侧的转移开关。
 * <p>
 * 接真实线路时替换此实现：{@code enableTransfer} 调运营商 API 配置无条件/遇忙转移，
 * {@code disableTransfer} 调 API 撤销。接口契约不变，业务代码不用改。
 */
public class MockCallControlProvider implements CallControlProvider {

    private static final Logger log = LoggerFactory.getLogger(MockCallControlProvider.class);

    private final Map<Long, TransferState> states = new ConcurrentHashMap<>();

    @Override
    public TransferResult enableTransfer(Long tenantId, String publicNumber, String transferNumber) {
        if (tenantId == null) {
            return new TransferResult(false, TransferState.UNKNOWN, "缺少门店 ID");
        }
        if (transferNumber == null || transferNumber.isBlank()) {
            return new TransferResult(false, TransferState.DISABLED, "缺少接入号，无法建立转移");
        }
        states.put(tenantId, TransferState.ENABLED);
        log.info("[CALL-CONTROL] 门店 {} 已建立转移：{} -> {}", tenantId, publicNumber, transferNumber);
        return new TransferResult(true, TransferState.ENABLED, "转移已建立");
    }

    @Override
    public TransferResult disableTransfer(Long tenantId) {
        if (tenantId == null) {
            return new TransferResult(false, TransferState.UNKNOWN, "缺少门店 ID");
        }
        states.put(tenantId, TransferState.DISABLED);
        log.warn("[CALL-CONTROL] 门店 {} 已关闭转移，来电回到原号码", tenantId);
        return new TransferResult(true, TransferState.DISABLED, "转移已关闭，来电回到原号码");
    }

    @Override
    public CallbackResult callback(Long tenantId, String patientNumber, String reason) {
        if (patientNumber == null || patientNumber.isBlank()) {
            return new CallbackResult(false, null, "缺少被叫号码");
        }
        String callbackId = "cb-" + tenantId + "-" + System.currentTimeMillis();
        log.info("[CALL-CONTROL] 门店 {} 发起回拨 {}，原因：{}", tenantId, patientNumber, reason);
        return new CallbackResult(true, callbackId, "回拨已发起");
    }

    @Override
    public TransferResult transferToHuman(Long sessionId, String summary) {
        log.info("[CALL-CONTROL] 会话 {} 转人工，摘要：{}", sessionId, summary);
        return new TransferResult(true, TransferState.ENABLED, "已转接前台");
    }

    @Override
    public TransferState queryState(Long tenantId) {
        return states.getOrDefault(tenantId, TransferState.UNKNOWN);
    }
}
