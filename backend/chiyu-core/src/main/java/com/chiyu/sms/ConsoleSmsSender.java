package com.chiyu.sms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * 本地演示用短信通道：只写日志，不产生真实短信费用。
 * <p>
 * 日志里保留完整模板参数，方便本地找回密码时直接看到新密码；
 * 生产环境必须使用 {@code provider=aliyun}。
 */
public class ConsoleSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(ConsoleSmsSender.class);

    @Override
    public void send(String phone, String templateCode, Map<String, String> params) {
        log.info("[SMS-console] 手机号={} 模板={} 参数={}",
                mask(phone), templateCode, params);
    }

    private String mask(String phone) {
        if (phone == null || phone.length() < 11) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }
}
