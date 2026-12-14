package com.chiyu;

import com.chiyu.callcontrol.CallControlProvider;
import com.chiyu.callcontrol.MockCallControlProvider;
import com.chiyu.fallback.FallbackGuard;
import com.chiyu.fallback.SimpleFallbackGuard;
import com.chiyu.notify.ConsoleNotifier;
import com.chiyu.notify.Notifier;
import com.chiyu.speech.MockSpeechProvider;
import com.chiyu.speech.SpeechProvider;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;

/**
 * 共享内核模块的测试启动类。
 * <p>
 * core 不是可独立部署的应用（没有 main），但对话引擎、知识库等测试需要
 * 一个 Spring 上下文。这里只装配内核需要的 SPI 空实现，不引入任何 web 能力。
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@ComponentScan("com.chiyu")
@MapperScan("com.chiyu.repository")
public class CoreTestApplication {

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
