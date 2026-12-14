package com.chiyu.miniapp;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 微信小程序配置。
 * <p>
 * {@code mockLogin} 只允许在本地演示与自动化测试中打开：
 * 打开后不调用微信接口，任意 code 都能换到一个确定的 openid。
 * 生产环境必须为 false，且 app-id / app-secret 配置齐全。
 */
@Component
@ConfigurationProperties(prefix = "chiyu.miniapp")
public class MiniAppProperties {

    private String appId;
    private String appSecret;
    private boolean mockLogin = false;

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

    public boolean isMockLogin() {
        return mockLogin;
    }

    public void setMockLogin(boolean mockLogin) {
        this.mockLogin = mockLogin;
    }
}
