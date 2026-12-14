package com.chiyu.speech;

import java.util.function.Consumer;

/**
 * 流式语音能力。
 * <p>
 * 电话场景不能用 {@link SpeechProvider#recognize(String)} 那种"一段录音换一段文本"的模式：
 * 患者是一边说一边被识别的，说完一句就要立刻应答。所以单独定义这一组接口，
 * 由音频接入层（{@code com.chiyu.media}）按通调用。
 * <p>
 * 不放进 {@link SpeechProvider} 的原因是 mock 实现无法提供流式能力，
 * 而音频接入层必须在没有流式实现时也能降级为"只处理文本指令"，不能在启动期就失败。
 */
public interface StreamingSpeechProvider {

    /**
     * 建立一路实时识别。
     *
     * @param listener 识别事件回调，可能来自网络线程，调用方需自行保证线程安全
     */
    AsrStream openAsr(Consumer<AsrEvent> listener);

    /** 识别事件类型 */
    enum Type {
        /** 识别已就绪，可以送音频 */
        STARTED,
        /** 中间结果，用于界面实时显示 */
        PARTIAL,
        /** 一句话识别完成，可据此生成应答 */
        FINAL,
        /** 识别链路故障 */
        ERROR
    }

    /** 识别事件 */
    record AsrEvent(Type type, String text) {

        public static AsrEvent started() {
            return new AsrEvent(Type.STARTED, "");
        }

        public static AsrEvent partial(String text) {
            return new AsrEvent(Type.PARTIAL, text);
        }

        public static AsrEvent fin(String text) {
            return new AsrEvent(Type.FINAL, text);
        }

        public static AsrEvent error(String message) {
            return new AsrEvent(Type.ERROR, message);
        }
    }

    /**
     * 一路识别流。实现必须容忍乱序调用：
     * 建连尚未完成时送进来的音频应缓存，就绪后按序补发。
     */
    interface AsrStream {

        /** 送入 PCM 16bit 小端单声道音频 */
        void feed(byte[] pcm16le);

        /** 通知识别服务"不会再有音频了"，等待最后一句结果 */
        void finish();

        /** 立即释放连接，不再关心结果 */
        void close();
    }
}
