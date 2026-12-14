package com.chiyu.sms;

import java.util.Map;

/** 短信发送通道。模板参数由具体实现填入配置好的模板 CODE。 */
public interface SmsSender {

    /**
     * 发送短信。
     *
     * @param phone        接收手机号（明文）
     * @param templateCode 阿里云模板 CODE；console 模式可为业务标识
     * @param params       模板变量，如 {@code password=Abc12345}
     */
    void send(String phone, String templateCode, Map<String, String> params);
}
