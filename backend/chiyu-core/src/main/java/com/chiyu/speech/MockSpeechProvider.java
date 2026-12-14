package com.chiyu.speech;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 语音能力的空实现（Stub）。
 * <p>
 * 接入真实云厂商前使用：识别返回空文本，合成返回空音频，健康检查恒为可用。
 * 上线前必须替换为真实实现，否则对话引擎收不到任何用户输入。
 */
public class MockSpeechProvider implements SpeechProvider {

    private static final Logger log = LoggerFactory.getLogger(MockSpeechProvider.class);

    @Override
    public AsrResult recognize(String audioRef) {
        return new AsrResult("", 0.0, 0);
    }

    @Override
    public byte[] synthesize(String text, VoiceProfile voice) {
        log.debug("TTS stub, text={} chars", text == null ? 0 : text.length());
        return new byte[0];
    }

    @Override
    public boolean healthCheck() {
        return true;
    }

    @Override
    public String name() {
        return "mock";
    }
}
