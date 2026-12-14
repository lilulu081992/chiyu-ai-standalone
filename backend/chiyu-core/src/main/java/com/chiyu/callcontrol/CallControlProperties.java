package com.chiyu.callcontrol;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 呼叫转移接入配置。
 * <p>
 * 国内实际接入方式通常是运营商或语音网关提供一个 HTTP 接口来配"遇忙/无应答转移"，
 * 而不是让应用直接操作 SIP。所以这里按"网关 HTTP 接口"建模：
 * 应用只管下指令与核对状态，具体怎么落转移由网关实现。
 * <p>
 * {@code provider=mock} 用于本地演示（内存状态），{@code provider=http} 接真实网关。
 */
@Component
@ConfigurationProperties(prefix = "chiyu.call-control")
public class CallControlProperties {

    /** mock / http */
    private String provider = "mock";

    /** 网关基础地址，如 https://gw.example.com/call */
    private String baseUrl = "";

    /** 网关分配的接入凭证 */
    private String appId = "";
    private String appSecret = "";

    private int connectTimeoutMs = 3000;
    private int readTimeoutMs = 5000;

    /** 下发失败重试次数（含首次），转移这类操作重试一次通常就够 */
    private int maxAttempts = 2;

    /** 关闭转移时的兜底：即使查不到门店号码，也尝试按租户 ID 下发 */
    private boolean allowDisableWithoutNumber = true;

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getAppId() {
        return appId;
    }

    public void setAppId(String appId) {
        this.appId = appId;
    }

    public String getAppSecret() {
        return appSecret;
    }

    public void setAppSecret(String appSecret) {
        this.appSecret = appSecret;
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(int connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public int getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public void setReadTimeoutMs(int readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(int maxAttempts) {
        this.maxAttempts = Math.max(1, maxAttempts);
    }

    public boolean isAllowDisableWithoutNumber() {
        return allowDisableWithoutNumber;
    }

    public void setAllowDisableWithoutNumber(boolean allowDisableWithoutNumber) {
        this.allowDisableWithoutNumber = allowDisableWithoutNumber;
    }

    public boolean configured() {
        return baseUrl != null && !baseUrl.isBlank();
    }
}
