package com.chiyu.patient.config;

import com.chiyu.callcontrol.CallControlProvider;
import com.chiyu.callcontrol.MockCallControlProvider;
import com.chiyu.fallback.FallbackGuard;
import com.chiyu.fallback.SimpleFallbackGuard;
import com.chiyu.notify.ConsoleNotifier;
import com.chiyu.notify.Notifier;
import com.chiyu.speech.MockSpeechProvider;
import com.chiyu.speech.SpeechProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 患者端的内核能力装配。
 * <p>
 * 对话引擎与兜底服务都依赖语音/呼叫转移 SPI。患者端只做文字咨询，
 * 不会接听电话，因此这里固定装配空实现：既避免引入云语音凭证，
 * 也保证与管理端的能力边界一致——真实电话能力只在管理端进程里存在。
 */
@Configuration
public class PatientCapabilityConfig {

    @Bean
    public SpeechProvider speechProvider() {
        return new MockSpeechProvider();
    }

    @Bean
    public CallControlProvider callControlProvider() {
        return new MockCallControlProvider();
    }

    @Bean
    public Notifier notifier() {
        return new ConsoleNotifier();
    }

    @Bean
    public FallbackGuard fallbackGuard() {
        return new SimpleFallbackGuard();
    }
}
