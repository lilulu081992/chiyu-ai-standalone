package com.chiyu.speech.aliyun;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 阿里云智能语音交互（NLS）配置。
 * <p>
 * 两种凭证方式：
 * <ol>
 *   <li>配置 {@code access-key-id / access-key-secret}，由 {@link AliyunTokenService}
 *       调 CreateToken 自动换取并刷新 token；</li>
 *   <li>直接配置 {@code token}（临时联调或手工续期），优先级更高。</li>
 * </ol>
 * 两者都没有时，{@code provider=aliyun} 会在启动阶段直接失败，不会静默退化成 mock。
 */
@Component
@ConfigurationProperties(prefix = "chiyu.speech.aliyun")
public class AliyunSpeechProperties {

    /** 网关域名，与地域对应，如 nls-gateway-cn-shanghai.aliyuncs.com */
    private String endpoint = "nls-gateway-cn-shanghai.aliyuncs.com";

    /** 地域，用于换取 token，如 cn-shanghai */
    private String regionId = "cn-shanghai";

    /** 项目 appkey（控制台创建项目后获得） */
    private String appKey = "";

    private String accessKeyId = "";
    private String accessKeySecret = "";

    /** 手工配置的 token，配置后不再自动换取 */
    private String token = "";

    /** 合成音色。中老年客群默认用亲和女声 */
    private String ttsVoice = "aixia";

    /** 采样率，必须与语音网关推送的音频一致；电话线路通常 8000 */
    private int sampleRate = 8000;

    public boolean configured() {
        return notBlank(appKey) && (notBlank(token) || hasAccessKey());
    }

    public boolean hasAccessKey() {
        return notBlank(accessKeyId) && notBlank(accessKeySecret);
    }

    public boolean hasStaticToken() {
        return notBlank(token);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getRegionId() {
        return regionId;
    }

    public void setRegionId(String regionId) {
        this.regionId = regionId;
    }

    public String getAppKey() {
        return appKey;
    }

    public void setAppKey(String appKey) {
        this.appKey = appKey;
    }

    public String getAccessKeyId() {
        return accessKeyId;
    }

    public void setAccessKeyId(String accessKeyId) {
        this.accessKeyId = accessKeyId;
    }

    public String getAccessKeySecret() {
        return accessKeySecret;
    }

    public void setAccessKeySecret(String accessKeySecret) {
        this.accessKeySecret = accessKeySecret;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getTtsVoice() {
        return ttsVoice;
    }

    public void setTtsVoice(String ttsVoice) {
        this.ttsVoice = ttsVoice;
    }

    public int getSampleRate() {
        return sampleRate;
    }

    public void setSampleRate(int sampleRate) {
        this.sampleRate = sampleRate;
    }
}
