package com.chiyu.imaging;

import com.chiyu.domain.ImagingModel;
import com.chiyu.domain.ImagingStudy;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;

/**
 * 影像 AI 边车客户端（v46）。
 * <p>
 * 推理不放在 Java 进程里：边车（Python + ONNX Runtime）独立部署，本类只负责
 * 「把影像与模型编码发过去、把结论拿回来」。三条约定：
 * <ol>
 *   <li>{@code chiyu.imaging.ai.base-url} 为空即视为未接入，<b>不发起任何请求</b>，
 *       由上层记 {@code UNAVAILABLE}，绝不伪造结论；</li>
 *   <li>请求体是 JSON，影像以 base64 随请求发送，边车不需要回连业务库或对象存储；</li>
 *   <li>日志只记状态码、耗时与固定错误码，<b>不记响应正文</b>（可能含患者信息）。</li>
 * </ol>
 * <p>
 * 请求体示例：
 * <pre>
 * {
 *   "studyId": 123, "attachmentId": 456, "imageType": "PANORAMIC",
 *   "bodyPart": "全口", "device": "ProMax",
 *   "modelCode": "PANO_CARIES", "modelVersion": "1.0.0", "modality": "PANORAMIC",
 *   "contentType": "image/jpeg", "config": {"threshold": 0.3},
 *   "imageBase64": "/9j/4AAQ..."
 * }
 * </pre>
 * 响应体约定：{@code {"findings": {...}, "confidence": 0.87}}；没有 {@code findings}
 * 字段时整段响应原样作为结论保存，便于边车升级输出结构而不用先改 Java 侧。
 */
@Component
public class ImagingAiClient {

    private static final Logger log = LoggerFactory.getLogger(ImagingAiClient.class);

    /** 结论正文上限，与 imaging_ai_inference.findings_json 的业务校验保持一致 */
    private static final int MAX_FINDINGS = 20000;

    private final ImagingAiProperties props;
    private final ObjectMapper mapper;
    private final HttpClient http;

    public ImagingAiClient(ImagingAiProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(props.getTimeoutMs()))
                .build();
    }

    /** 边车是否已接入。false 时上层写 UNAVAILABLE + SIDECAR_DISABLED。 */
    public boolean configured() {
        String url = props.getBaseUrl();
        return url != null && !url.isBlank();
    }

    /** 送一张影像做一次推理的结果。status 只会是 SUCCESS / FAILED。 */
    public record CallResult(String status, String findingsJson, BigDecimal confidence,
                             int latencyMs, String errorCode, String errorMessage) {

        static CallResult success(String findingsJson, BigDecimal confidence, int latencyMs) {
            return new CallResult("SUCCESS", findingsJson, confidence, latencyMs, null, null);
        }

        static CallResult fail(String errorCode, String errorMessage, int latencyMs) {
            return new CallResult("FAILED", null, null, latencyMs, errorCode, errorMessage);
        }
    }

    public CallResult infer(ImagingModel model, ImagingStudy study, byte[] image, String contentType) {
        if (!configured()) {
            return CallResult.fail("SIDECAR_DISABLED", "影像 AI 边车未配置", 0);
        }
        long start = System.currentTimeMillis();
        try {
            ObjectNode body = mapper.createObjectNode();
            body.put("studyId", study.getId());
            body.put("attachmentId", study.getAttachmentId());
            body.put("imageType", study.getImageType());
            body.put("bodyPart", study.getBodyPart());
            body.put("device", study.getDevice());
            body.put("modelCode", model.getModelCode());
            body.put("modelVersion", model.getVersion());
            body.put("modality", model.getModality());
            body.put("contentType", contentType);
            if (model.getConfigJson() != null && !model.getConfigJson().isBlank()) {
                body.set("config", mapper.readTree(model.getConfigJson()));
            }
            body.put("imageBase64", Base64.getEncoder().encodeToString(image));

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint(model)))
                    .timeout(Duration.ofMillis(props.getTimeoutMs()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            int latency = elapsed(start);
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                log.warn("影像 AI 推理失败 status={} model={} latencyMs={}",
                        resp.statusCode(), model.getModelCode(), latency);
                return CallResult.fail("SIDECAR_ERROR", "边车返回 HTTP " + resp.statusCode(), latency);
            }

            JsonNode root = mapper.readTree(resp.body());
            JsonNode findings = root.has("findings") ? root.get("findings") : root;
            String findingsJson = mapper.writeValueAsString(findings);
            if (findingsJson.length() > MAX_FINDINGS) {
                return CallResult.fail("BAD_RESPONSE", "边车返回内容超出上限，无法保存", latency);
            }
            BigDecimal confidence = null;
            if (root.hasNonNull("confidence") && root.get("confidence").isNumber()) {
                confidence = root.get("confidence").decimalValue().setScale(4, java.math.RoundingMode.HALF_UP);
                if (confidence.signum() < 0 || confidence.compareTo(BigDecimal.ONE) > 0) {
                    confidence = null;
                }
            }
            return CallResult.success(findingsJson, confidence, latency);
        } catch (java.net.http.HttpTimeoutException e) {
            log.warn("影像 AI 推理超时 model={} timeoutMs={}", model.getModelCode(), props.getTimeoutMs());
            return CallResult.fail("TIMEOUT", "边车推理超时", elapsed(start));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return CallResult.fail("SIDECAR_ERROR", "推理被中断", elapsed(start));
        } catch (Exception e) {
            // 只记异常类型：message 里可能带内网地址
            log.warn("影像 AI 推理异常 type={} model={}", e.getClass().getSimpleName(), model.getModelCode());
            return CallResult.fail("SIDECAR_ERROR", "边车调用异常", elapsed(start));
        }
    }

    /** 边车地址 = 根地址 + 模型登记的相对路径（未配置路径时用 /v1/infer）。 */
    private String endpoint(ImagingModel model) {
        String base = props.getBaseUrl().trim().replaceAll("/+$", "");
        String path = model.getEndpointPath();
        if (path == null || path.isBlank()) {
            return base + "/v1/infer";
        }
        return base + (path.startsWith("/") ? path : "/" + path);
    }

    private static int elapsed(long began) {
        return (int) Math.min(System.currentTimeMillis() - began, Integer.MAX_VALUE);
    }
}
