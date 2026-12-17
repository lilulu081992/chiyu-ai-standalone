package com.chiyu.imaging;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 影像 AI 边车配置（v46）。
 * <p>
 * {@code base-url} 为空表示<b>未接入</b>：推理直接返回 {@code UNAVAILABLE}，
 * 医生照常手工阅片，系统不会编造结论。边车是独立部署的 Python + ONNX 服务，
 * 部署在与业务进程同一内网，模型文件与权重留在边车侧，<b>不入库、不进 Git</b>。
 */
@Component
@ConfigurationProperties(prefix = "chiyu.imaging.ai")
public class ImagingAiProperties {

    /** 边车根地址，如 http://127.0.0.1:9100；留空即未接入 */
    private String baseUrl = "";

    /** 单次推理的连接与读取超时（毫秒）。影像推理比文本分类慢，默认 15 秒 */
    private int timeoutMs = 15000;

    /** 单张影像可送入边车的最大字节数（base64 前的原始大小），默认 8MB */
    private int maxImageBytes = 8 * 1024 * 1024;

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(int timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public int getMaxImageBytes() {
        return maxImageBytes;
    }

    public void setMaxImageBytes(int maxImageBytes) {
        this.maxImageBytes = maxImageBytes;
    }
}
