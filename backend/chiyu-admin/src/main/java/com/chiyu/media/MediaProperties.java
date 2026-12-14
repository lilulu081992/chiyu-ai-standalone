package com.chiyu.media;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 音频接入配置。
 * <p>
 * {@code allowAnonymous} 只在本地与自动化测试打开；生产必须要求网关携带
 * {@code gateway-token}，否则任何知道地址的人都能伪造来电、消耗语音额度。
 */
@Component
@ConfigurationProperties(prefix = "chiyu.media")
public class MediaProperties {

    private static final Logger log = LoggerFactory.getLogger(MediaProperties.class);

    /** 网关共享密钥，随连接以 ?token= 传入 */
    private String gatewayToken = "";

    /** 是否允许不校验 token。仅本地演示与测试使用 */
    private boolean allowAnonymous = false;

    /** 采样率，必须与网关推送的音频、阿里云侧配置一致 */
    private int sampleRate = 8000;

    @PostConstruct
    void warnIfUnsecured() {
        if (!allowAnonymous && (gatewayToken == null || gatewayToken.isBlank())) {
            log.error("音频接入未配置 chiyu.media.gateway-token，所有 /ws/media 连接都会被拒绝。"
                    + "请在环境变量 CHIYU_MEDIA_GATEWAY_TOKEN 中设置共享密钥");
        }
    }

    public String getGatewayToken() {
        return gatewayToken;
    }

    public void setGatewayToken(String gatewayToken) {
        this.gatewayToken = gatewayToken;
    }

    public boolean isAllowAnonymous() {
        return allowAnonymous;
    }

    public void setAllowAnonymous(boolean allowAnonymous) {
        this.allowAnonymous = allowAnonymous;
    }

    public int getSampleRate() {
        return sampleRate;
    }

    public void setSampleRate(int sampleRate) {
        this.sampleRate = sampleRate;
    }
}
