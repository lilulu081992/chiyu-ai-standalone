package com.chiyu.media;

import com.chiyu.call.CallSessionService;
import com.chiyu.callcontrol.CallControlProvider;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.dialogue.DialogueEngine;
import com.chiyu.dialogue.DialogueReply;
import com.chiyu.domain.CallSession;
import com.chiyu.merchant.ServiceGuard;
import com.chiyu.speech.SpeechProvider;
import com.chiyu.speech.StreamingSpeechProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 语音网关接入端点：一通电话 = 一条 WebSocket 连接。
 *
 * <h3>连接</h3>
 * <pre>
 * ws://host/ws/media?tenantId=1001&amp;token=网关密钥&amp;caller=13800138000
 * </pre>
 *
 * <h3>上行（网关 → 后端）</h3>
 * <ul>
 *   <li>二进制帧：PCM 16bit 小端单声道，采样率与 {@code chiyu.media.sample-rate} 一致</li>
 *   <li>文本帧 {@code {"type":"text","text":"洗牙多少钱"}}：调试或网关只做转写时使用</li>
 *   <li>文本帧 {@code {"type":"hangup"}}：挂机</li>
 *   <li>文本帧 {@code {"type":"ping"}}：心跳</li>
 * </ul>
 *
 * <h3>下行（后端 → 网关）</h3>
 * <ul>
 *   <li>{@code {"type":"ready","sessionId":123,"reply":"开场白"}}</li>
 *   <li>{@code {"type":"partial"|"final","text":"..."}} 识别结果</li>
 *   <li>{@code {"type":"reply","text":"...","intent":"PRICE","needTransfer":false}}</li>
 *   <li>{@code {"type":"tts_start","bytes":32000}} → 若干二进制音频帧 → {@code {"type":"tts_end"}}</li>
 *   <li>{@code {"type":"error"|"asr_error"|"tts_error","message":"..."}}</li>
 *   <li>{@code {"type":"hangup","sessionId":123}}</li>
 * </ul>
 *
 * <p>
 * 播放 TTS 期间会丢弃上行音频（电话线路没有回声消除时，否则 AI 会听自己说话）。
 */
@Component
public class MediaWebSocketHandler extends AbstractWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(MediaWebSocketHandler.class);
    private static final int SEND_TIME_LIMIT_MS = 10_000;
    private static final int SEND_BUFFER_LIMIT = 1024 * 1024;

    private final MediaProperties mediaProperties;
    private final SpeechProvider speechProvider;
    private final CallSessionService callSessionService;
    private final DialogueEngine dialogueEngine;
    private final CallControlProvider callControl;
    private final ServiceGuard serviceGuard;
    private final ObjectMapper mapper = new ObjectMapper();
    private final Map<String, CallState> states = new ConcurrentHashMap<>();

    public MediaWebSocketHandler(MediaProperties mediaProperties,
                                 SpeechProvider speechProvider,
                                 CallSessionService callSessionService,
                                 DialogueEngine dialogueEngine,
                                 CallControlProvider callControl,
                                 ServiceGuard serviceGuard) {
        this.mediaProperties = mediaProperties;
        this.speechProvider = speechProvider;
        this.callSessionService = callSessionService;
        this.dialogueEngine = dialogueEngine;
        this.callControl = callControl;
        this.serviceGuard = serviceGuard;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Map<String, String> query = parseQuery(session.getUri());
        Long tenantId = parseTenant(query.get("tenantId"));
        if (tenantId == null) {
            reject(session, "缺少或非法的 tenantId 参数");
            return;
        }
        if (!authorized(query.get("token"))) {
            log.warn("拒绝未授权媒体连接，tenantId={}", tenantId);
            reject(session, "网关鉴权失败");
            return;
        }

        WebSocketSession decorated = new ConcurrentWebSocketSessionDecorator(
                session, SEND_TIME_LIMIT_MS, SEND_BUFFER_LIMIT);

        CallSession callSession;
        DialogueReply welcome;
        TenantContext.set(tenantId);
        try {
            serviceGuard.assertCallAvailable(tenantId);
            callSession = callSessionService.open(tenantId, query.get("caller"), 1);
            welcome = dialogueEngine.welcome(callSession);
        } catch (BizException e) {
            reject(decorated, e.getMessage());
            return;
        } catch (Exception e) {
            log.error("建立媒体会话失败，tenantId={}", tenantId, e);
            reject(decorated, "建立通话会话失败");
            return;
        } finally {
            TenantContext.clear();
        }

        CallState state = new CallState(decorated, tenantId, callSession.getId());
        states.put(session.getId(), state);
        log.info("媒体连接建立：会话 {}，门店 {}，语音实现 {}",
                callSession.getId(), tenantId, speechProvider.name());

        ObjectNode ready = node("ready");
        ready.put("sessionId", callSession.getId());
        ready.put("reply", welcome.reply());
        ready.put("sampleRate", mediaProperties.getSampleRate());
        ready.put("speechProvider", speechProvider.name());
        sendJson(state, ready);

        if (speechProvider instanceof StreamingSpeechProvider streaming) {
            try {
                state.asr = streaming.openAsr(event -> onAsrEvent(state, event));
            } catch (RuntimeException e) {
                log.warn("会话 {} 无法建立实时识别：{}", callSession.getId(), e.getMessage());
                sendJson(state, node("asr_error").put("message", "实时识别不可用，请改发文本指令"));
            }
        }

        submit(state, () -> speak(state, welcome.reply()));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        CallState state = states.get(session.getId());
        if (state == null) {
            return;
        }
        JsonNode node;
        try {
            node = mapper.readTree(message.getPayload());
        } catch (Exception e) {
            sendJson(state, node("error").put("message", "无法解析指令，需为 JSON"));
            return;
        }
        String type = node.path("type").asText("");
        switch (type) {
            case "text" -> {
                String text = node.path("text").asText("");
                if (text.isBlank()) {
                    sendJson(state, node("error").put("message", "text 不能为空"));
                } else {
                    onUserText(state, text);
                }
            }
            case "hangup" -> endCall(state, "网关挂机");
            case "ping" -> sendJson(state, node("pong"));
            default -> sendJson(state, node("error").put("message", "未知指令类型：" + type));
        }
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        CallState state = states.get(session.getId());
        if (state == null || state.asr == null) {
            return;
        }
        // 播放 TTS 时丢弃上行音频，避免把 AI 自己的声音识别成患者发言
        if (state.ttsPlaying.get()) {
            return;
        }
        byte[] pcm = new byte[message.getPayloadLength()];
        message.getPayload().get(pcm);
        state.asr.feed(pcm);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        CallState state = states.remove(session.getId());
        if (state == null) {
            return;
        }
        if (state.ended.compareAndSet(false, true)) {
            TenantContext.set(state.tenantId);
            try {
                callSessionService.end(state.sessionId);
            } catch (Exception e) {
                log.warn("连接关闭后结算会话 {} 失败：{}", state.sessionId, e.getMessage());
            } finally {
                TenantContext.clear();
            }
        }
        release(state);
        log.info("媒体连接关闭：会话 {}，状态 {}", state.sessionId, status.getCode());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        CallState state = states.get(session.getId());
        log.warn("媒体连接异常：{}", exception.getMessage());
        if (state != null) {
            endCall(state, "传输异常");
        }
    }

    // ------------------------------------------------------------------ 对话

    private void onAsrEvent(CallState state, StreamingSpeechProvider.AsrEvent event) {
        if (state.ended.get()) {
            return;
        }
        switch (event.type()) {
            case STARTED -> sendJson(state, node("asr_ready"));
            case PARTIAL -> sendJson(state, node("partial").put("text", event.text()));
            case FINAL -> {
                String text = event.text() == null ? "" : event.text().trim();
                if (!text.isEmpty()) {
                    sendJson(state, node("final").put("text", text));
                    onUserText(state, text);
                }
            }
            case ERROR -> sendJson(state, node("asr_error").put("message", event.text()));
        }
    }

    private void onUserText(CallState state, String text) {
        submit(state, () -> {
            if (state.ended.get()) {
                return;
            }
            TenantContext.set(state.tenantId);
            try {
                DialogueReply reply = dialogueEngine.handle(state.sessionId, text);
                ObjectNode event = node("reply");
                event.put("text", reply.reply());
                event.put("intent", reply.intent() == null ? "" : reply.intent().name());
                event.put("state", reply.state() == null ? "" : reply.state().name());
                event.put("needTransfer", reply.needTransfer());
                if (reply.appointmentId() != null) {
                    event.put("appointmentId", reply.appointmentId());
                }
                sendJson(state, event);

                if (reply.needTransfer() && state.transferred.compareAndSet(false, true)) {
                    CallControlProvider.TransferResult result =
                            callControl.transferToHuman(state.sessionId, "患者原话：" + text);
                    callSessionService.markTransferred(state.tenantId, state.sessionId,
                            "对话判定需转人工", "患者原话：" + text);
                    log.info("会话 {} 转人工：{}", state.sessionId, result.message());
                }
                speak(state, reply.reply());
            } catch (BizException e) {
                sendJson(state, node("error").put("message", e.getMessage()));
            } catch (Exception e) {
                log.error("会话 {} 处理失败", state.sessionId, e);
                sendJson(state, node("error").put("message", "对话服务异常，请稍后再试"));
            } finally {
                TenantContext.clear();
            }
        });
    }

    private void speak(CallState state, String text) {
        if (text == null || text.isBlank() || state.ended.get()) {
            return;
        }
        state.ttsPlaying.set(true);
        try {
            byte[] audio = speechProvider.synthesize(text, SpeechProvider.VoiceProfile.dentalDefault());
            ObjectNode start = node("tts_start");
            start.put("text", text);
            start.put("bytes", audio == null ? 0 : audio.length);
            sendJson(state, start);

            if (audio != null && audio.length > 0) {
                int chunk = Math.max(320, mediaProperties.getSampleRate() * 2 / 10);
                for (int offset = 0; offset < audio.length; offset += chunk) {
                    int length = Math.min(chunk, audio.length - offset);
                    state.ws.sendMessage(new BinaryMessage(ByteBuffer.wrap(audio, offset, length)));
                }
            }
            sendJson(state, node("tts_end"));
        } catch (Exception e) {
            log.error("会话 {} 语音合成失败", state.sessionId, e);
            sendJson(state, node("tts_error").put("message", "语音合成失败"));
        } finally {
            state.ttsPlaying.set(false);
        }
    }

    // ------------------------------------------------------------------ 生命周期

    private void endCall(CallState state, String reason) {
        if (!state.ended.compareAndSet(false, true)) {
            return;
        }
        TenantContext.set(state.tenantId);
        try {
            callSessionService.end(state.sessionId);
        } catch (Exception e) {
            log.warn("挂机结算会话 {} 失败：{}", state.sessionId, e.getMessage());
        } finally {
            TenantContext.clear();
        }
        sendJson(state, node("hangup").put("sessionId", state.sessionId).put("reason", reason));
        release(state);
        states.remove(state.ws.getId());
    }

    private void release(CallState state) {
        if (state.asr != null) {
            try {
                state.asr.close();
            } catch (RuntimeException e) {
                log.debug("关闭识别流失败：{}", e.getMessage());
            }
            state.asr = null;
        }
        state.worker.shutdownNow();
        try {
            if (state.ws.isOpen()) {
                state.ws.close();
            }
        } catch (IOException e) {
            log.debug("关闭连接失败：{}", e.getMessage());
        }
    }

    private void submit(CallState state, Runnable task) {
        try {
            state.worker.submit(task);
        } catch (RejectedExecutionException e) {
            log.debug("会话 {} 已结束，忽略任务", state.sessionId);
        }
    }

    // ------------------------------------------------------------------ 工具

    private boolean authorized(String token) {
        String expected = mediaProperties.getGatewayToken();
        if (expected == null || expected.isBlank()) {
            return mediaProperties.isAllowAnonymous();
        }
        return token != null && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8));
    }

    private Long parseTenant(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Map<String, String> parseQuery(URI uri) {
        Map<String, String> result = new HashMap<>();
        if (uri == null || uri.getRawQuery() == null) {
            return result;
        }
        for (String pair : uri.getRawQuery().split("&")) {
            if (pair.isBlank()) {
                continue;
            }
            int index = pair.indexOf('=');
            if (index < 0) {
                result.put(decode(pair), "");
            } else {
                result.put(decode(pair.substring(0, index)), decode(pair.substring(index + 1)));
            }
        }
        return result;
    }

    private String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private ObjectNode node(String type) {
        return mapper.createObjectNode().put("type", type);
    }

    private void sendJson(CallState state, ObjectNode node) {
        sendJson(state.ws, node);
    }

    private void sendJson(WebSocketSession session, ObjectNode node) {
        try {
            if (session.isOpen()) {
                session.sendMessage(new TextMessage(node.toString()));
            }
        } catch (Exception e) {
            log.debug("发送消息失败：{}", e.getMessage());
        }
    }

    private void reject(WebSocketSession session, String message) {
        ObjectNode node = node("error");
        node.put("message", message);
        sendJson(session, node);
        try {
            session.close(CloseStatus.POLICY_VIOLATION);
        } catch (IOException e) {
            log.debug("关闭被拒绝的连接失败：{}", e.getMessage());
        }
    }

    /** 一条通话连接的全部状态 */
    private static final class CallState {

        final WebSocketSession ws;
        final Long tenantId;
        final Long sessionId;
        final ExecutorService worker;
        final AtomicBoolean ttsPlaying = new AtomicBoolean(false);
        final AtomicBoolean ended = new AtomicBoolean(false);
        final AtomicBoolean transferred = new AtomicBoolean(false);
        volatile StreamingSpeechProvider.AsrStream asr;

        CallState(WebSocketSession ws, Long tenantId, Long sessionId) {
            this.ws = ws;
            this.tenantId = tenantId;
            this.sessionId = sessionId;
            this.worker = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "media-call-" + sessionId);
                thread.setDaemon(true);
                return thread;
            });
        }
    }
}
