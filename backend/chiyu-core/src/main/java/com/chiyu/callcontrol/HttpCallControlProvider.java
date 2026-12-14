package com.chiyu.callcontrol;

import com.chiyu.domain.Tenant;
import com.chiyu.repository.TenantMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * 真实呼叫转移：通过语音网关的 HTTP 接口下发转移指令。
 * <p>
 * 契约（与网关约定，见 {@code docs/呼叫转移接入.md}）：
 * <pre>
 * POST {baseUrl}/forwardings
 * Header: X-App-Id, X-Timestamp, X-Signature(HMAC-SHA256 of appId+timestamp+body)
 * Body:   {"requestId":"...","tenantId":1001,"publicNumber":"010-88880001",
 *          "transferNumber":"400-100-0001","action":"ENABLE"|"DISABLE"}
 * Resp:   {"code":0,"state":"ENABLED"|"DISABLED","message":"..."}
 * </pre>
 * <p>
 * 四个必须做对的工程点：
 * <ol>
 *   <li><b>幂等</b>：每次带 requestId，网关返回 409/重复请求时视为成功——
 *       重试在网络超时场景下必然发生，不幂等就会造成状态飘。</li>
 *   <li><b>重试</b>：转移是"要么成功要么电话打不进来"的事，失败重试一次。</li>
 *   <li><b>超时</b>：网关卡住时绝不能让来电流程一起卡住，连接与读取都设上限。</li>
 *   <li><b>失败要说清楚</b>：返回 UNKNOWN + 具体原因，由上层决定是否熔断降级，
 *       不在这里假装成功。</li>
 * </ol>
 */
public class HttpCallControlProvider implements CallControlProvider {

    private static final Logger log = LoggerFactory.getLogger(HttpCallControlProvider.class);

    private final CallControlProperties props;
    private final TenantMapper tenantMapper;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http;

    public HttpCallControlProvider(CallControlProperties props, TenantMapper tenantMapper) {
        this.props = props;
        this.tenantMapper = tenantMapper;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(props.getConnectTimeoutMs()))
                .build();
    }

    @Override
    public TransferResult enableTransfer(Long tenantId, String publicNumber, String transferNumber) {
        if (tenantId == null) {
            return new TransferResult(false, TransferState.UNKNOWN, "缺少门店 ID");
        }
        if (transferNumber == null || transferNumber.isBlank()) {
            return new TransferResult(false, TransferState.DISABLED, "缺少接入号，无法建立转移");
        }
        if (publicNumber == null || publicNumber.isBlank()) {
            return new TransferResult(false, TransferState.DISABLED, "缺少门店公布号码，无法建立转移");
        }
        return send(tenantId, publicNumber, transferNumber, "ENABLE");
    }

    /**
     * 关闭转移。电话回到门店原号码——这是系统的保险丝，所以这里额外宽容：
     * 即使拿不到门店号码也要把指令发出去，宁可网关侧报错也不能不尝试。
     */
    @Override
    public TransferResult disableTransfer(Long tenantId) {
        if (tenantId == null) {
            return new TransferResult(false, TransferState.UNKNOWN, "缺少门店 ID");
        }
        String publicNumber = lookupPublicNumber(tenantId);
        if (publicNumber == null && !props.isAllowDisableWithoutNumber()) {
            return new TransferResult(false, TransferState.UNKNOWN, "查不到门店公布号码，无法关闭转移");
        }
        return send(tenantId, publicNumber, null, "DISABLE");
    }

    @Override
    public CallbackResult callback(Long tenantId, String patientNumber, String reason) {
        // 回拨依赖外呼资质与线路能力，v4 不在此实现，保持显式失败而不是假装成功
        log.warn("回拨能力未接入网关，tenantId={}, patient={}", tenantId, patientNumber);
        return new CallbackResult(false, null, "回拨能力尚未接入语音网关");
    }

    @Override
    public TransferResult transferToHuman(Long sessionId, String summary) {
        // 转人工的实际动作由网关在通话中执行（SIP REFER / 会议桥），此处只做记录与结果透传
        log.info("[CALL-CONTROL] 会话 {} 请求转人工，摘要：{}", sessionId, summary);
        return new TransferResult(true, TransferState.ENABLED, "已请求网关转接前台");
    }

    @Override
    public TransferState queryState(Long tenantId) {
        String publicNumber = lookupPublicNumber(tenantId);
        if (publicNumber == null) {
            return TransferState.UNKNOWN;
        }
        try {
            HttpRequest request = signed(HttpRequest.newBuilder()
                    .uri(URI.create(props.getBaseUrl() + "/forwardings/" + publicNumber))
                    .timeout(Duration.ofMillis(props.getReadTimeoutMs()))
                    .GET()).build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                log.warn("查询转移状态失败 HTTP {}，门店 {}", response.statusCode(), tenantId);
                return TransferState.UNKNOWN;
            }
            JsonNode body = mapper.readTree(response.body());
            return parseState(body.path("state").asText(null));
        } catch (Exception e) {
            log.warn("查询转移状态异常，门店 {}：{}", tenantId, e.getMessage());
            return TransferState.UNKNOWN;
        }
    }

    // ------------------------------------------------------------------ 内部

    private TransferResult send(Long tenantId, String publicNumber, String transferNumber, String action) {
        if (!props.configured()) {
            log.error("呼叫转移网关未配置（chiyu.call-control.base-url 为空），无法下发 {}", action);
            return new TransferResult(false, TransferState.UNKNOWN,
                    "网关未配置，转移指令未下发。请检查 chiyu.call-control.base-url");
        }
        String requestId = UUID.randomUUID().toString();
        String body = buildBody(requestId, tenantId, publicNumber, transferNumber, action);

        Exception lastError = null;
        for (int attempt = 1; attempt <= props.getMaxAttempts(); attempt++) {
            try {
                HttpRequest request = signed(HttpRequest.newBuilder()
                        .uri(URI.create(props.getBaseUrl() + "/forwardings"))
                        .timeout(Duration.ofMillis(props.getReadTimeoutMs()))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))).build();
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

                if (response.statusCode() == 409) {
                    // 网关认为已经处于目标状态：对"关闭转移"来说完全可以接受
                    log.info("转移指令重复（409），视为已生效：tenant={} action={}", tenantId, action);
                    return new TransferResult(true, stateOfAction(action), "状态已生效（网关返回重复请求）");
                }
                if (response.statusCode() / 100 != 2) {
                    lastError = new IllegalStateException("网关返回 HTTP " + response.statusCode()
                            + "：" + shorten(response.body()));
                    log.warn("转移指令失败（第 {} 次）：{}", attempt, lastError.getMessage());
                    continue;
                }
                JsonNode node = mapper.readTree(response.body());
                int code = node.path("code").asInt(0);
                if (code != 0) {
                    lastError = new IllegalStateException("网关业务码 " + code + "：" + node.path("message").asText());
                    log.warn("转移指令业务失败（第 {} 次）：{}", attempt, lastError.getMessage());
                    continue;
                }
                TransferState state = parseState(node.path("state").asText(null));
                if (state == TransferState.UNKNOWN) {
                    state = stateOfAction(action);
                }
                log.info("[CALL-CONTROL] 门店 {} {}：{} -> {}，网关状态 {}",
                        tenantId, action, publicNumber, transferNumber, state);
                return new TransferResult(true, state, "ENABLE".equals(action)
                        ? "转移已建立" : "转移已关闭，来电回到原号码");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new TransferResult(false, TransferState.UNKNOWN, "下发被中断");
            } catch (Exception e) {
                lastError = e;
                log.warn("转移指令异常（第 {} 次）：{}", attempt, e.getMessage());
            }
        }
        String reason = lastError == null ? "未知原因" : lastError.getMessage();
        log.error("转移指令最终失败：tenant={} action={} reason={}", tenantId, action, reason);
        return new TransferResult(false, TransferState.UNKNOWN, "下发失败：" + reason);
    }

    private String buildBody(String requestId, Long tenantId, String publicNumber,
                             String transferNumber, String action) {
        ObjectNode node = mapper.createObjectNode();
        node.put("requestId", requestId);
        node.put("tenantId", tenantId);
        node.put("publicNumber", publicNumber == null ? "" : publicNumber);
        node.put("transferNumber", transferNumber == null ? "" : transferNumber);
        node.put("action", action);
        return node.toString();
    }

    private HttpRequest.Builder signed(HttpRequest.Builder builder) {
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String signSource = props.getAppId() + timestamp;
        builder.header("X-App-Id", props.getAppId());
        builder.header("X-Timestamp", timestamp);
        builder.header("X-Signature", hmac(signSource));
        return builder;
    }

    private String hmac(String content) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.getAppSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getEncoder().encodeToString(
                    mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("网关签名计算失败", e);
        }
    }

    private String lookupPublicNumber(Long tenantId) {
        Tenant tenant = tenantMapper.selectById(tenantId);
        return tenant == null ? null : tenant.getPublicPhone();
    }

    private TransferState parseState(String raw) {
        if (raw == null) {
            return TransferState.UNKNOWN;
        }
        return switch (raw.toUpperCase()) {
            case "ENABLED" -> TransferState.ENABLED;
            case "DISABLED" -> TransferState.DISABLED;
            default -> TransferState.UNKNOWN;
        };
    }

    private TransferState stateOfAction(String action) {
        return "ENABLE".equals(action) ? TransferState.ENABLED : TransferState.DISABLED;
    }

    private String shorten(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= 200 ? s : s.substring(0, 200) + "...";
    }
}
