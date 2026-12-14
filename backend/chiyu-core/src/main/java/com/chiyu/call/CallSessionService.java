package com.chiyu.call;

import com.chiyu.common.BizException;
import com.chiyu.common.CallerIdHasher;
import com.chiyu.domain.CallSession;
import com.chiyu.metering.AiUsageService;
import com.chiyu.metering.MeteringService;
import com.chiyu.repository.CallSessionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 通话会话的创建与结算。
 * <p>
 * 从 {@code CallController} 抽出来的原因很实际：一通电话现在有两个入口——
 * 文本接口（演示、联调）和音频接入层（真实来电）。会话怎么建、挂了怎么结算
 * 只能有一份实现，否则两个入口的用量统计迟早对不上。
 */
@Service
public class CallSessionService {

    private static final Logger log = LoggerFactory.getLogger(CallSessionService.class);

    private final CallSessionMapper sessionMapper;
    private final MeteringService meteringService;
    private final AiUsageService aiUsageService;

    public CallSessionService(CallSessionMapper sessionMapper, MeteringService meteringService,
                              AiUsageService aiUsageService) {
        this.sessionMapper = sessionMapper;
        this.meteringService = meteringService;
        this.aiUsageService = aiUsageService;
    }

    /** 建立会话。调用方需先做服务期校验。 */
    public CallSession open(Long tenantId, String callerNumber, Integer direction) {
        boolean hasCaller = callerNumber != null && !callerNumber.isBlank();
        CallSession session = new CallSession();
        session.setTenantId(tenantId);
        session.setCallId("CALL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        session.setCallerMasked(hasCaller ? CallerIdHasher.mask(callerNumber) : "未知来电");
        session.setCallerHmac(hasCaller ? CallerIdHasher.hmac(callerNumber) : null);
        session.setDirection(direction == null ? 1 : direction);
        session.setStatus("GREETING");
        session.setFallbackLevel("L1");
        session.setStartTime(LocalDateTime.now());
        session.setCreatedAt(LocalDateTime.now());
        sessionMapper.insert(session);
        meteringService.onCallStart(tenantId);
        return session;
    }

    /**
     * 挂机结算。幂等：已经结束的会话再次调用不会重复累计用量。
     */
    public CallSession end(Long sessionId) {
        CallSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BizException(404, "会话不存在");
        }
        if ("ENDED".equals(session.getStatus())) {
            return session;
        }
        LocalDateTime end = LocalDateTime.now();
        int seconds = session.getStartTime() == null ? 0
                : (int) Duration.between(session.getStartTime(), end).getSeconds();
        boolean transferred = "TRANSFERRED".equals(session.getStatus());

        session.setEndTime(end);
        session.setDurationSec(seconds);
        session.setStatus("ENDED");
        sessionMapper.updateById(session);

        Long tenantId = session.getTenantId();
        meteringService.onDuration(tenantId, seconds);
        // AI 计费：6 秒取整、不足 5 秒不计；按话单号幂等，转人工已落过就不再累计
        aiUsageService.recordCall(tenantId, session.getCallId(), session.getDirection(),
                session.getStartTime(), end, transferred ? "TRANSFERRED" : null);
        // AI 独立处理数按"一通电话"计，只统计未转人工的通话
        if (!transferred) {
            meteringService.onAiHandled(tenantId);
        }
        log.info("会话 {} 结束，时长 {} 秒，{}", sessionId, seconds,
                transferred ? "已转人工" : "AI 全程处理");
        return session;
    }

    /** 标记转人工并计入用量。AI 计费截止到转接时刻 */
    public void markTransferred(Long tenantId, Long sessionId, String reason, String summary) {
        CallSession session = sessionMapper.selectById(sessionId);
        CallSession update = new CallSession();
        update.setId(sessionId);
        update.setStatus("TRANSFERRED");
        update.setTransferReason(reason);
        update.setSummary(summary);
        sessionMapper.updateById(update);
        if (session != null) {
            aiUsageService.recordCall(tenantId, session.getCallId(), session.getDirection(),
                    session.getStartTime(), LocalDateTime.now(), "TRANSFERRED");
        }
        meteringService.onTransfer(tenantId);
    }
}
