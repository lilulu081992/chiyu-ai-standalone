package com.chiyu.sms;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 短信通道配置。
 * <p>
 * {@code provider=console} 只把短信内容写日志，用于本地演示与自动化测试；
 * {@code provider=aliyun} 调阿里云短信 SendSms，必须配置 AccessKey、签名与模板 CODE。
 * 配错时启动即失败，避免生产环境"以为发了、其实没发"。
 * <p>
 * 模板要求（阿里云控制台审核，变量名必须完全一致）：
 * <ul>
 *   <li>验证码：{@code 您的验证码为 ${code}，${minutes} 分钟内有效，请勿告诉他人。}——找回密码必需；</li>
 *   <li>开通账号：{@code 您的齿语AI账号已开通，账号：${username}，初始密码：${password}，登录后请立即修改。}——可缺省；</li>
 *   <li>重置密码：{@code 您的齿语AI账号密码已被管理员重置，新密码：${password}，登录后请立即修改。}——可缺省。</li>
 * </ul>
 * 后两个缺省时，运营后台改为"界面一次性显示密码"，不影响开通账号本身。
 */
@Component
@ConfigurationProperties(prefix = "chiyu.sms")
public class SmsProperties {

    /** console / aliyun */
    private String provider = "console";

    /** 短信服务地址，默认杭州 */
    private String endpoint = "dysmsapi.aliyuncs.com";

    private String regionId = "cn-hangzhou";

    private String accessKeyId = "";

    private String accessKeySecret = "";

    /** 短信签名，阿里云控制台审核通过后的名称，如：齿语AI */
    private String signName = "";

    /** 验证码模板 CODE，变量：code、minutes */
    private String templateVerifyCode = "";

    /** 开通账号模板 CODE，变量：username、password */
    private String templateAccountCreated = "";

    /** 重置密码模板 CODE，变量：password */
    private String templatePasswordReset = "";

    /** 同一账号两次获取验证码的最小间隔（秒） */
    private int cooldownSeconds = 60;

    /** 验证码有效期（秒） */
    private int codeTtlSeconds = 300;

    /** 单个验证码最多可试错次数，超过即作废，防 6 位数字被穷举 */
    private int maxCodeAttempts = 5;

    /** 同一账号每天最多获取验证码次数 */
    private int dailyLimitPerAccount = 5;

    /** 同一 IP 每小时最多获取验证码次数，防"换账号刷短信费" */
    private int ipLimitPerHour = 15;

    /** 验证通过后设置新密码的窗口期（秒） */
    private int ticketTtlSeconds = 600;

    /**
     * 找回密码能否真正发出短信：缺验证码模板就直接判定不可用，
     * 避免线上"提示已发送、用户永远收不到"。
     */
    public boolean realSendReady() {
        return notBlank(accessKeyId) && notBlank(accessKeySecret)
                && notBlank(signName) && notBlank(templateVerifyCode);
    }

    /** 账号开通/重置短信是否可用（模板没配就走界面展示一次性密码） */
    public boolean credentialSendReady() {
        return realSendReady()
                && (notBlank(templateAccountCreated) || notBlank(templatePasswordReset));
    }

    /**
     * 找回密码验证码能否真的送达。{@code provider=console} 时验证码只进日志，
     * 客户手机永远收不到，前端据此提前告知"请联系管理员"，不让客户空等。
     */
    public boolean verifyCodeDeliverable() {
        return "aliyun".equalsIgnoreCase(provider) && realSendReady();
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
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

    public String getSignName() {
        return signName;
    }

    public void setSignName(String signName) {
        this.signName = signName;
    }

    public String getTemplateVerifyCode() {
        return templateVerifyCode;
    }

    public void setTemplateVerifyCode(String templateVerifyCode) {
        this.templateVerifyCode = templateVerifyCode;
    }

    public String getTemplateAccountCreated() {
        return templateAccountCreated;
    }

    public void setTemplateAccountCreated(String templateAccountCreated) {
        this.templateAccountCreated = templateAccountCreated;
    }

    public String getTemplatePasswordReset() {
        return templatePasswordReset;
    }

    public void setTemplatePasswordReset(String templatePasswordReset) {
        this.templatePasswordReset = templatePasswordReset;
    }

    public int getCooldownSeconds() {
        return cooldownSeconds;
    }

    public void setCooldownSeconds(int cooldownSeconds) {
        this.cooldownSeconds = cooldownSeconds;
    }

    public int getCodeTtlSeconds() {
        return codeTtlSeconds;
    }

    public void setCodeTtlSeconds(int codeTtlSeconds) {
        this.codeTtlSeconds = codeTtlSeconds;
    }

    public int getMaxCodeAttempts() {
        return maxCodeAttempts;
    }

    public void setMaxCodeAttempts(int maxCodeAttempts) {
        this.maxCodeAttempts = maxCodeAttempts;
    }

    public int getDailyLimitPerAccount() {
        return dailyLimitPerAccount;
    }

    public void setDailyLimitPerAccount(int dailyLimitPerAccount) {
        this.dailyLimitPerAccount = dailyLimitPerAccount;
    }

    public int getIpLimitPerHour() {
        return ipLimitPerHour;
    }

    public void setIpLimitPerHour(int ipLimitPerHour) {
        this.ipLimitPerHour = ipLimitPerHour;
    }

    public int getTicketTtlSeconds() {
        return ticketTtlSeconds;
    }

    public void setTicketTtlSeconds(int ticketTtlSeconds) {
        this.ticketTtlSeconds = ticketTtlSeconds;
    }
}
