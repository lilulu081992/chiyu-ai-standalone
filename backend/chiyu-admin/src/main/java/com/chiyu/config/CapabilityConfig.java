package com.chiyu.config;

import com.chiyu.callcontrol.CallControlProperties;
import com.chiyu.callcontrol.CallControlProvider;
import com.chiyu.callcontrol.HttpCallControlProvider;
import com.chiyu.callcontrol.MockCallControlProvider;
import com.chiyu.fallback.FallbackGuard;
import com.chiyu.fallback.SimpleFallbackGuard;
import com.chiyu.notify.ConsoleNotifier;
import com.chiyu.notify.Notifier;
import com.chiyu.notify.WxMpNotifier;
import com.chiyu.repository.ReportPushLogMapper;
import com.chiyu.repository.TenantMapper;
import com.chiyu.repository.WxMpFollowerMapper;
import com.chiyu.sms.AliyunSmsSender;
import com.chiyu.sms.ConsoleSmsSender;
import com.chiyu.sms.SmsProperties;
import com.chiyu.sms.SmsSender;
import com.chiyu.speech.MockSpeechProvider;
import com.chiyu.speech.SpeechProvider;
import com.chiyu.speech.aliyun.AliyunSpeechProperties;
import com.chiyu.speech.aliyun.AliyunSpeechProvider;
import com.chiyu.speech.aliyun.AliyunTokenService;
import com.chiyu.wxmp.WxMpClient;
import com.chiyu.wxmp.WxMpProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 能力组件的装配点。
 * <p>
 * 四个 SPI 全部以接口注入，替换实现只改这里或改配置：
 * 接阿里云/腾讯云语音时换 {@code speechProvider}；
 * 接运营商线路时把 {@code chiyu.call-control.provider} 改成 {@code http}；
 * 接短信/企微时换 {@code notifier}。
 * <p>
 * 叫转移的实现由配置决定而不是写死：{@code provider=mock} 本地演示（内存状态），
 * {@code provider=http} 接真实网关。配错时宁可启动即失败，
 * 也不要出现"以为在真转、其实只在内存里转"的情况——那意味着患者的电话根本没进来。
 */
@Configuration
public class CapabilityConfig {

    private static final Logger log = LoggerFactory.getLogger(CapabilityConfig.class);

    /**
     * 语音能力按配置装配。{@code provider=aliyun} 但凭证缺失时启动即失败，
     * 避免生产环境出现"以为在接听、其实识别永远返回空"的静默故障。
     */
    @Bean
    public SpeechProvider speechProvider(@Value("${chiyu.speech.provider:mock}") String provider,
                                         AliyunSpeechProperties aliyunProperties,
                                         AliyunTokenService tokenService) {
        if ("aliyun".equalsIgnoreCase(provider)) {
            if (!aliyunProperties.configured()) {
                throw new IllegalStateException(
                        "chiyu.speech.provider=aliyun 但未配置凭证。请设置 "
                                + "CHIYU_ALIYUN_APP_KEY 与 CHIYU_ALIYUN_ACCESS_KEY_ID/_SECRET，"
                                + "或把 provider 改回 mock 用于本地演示");
            }
            log.info("语音能力使用阿里云智能语音交互，appKey={}，采样率 {}Hz",
                    aliyunProperties.getAppKey(), aliyunProperties.getSampleRate());
            return new AliyunSpeechProvider(aliyunProperties, tokenService);
        }
        log.warn("语音能力使用 mock 实现（识别为空、合成无声），生产环境必须改为 aliyun 并配置凭证");
        return new MockSpeechProvider();
    }

    @Bean
    public CallControlProvider callControlProvider(CallControlProperties props, TenantMapper tenantMapper) {
        if ("http".equalsIgnoreCase(props.getProvider())) {
            if (!props.configured()) {
                throw new IllegalStateException(
                        "chiyu.call-control.provider=http 但 base-url 为空。"
                                + "请配置网关地址，或把 provider 改回 mock 用于本地演示");
            }
            log.info("呼叫转移使用 HTTP 网关：{}", props.getBaseUrl());
            return new HttpCallControlProvider(props, tenantMapper);
        }
        log.warn("呼叫转移使用 mock 实现（内存状态），生产环境必须改为 http 并接真实网关");
        return new MockCallControlProvider();
    }

    /**
     * 通知通道。
     * <p>
     * {@code chiyu.wx-mp.enabled=false} 时与改造前完全一致（只写日志）；
     * 打开后日报走公众号，预约通知与告警仍然交给日志实现，
     * 避免公众号配置出问题时把预约通知一起带下去。
     */
    @Bean
    public Notifier notifier(WxMpProperties wxMpProperties,
                             WxMpClient wxMpClient,
                             WxMpFollowerMapper wxMpFollowerMapper,
                             ReportPushLogMapper reportPushLogMapper) {
        Notifier console = new ConsoleNotifier();
        if (!wxMpProperties.isEnabled()) {
            log.warn("日报未接入公众号（chiyu.wx-mp.enabled=false），只写服务端日志");
            return console;
        }
        if (!wxMpProperties.configured()) {
            log.warn("chiyu.wx-mp.enabled=true 但未配置 app-id/app-secret："
                    + "日报仍只写日志，负责人收不到任何微信消息");
        }
        log.info("日报通道已切换到公众号，appId={}，主动推送={}",
                wxMpProperties.getAppId(), wxMpProperties.isPushEnabled());
        return new WxMpNotifier(console, wxMpProperties, wxMpClient,
                wxMpFollowerMapper, reportPushLogMapper);
    }

    @Bean
    public WxMpClient wxMpClient(WxMpProperties props) {
        return new WxMpClient(props);
    }

    /**
     * 短信通道：找回密码验证码、开通账号、重置密码都走这里。
     * {@code provider=aliyun} 但 AccessKey/签名/验证码模板缺失时启动即失败，
     * 避免生产环境"提示已发送、客户实际收不到"。
     */
    @Bean
    public SmsSender smsSender(SmsProperties props) {
        if ("aliyun".equalsIgnoreCase(props.getProvider())) {
            if (!props.realSendReady()) {
                throw new IllegalStateException(
                        "chiyu.sms.provider=aliyun 但短信配置不完整。请设置 "
                                + "CHIYU_ALIYUN_ACCESS_KEY_ID/_SECRET、CHIYU_SMS_SIGN_NAME、"
                                + "CHIYU_SMS_TPL_VERIFY_CODE，或把 provider 改回 console 用于本地演示");
            }
            if (!props.credentialSendReady()) {
                log.warn("短信未配置开通账号/重置密码模板：这两类改为在界面上一次性显示密码，不发送短信");
            }
            log.info("短信使用阿里云短信服务，签名={}", props.getSignName());
            return new AliyunSmsSender(props);
        }
        log.warn("短信使用 console 实现（只写日志，不真正发送），生产环境必须改为 aliyun 并配置凭证");
        return new ConsoleSmsSender();
    }

    @Bean
    public FallbackGuard fallbackGuard() {
        return new SimpleFallbackGuard();
    }
}
