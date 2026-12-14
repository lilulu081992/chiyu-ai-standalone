package com.chiyu.sms;

import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 业务短信入口：统一选择模板并填充变量。
 * <p>
 * 放在管理端而不是 core：只有运营后台会发这类账号短信；core 的测试上下文
 * 不需要为了它准备短信通道。模板内容参考（需在阿里云控制台提交审核，变量名保持一致）：
 * <ul>
 *   <li>验证码：您的验证码为 ${code}，${minutes} 分钟内有效，请勿告诉他人。</li>
 *   <li>开通账号：您的齿语AI账号已开通，账号：${username}，初始密码：${password}，登录后请立即修改。</li>
 *   <li>重置密码：您的齿语AI账号密码已被管理员重置，新密码：${password}，登录后请立即修改。</li>
 * </ul>
 * 找回密码只发验证码、不发密码：短信在手机上会同步到平板/云端备份，明文密码留在短信里是长期风险。
 */
@Service
public class SmsService {

    private static final Pattern PHONE = Pattern.compile("1[3-9]\\d{9}");

    private final SmsSender sender;
    private final SmsProperties props;

    public SmsService(SmsSender sender, SmsProperties props) {
        this.sender = sender;
        this.props = props;
    }

    /** 开通账号：把登录名与初始密码发给客户 */
    public void sendAccountCreated(String phone, String username, String password) {
        requirePhone(phone);
        sender.send(phone, template(props.getTemplateAccountCreated(), "ACCOUNT_CREATED"),
                params("username", username, "password", password));
    }

    /** 运营重置密码：把新密码发给客户 */
    public void sendPasswordReset(String phone, String password) {
        requirePhone(phone);
        sender.send(phone, template(props.getTemplatePasswordReset(), "PASSWORD_RESET"),
                params("password", password));
    }

    /** 登录页找回密码：只发一次性验证码，由用户自己在页面上设置新密码 */
    public void sendVerifyCode(String phone, String code, int ttlMinutes) {
        requirePhone(phone);
        sender.send(phone, template(props.getTemplateVerifyCode(), "VERIFY_CODE"),
                params("code", code, "minutes", String.valueOf(ttlMinutes)));
    }

    /** 所有外发短信统一过一遍手机号正则，避免把明显错误的号码提交给运营商 */
    private void requirePhone(String phone) {
        if (phone == null || !PHONE.matcher(phone).matches()) {
            throw new IllegalArgumentException("手机号格式不正确");
        }
    }

    /** 模板变量用 LinkedHashMap，保证日志与请求里的顺序稳定，便于排查 */
    private Map<String, String> params(String... kv) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            map.put(kv[i], kv[i + 1]);
        }
        return map;
    }

    /** console 模式下模板 CODE 为空时用业务标识，日志里能看出是哪类短信 */
    private String template(String configured, String fallback) {
        return configured == null || configured.isBlank() ? fallback : configured;
    }
}
