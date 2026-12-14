package com.chiyu.wxmp;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 公众号（服务号/订阅号）配置。
 * <p>
 * 为什么这里要做「能力降级」而不是写死一种发送方式：
 * 订阅号和服务号的接口权限完全不同——模板消息只有服务号有，带参二维码和网页授权订阅号没有。
 * 门店买的是订阅号时，硬编码模板消息就是上线即不可用。所以这里按「能做什么就做什么」分三档：
 * <ol>
 *   <li>{@code enabled=false}：完全不碰公众号，日报只写日志（默认，等同改造前行为）；</li>
 *   <li>只配 app-id/app-secret：值班负责人发一句话或点菜单即可取当天日报（被动回复，任何公众号都支持）；</li>
 *   <li>再加 {@code push-enabled=true}：每晚定时用「客服消息」主动推，但只在 48 小时互动窗口内有效。</li>
 * </ol>
 * 关键限制写在字段注释里，避免后面接手的人以为「配了就该每天必达」。
 */
@Component
@ConfigurationProperties(prefix = "chiyu.wx-mp")
public class WxMpProperties {

    /** 总开关。关闭时通知走日志，与改造前完全一致 */
    private boolean enabled = false;

    private String appId = "";

    private String appSecret = "";

    /** 公众号后台「服务器配置」里的 Token，用于校验微信回调签名 */
    private String token = "";

    /** 安全模式下的 EncodingAESKey；明文模式留空即可 */
    private String aesKey = "";

    /**
     * 本地/联调用：不请求微信接口，把要发的内容写日志并当作成功。
     * 生产必须 false，否则负责人永远收不到消息却以为已推送。
     */
    private boolean mock = false;

    /** 公众号名称，用于回复文案，如「齿语AI」 */
    private String name = "齿语AI";

    /** 负责人发这个关键词（或点菜单）就回当天日报 */
    private String reportKeyword = "日报";

    /** 绑定指令前缀，负责人发「绑定 BD-7K3F2」即完成绑定 */
    private String bindKeyword = "绑定";

    /** 绑定码有效期（秒），默认 30 分钟 */
    private int bindCodeTtlSeconds = 1800;

    /**
     * 每晚主动推送时间。默认 20:30。
     * 注意：订阅号的「客服消息」只在负责人最近 48 小时与公众号有交互时才能送达，
     * 所以定时推送是「尽力而为」，真正保证送达的是菜单/关键词取报。
     */
    private String reportCron = "0 30 20 * * *";

    /** 是否开启每晚定时主动推送 */
    private boolean pushEnabled = true;

    /** 后台地址，回复里带上详情链接（可空） */
    private String consoleUrl = "";

    /** 客服消息 48 小时窗口（秒）。微信官方规则，不要调大 */
    private long interactWindowSeconds = 48 * 3600L;

    /** 配置是否完整到可以真正调微信接口 */
    public boolean configured() {
        return appId != null && !appId.isBlank() && appSecret != null && !appSecret.isBlank();
    }

    /** 回调验签必需 Token */
    public boolean callbackReady() {
        return enabled && token != null && !token.isBlank();
    }

    /** 能否主动推送（需要 access_token，即配置完整） */
    public boolean pushReady() {
        return enabled && pushEnabled && configured();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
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

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getAesKey() {
        return aesKey;
    }

    public void setAesKey(String aesKey) {
        this.aesKey = aesKey;
    }

    public boolean isMock() {
        return mock;
    }

    public void setMock(boolean mock) {
        this.mock = mock;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getReportKeyword() {
        return reportKeyword;
    }

    public void setReportKeyword(String reportKeyword) {
        this.reportKeyword = reportKeyword;
    }

    public String getBindKeyword() {
        return bindKeyword;
    }

    public void setBindKeyword(String bindKeyword) {
        this.bindKeyword = bindKeyword;
    }

    public int getBindCodeTtlSeconds() {
        return bindCodeTtlSeconds;
    }

    public void setBindCodeTtlSeconds(int bindCodeTtlSeconds) {
        this.bindCodeTtlSeconds = bindCodeTtlSeconds;
    }

    public String getReportCron() {
        return reportCron;
    }

    public void setReportCron(String reportCron) {
        this.reportCron = reportCron;
    }

    public boolean isPushEnabled() {
        return pushEnabled;
    }

    public void setPushEnabled(boolean pushEnabled) {
        this.pushEnabled = pushEnabled;
    }

    public String getConsoleUrl() {
        return consoleUrl;
    }

    public void setConsoleUrl(String consoleUrl) {
        this.consoleUrl = consoleUrl;
    }

    public long getInteractWindowSeconds() {
        return interactWindowSeconds;
    }

    public void setInteractWindowSeconds(long interactWindowSeconds) {
        this.interactWindowSeconds = interactWindowSeconds;
    }
}
