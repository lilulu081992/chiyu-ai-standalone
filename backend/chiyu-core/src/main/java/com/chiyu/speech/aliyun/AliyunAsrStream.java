package com.chiyu.speech.aliyun;

import com.chiyu.speech.StreamingSpeechProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 阿里云实时语音识别的一条长连接。
 * <p>
 * 一通电话对应一个实例：建连后发 {@code StartTranscription}，随后持续送 PCM 音频帧，
 * 服务端按句返回 {@code SentenceEnd}。收到整句就交给对话引擎，不必等挂机。
 * <p>
 * 三个必须处理对的工程点：
 * <ol>
 *   <li><b>建连期间不丢音频</b>：识别服务握手有几百毫秒，这期间的音频先缓存，
 *       就绪后补发，否则患者第一句"你好"会被吃掉；</li>
 *   <li><b>按 100ms 切帧</b>：阿里云建议每帧 100ms，直接按网关的任意包长发送会增加开销；</li>
 *   <li><b>错误要上报</b>：连接失败或任务失败必须回调 ERROR，让接入层决定降级，
 *       不能静默变成"患者说话没人理"。</li>
 * </ol>
 */
public class AliyunAsrStream implements StreamingSpeechProvider.AsrStream {

    private static final Logger log = LoggerFactory.getLogger(AliyunAsrStream.class);
    private static final String NAMESPACE = "SpeechTranscriber";
    /** 建连前最多缓存 5 秒音频，再多就丢弃并告警，避免内存被无上限占用 */
    private static final int MAX_PENDING_BYTES_PER_SECOND = 2;

    private final AliyunSpeechProperties props;
    private final String token;
    private final int sampleRate;
    private final int chunkBytes;
    private final Consumer<StreamingSpeechProvider.AsrEvent> listener;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    private final Object ioLock = new Object();
    private final ByteArrayOutputStream pending = new ByteArrayOutputStream();
    private final ByteArrayOutputStream frameBuffer = new ByteArrayOutputStream();
    private final StringBuilder incoming = new StringBuilder();
    private final AtomicBoolean started = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicBoolean failed = new AtomicBoolean(false);

    private volatile WebSocket socket;

    public AliyunAsrStream(AliyunSpeechProperties props, String token, int sampleRate,
                           Consumer<StreamingSpeechProvider.AsrEvent> listener) {
        this.props = props;
        this.token = token;
        this.sampleRate = sampleRate;
        // 16bit 单声道，100ms 的字节数
        this.chunkBytes = Math.max(320, sampleRate * 2 / 10);
        this.listener = listener;
        connect();
    }

    @Override
    public void feed(byte[] pcm16le) {
        if (pcm16le == null || pcm16le.length == 0 || closed.get()) {
            return;
        }
        if (!started.get()) {
            synchronized (ioLock) {
                if (pending.size() + pcm16le.length > sampleRate * MAX_PENDING_BYTES_PER_SECOND * 5) {
                    log.warn("ASR 建连过慢，缓存超过 5 秒，丢弃后续音频");
                    return;
                }
                pending.write(pcm16le, 0, pcm16le.length);
            }
            return;
        }
        sendChunked(pcm16le);
    }

    @Override
    public void finish() {
        WebSocket ws = socket;
        if (ws == null) {
            return;
        }
        try {
            synchronized (ioLock) {
                if (frameBuffer.size() > 0) {
                    ws.sendBinary(ByteBuffer.wrap(frameBuffer.toByteArray()), true);
                    frameBuffer.reset();
                }
            }
            ws.sendText(stopMessage(), true);
        } catch (RuntimeException e) {
            log.warn("发送结束识别指令失败：{}", e.getMessage());
        }
    }

    @Override
    public void close() {
        closed.set(true);
        WebSocket ws = socket;
        if (ws != null) {
            try {
                ws.abort();
            } catch (RuntimeException ignored) {
                // 已经断开
            }
        }
    }

    // ------------------------------------------------------------------ 内部

    private void connect() {
        try {
            URI uri = URI.create("wss://" + props.getEndpoint() + "/ws/v1?token="
                    + URLEncoder.encode(token, StandardCharsets.UTF_8));
            http.newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .buildAsync(uri, new Listener())
                    .whenComplete((ws, error) -> {
                        if (error != null) {
                            fail("连接语音识别失败：" + rootMessage(error));
                            return;
                        }
                        socket = ws;
                        ws.sendText(startMessage(), true);
                        markStarted();
                    });
        } catch (RuntimeException e) {
            fail("连接语音识别异常：" + e.getMessage());
        }
    }

    private void markStarted() {
        byte[] buffered;
        synchronized (ioLock) {
            buffered = pending.toByteArray();
            pending.reset();
            started.set(true);
        }
        if (buffered.length > 0) {
            sendChunked(buffered);
        }
        listener.accept(StreamingSpeechProvider.AsrEvent.started());
    }

    private void sendChunked(byte[] data) {
        WebSocket ws = socket;
        if (ws == null || closed.get()) {
            return;
        }
        synchronized (ioLock) {
            frameBuffer.write(data, 0, data.length);
            byte[] buffered = frameBuffer.toByteArray();
            int offset = 0;
            while (buffered.length - offset >= chunkBytes) {
                ws.sendBinary(ByteBuffer.wrap(buffered, offset, chunkBytes), true);
                offset += chunkBytes;
            }
            frameBuffer.reset();
            if (offset < buffered.length) {
                frameBuffer.write(buffered, offset, buffered.length - offset);
            }
        }
    }

    private String startMessage() {
        ObjectNode root = mapper.createObjectNode();
        ObjectNode header = root.putObject("header");
        header.put("appkey", props.getAppKey());
        header.put("message_id", UUID.randomUUID().toString());
        header.put("task", "transcription");
        header.put("namespace", NAMESPACE);
        header.put("name", "StartTranscription");
        ObjectNode payload = root.putObject("payload");
        payload.put("format", "pcm");
        payload.put("sample_rate", sampleRate);
        payload.put("enable_intermediate_result", true);
        payload.put("enable_punctuation_prediction", true);
        payload.put("enable_inverse_text_normalization", true);
        return root.toString();
    }

    private String stopMessage() {
        ObjectNode root = mapper.createObjectNode();
        ObjectNode header = root.putObject("header");
        header.put("appkey", props.getAppKey());
        header.put("message_id", UUID.randomUUID().toString());
        header.put("task", "transcription");
        header.put("namespace", NAMESPACE);
        header.put("name", "StopTranscription");
        root.putObject("payload");
        return root.toString();
    }

    private void handleMessage(String raw) {
        try {
            JsonNode node = mapper.readTree(raw);
            String name = node.path("header").path("name").asText("");
            JsonNode payload = node.path("payload");
            switch (name) {
                case "TranscriptionStarted" -> listener.accept(StreamingSpeechProvider.AsrEvent.started());
                case "TranscriptionResultChanged" -> {
                    String text = payload.path("result").asText("");
                    if (!text.isBlank()) {
                        listener.accept(StreamingSpeechProvider.AsrEvent.partial(text));
                    }
                }
                case "SentenceEnd" -> {
                    String text = payload.path("result").asText("");
                    if (!text.isBlank()) {
                        listener.accept(StreamingSpeechProvider.AsrEvent.fin(text));
                    }
                }
                case "TranscriptionCompleted" -> log.debug("语音识别已完成");
                case "TaskFailed", "TranscriptionFailed" -> fail("语音识别任务失败："
                        + node.path("header").path("status_message").asText("未知原因"));
                default -> log.trace("忽略识别消息：{}", name);
            }
        } catch (Exception e) {
            log.warn("解析识别结果失败：{}", e.getMessage());
        }
    }

    private void fail(String message) {
        if (!failed.compareAndSet(false, true)) {
            return;
        }
        log.warn(message);
        listener.accept(StreamingSpeechProvider.AsrEvent.error(message));
        close();
    }

    private static String rootMessage(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }

    private final class Listener implements WebSocket.Listener {

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            incoming.append(data);
            if (last) {
                String message = incoming.toString();
                incoming.setLength(0);
                handleMessage(message);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            fail("语音识别连接异常：" + rootMessage(error));
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            if (!closed.get() && !failed.get() && statusCode != 1000) {
                log.warn("语音识别连接被关闭，状态码 {}，原因 {}", statusCode, reason);
            }
            return null;
        }
    }
}
