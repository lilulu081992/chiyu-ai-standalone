package com.chiyu.speech.aliyun;

import com.chiyu.speech.SpeechProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 阿里云语音合成（REST 流式接口）。
 * <p>
 * 之所以用 REST 而不是 WebSocket：电话应答是一句一句的，句子平均不到 2 秒，
 * REST 一次请求返回整句 PCM 已经够快，不必为合成再维护一条长连接。
 * <p>
 * 重点：返回 {@code pcm} 格式（16bit 小端单声道），可以直接塞进电话线路；
 * 不要返回 mp3，否则还要在服务端转码。
 */
public class AliyunTtsClient {

    private static final Logger log = LoggerFactory.getLogger(AliyunTtsClient.class);

    private final AliyunSpeechProperties props;
    private final AliyunTokenService tokenService;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    public AliyunTtsClient(AliyunSpeechProperties props, AliyunTokenService tokenService) {
        this.props = props;
        this.tokenService = tokenService;
    }

    public byte[] synthesize(String text, SpeechProvider.VoiceProfile voice) {
        if (text == null || text.isBlank()) {
            return new byte[0];
        }
        ObjectNode body = mapper.createObjectNode();
        body.put("appkey", props.getAppKey());
        body.put("token", tokenService.token());
        body.put("text", text);
        body.put("format", "pcm");
        body.put("sample_rate", props.getSampleRate());
        body.put("voice", voice == null || voice.voiceId() == null
                ? props.getTtsVoice() : voice.voiceId());
        body.put("volume", clamp((int) Math.round(50 + (volumeOf(voice) - 1.0) * 100), 0, 100));
        body.put("speech_rate", clamp((int) Math.round((speedOf(voice) - 1.0) * 500), -500, 500));
        body.put("pitch_rate", 0);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://" + props.getEndpoint() + "/stream/v1/tts"))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            byte[] payload = response.body() == null ? new byte[0] : response.body();

            String contentType = response.headers().firstValue("Content-Type").orElse("");
            if (response.statusCode() == 200 && contentType.startsWith("audio")) {
                return payload;
            }
            throw new IllegalStateException("阿里云 TTS 失败：" + describeError(response.statusCode(), payload));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("语音合成被中断", e);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("语音合成异常：" + e.getMessage(), e);
        }
    }

    private String describeError(int httpStatus, byte[] payload) {
        try {
            JsonNode node = mapper.readTree(payload);
            String message = node.path("Message").asText(node.path("message").asText(""));
            int status = node.path("Status").asInt(node.path("status").asInt(0));
            if (!message.isBlank()) {
                return "HTTP " + httpStatus + "，业务码 " + status + "，" + message;
            }
        } catch (Exception ignored) {
            // 返回体不是 JSON 时只报 HTTP 状态，避免把二进制内容写进日志
        }
        return "HTTP " + httpStatus + "，响应不是音频";
    }

    private static double speedOf(SpeechProvider.VoiceProfile voice) {
        return voice == null ? 1.0 : voice.speed();
    }

    private static double volumeOf(SpeechProvider.VoiceProfile voice) {
        return voice == null ? 1.0 : voice.volume();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
