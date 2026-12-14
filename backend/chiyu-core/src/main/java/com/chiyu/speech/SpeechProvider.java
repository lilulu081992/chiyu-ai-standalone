package com.chiyu.speech;

/**
 * 语音能力抽象。
 * <p>
 * 存在的意义只有一个：让 ASR/TTS 供应商可以随时替换。调研结论是语音底座已是商品，
 * 换供应商不该动业务代码。{@code healthCheck()} 是 L2 降级的判定依据。
 */
public interface SpeechProvider {

    /** 识别一段音频，返回文本。真实实现对接云厂商流式接口 */
    AsrResult recognize(String audioRef);

    /** 合成语音，返回音频字节。真实实现对接云厂商流式接口 */
    byte[] synthesize(String text, VoiceProfile voice);

    /** 供应商是否可用。用于定时健康检查 */
    boolean healthCheck();

    /** 供应商名称，写入日志便于定位 */
    String name();

    /** 识别结果 */
    record AsrResult(String text, double confidence, long latencyMs) {
    }

    /** 音色配置。中老年客群需要更慢的语速与更清晰的发音 */
    record VoiceProfile(String voiceId, double speed, double volume) {

        /** 面向口腔客群的默认音色：语速略慢，音量偏大 */
        public static VoiceProfile dentalDefault() {
            return new VoiceProfile("dental-female-warm", 0.9, 1.1);
        }
    }
}
