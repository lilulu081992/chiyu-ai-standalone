package com.chiyu.speech.aliyun;

import com.chiyu.speech.SpeechProvider;
import com.chiyu.speech.StreamingSpeechProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.function.Consumer;

/**
 * 阿里云智能语音交互实现：一句话识别、语音合成、实时识别。
 * <p>
 * 一句话识别（{@link #recognize}）只用于离线补录与排障；真实电话走
 * {@link #openAsr} 的流式识别，一字一句地出结果。
 */
public class AliyunSpeechProvider implements SpeechProvider, StreamingSpeechProvider {

    private static final Logger log = LoggerFactory.getLogger(AliyunSpeechProvider.class);

    private final AliyunSpeechProperties props;
    private final AliyunTokenService tokenService;
    private final AliyunTtsClient ttsClient;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    public AliyunSpeechProvider(AliyunSpeechProperties props, AliyunTokenService tokenService) {
        this.props = props;
        this.tokenService = tokenService;
        this.ttsClient = new AliyunTtsClient(props, tokenService);
    }

    @Override
    public AsrResult recognize(String audioRef) {
        if (audioRef == null || audioRef.isBlank()) {
            throw new IllegalArgumentException("音频地址不能为空");
        }
        long began = System.currentTimeMillis();
        byte[] audio = readAudio(audioRef);
        try {
            String url = "https://" + props.getEndpoint() + "/stream/v1/asr?appkey="
                    + props.getAppKey() + "&format=pcm&sample_rate=" + props.getSampleRate();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/octet-stream")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(audio))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode node = mapper.readTree(response.body());
            int status = node.path("status").asInt(-1);
            if (status != 20000000) {
                throw new IllegalStateException("阿里云识别失败：status=" + status
                        + "，" + node.path("message").asText(""));
            }
            return new AsrResult(node.path("result").asText(""), 1.0,
                    System.currentTimeMillis() - began);
        } catch (IllegalStateException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("语音识别被中断", e);
        } catch (Exception e) {
            throw new IllegalStateException("语音识别异常：" + e.getMessage(), e);
        }
    }

    @Override
    public byte[] synthesize(String text, VoiceProfile voice) {
        return ttsClient.synthesize(text, voice);
    }

    @Override
    public boolean healthCheck() {
        try {
            return tokenService.token() != null;
        } catch (RuntimeException e) {
            log.warn("阿里云语音健康检查失败：{}", e.getMessage());
            return false;
        }
    }

    @Override
    public String name() {
        return "aliyun";
    }

    @Override
    public AsrStream openAsr(Consumer<AsrEvent> listener) {
        return new AliyunAsrStream(props, tokenService.token(), props.getSampleRate(), listener);
    }

    private byte[] readAudio(String audioRef) {
        try {
            if (audioRef.startsWith("http://") || audioRef.startsWith("https://")) {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(audioRef))
                        .timeout(Duration.ofSeconds(10))
                        .GET()
                        .build();
                return http.send(request, HttpResponse.BodyHandlers.ofByteArray()).body();
            }
            return Files.readAllBytes(Path.of(audioRef));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("读取音频被中断", e);
        } catch (Exception e) {
            throw new IllegalStateException("读取音频失败：" + e.getMessage(), e);
        }
    }
}
