package com.chiyu.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.AiAssistantUsage;
import com.chiyu.repository.AiAssistantUsageMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 租户感知的大模型客户端（v25 → v26，唯一 LlmClient 实现）。
 * <p>
 * 每个请求按 {@link TenantContext} 取当前门店的模型、网关地址与 BYOK 凭证，
 * 解密后仅在内存中使用；未配置 Key 时直接拒绝调用（不联网、不记用量），
 * 由上层走规则兜底并给明确提示。一套配置供报表助理与 AI 电话共用。
 * <p>
 * <b>安全红线</b>：日志与错误码中绝不出现 Key、Authorization 头、响应正文或异常详情，
 * 只记录 statusCode / 固定错误码 / 耗时 / token 数。
 */
@Component
public class TenantAwareLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(TenantAwareLlmClient.class);

    private final TenantLlmConfigService configService;
    private final AiAssistantUsageMapper usageMapper;
    private final LlmProperties props;
    private final ObjectMapper mapper;
    private final HttpClient http;

    public TenantAwareLlmClient(TenantLlmConfigService configService,
                                AiAssistantUsageMapper usageMapper,
                                LlmProperties props,
                                ObjectMapper mapper) {
        this.configService = configService;
        this.usageMapper = usageMapper;
        this.props = props;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(props.getTimeoutMs()))
                .build();
    }

    @Override
    public String chat(String systemPrompt, String userPrompt) {
        return chatWithResult(systemPrompt, userPrompt).content();
    }

    @Override
    public boolean available() {
        Long tenantId = TenantContext.get();
        return tenantId != null && configService.isConfigured(tenantId);
    }

    @Override
    public String name() {
        TenantLlmConfigService.ActiveConfig cfg = configService.activeConfig();
        return cfg == null ? "unconfigured" : cfg.model();
    }

    @Override
    public LlmCallResult chatWithResult(String systemPrompt, String userPrompt) {
        return chatWithResult(systemPrompt, userPrompt, "CLASSIFY");
    }

    @Override
    public LlmCallResult chatWithResult(String systemPrompt, String userPrompt, String callType) {
        Long tenantId = TenantContext.get();
        if (tenantId == null) {
            return LlmCallResult.fail("NO_TENANT");
        }
        // 未配置 Key：禁用调用，不联网、不记用量，上层走规则兜底
        TenantLlmConfigService.ActiveConfig cfg = configService.activeConfig();
        if (cfg == null || cfg.apiKey() == null || cfg.apiKey().isBlank()) {
            return LlmCallResult.fail("NO_KEY");
        }
        String scene = callType == null || callType.isBlank() ? "CLASSIFY" : callType;

        long start = System.currentTimeMillis();
        try {
            ObjectNode body = mapper.createObjectNode();
            body.put("model", cfg.model());
            body.put("temperature", props.getTemperature());
            body.put("stream", false);
            ArrayNode messages = body.putArray("messages");
            ObjectNode sys = messages.addObject();
            sys.put("role", "system");
            sys.put("content", systemPrompt == null ? "" : systemPrompt);
            ObjectNode usr = messages.addObject();
            usr.put("role", "user");
            usr.put("content", userPrompt == null ? "" : userPrompt);

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(cfg.baseUrl().replaceAll("/$", "") + "/chat/completions"))
                    .timeout(Duration.ofMillis(props.getTimeoutMs()))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + cfg.apiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            int latency = elapsed(start);

            if (resp.statusCode() == 401 || resp.statusCode() == 403) {
                record(tenantId, scene, "FAIL", "INVALID_KEY", 0, 0, latency);
                return LlmCallResult.fail("INVALID_KEY");
            }
            if (resp.statusCode() == 429) {
                record(tenantId, scene, "FAIL", "RATE_LIMITED", 0, 0, latency);
                return LlmCallResult.fail("RATE_LIMITED");
            }
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                record(tenantId, scene, "FAIL", "HTTP_ERROR", 0, 0, latency);
                // 只记状态码，绝不记 body
                log.warn("大模型请求失败 status={} scene={} latencyMs={}", resp.statusCode(), scene, latency);
                return LlmCallResult.fail("HTTP_ERROR");
            }

            JsonNode root = mapper.readTree(resp.body());
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            JsonNode usage = root.path("usage");
            int promptTokens = usage.path("prompt_tokens").asInt(0);
            int completionTokens = usage.path("completion_tokens").asInt(0);
            if (!content.isTextual()) {
                record(tenantId, scene, "FAIL", "BAD_RESPONSE", promptTokens, completionTokens, latency);
                return LlmCallResult.fail("BAD_RESPONSE");
            }
            record(tenantId, scene, "SUCCESS", null, promptTokens, completionTokens, latency);
            return LlmCallResult.ok(content.asText(), promptTokens, completionTokens);
        } catch (java.net.http.HttpTimeoutException e) {
            record(tenantId, scene, "FAIL", "TIMEOUT", 0, 0, elapsed(start));
            return LlmCallResult.fail("TIMEOUT");
        } catch (Exception e) {
            // 只记异常类型，绝不记 e.getMessage()（可能含请求头或正文片段）
            log.warn("大模型调用异常 type={}", e.getClass().getSimpleName());
            record(tenantId, scene, "FAIL", "NETWORK_ERROR", 0, 0, elapsed(start));
            return LlmCallResult.fail("NETWORK_ERROR");
        }
    }

    private static int elapsed(long began) {
        return (int) Math.min(System.currentTimeMillis() - began, Integer.MAX_VALUE);
    }

    /** 记录一次真实调用。status/errorCode 全部是固定枚举，不写任何敏感字符串 */
    private void record(Long tenantId, String scene, String status, String errorCode,
                        int promptTokens, int completionTokens, int latencyMs) {
        try {
            AiAssistantUsage row = new AiAssistantUsage();
            row.setTenantId(tenantId);
            var user = com.chiyu.auth.AuthContext.get();
            row.setUserId(user == null ? null : user.userId());
            row.setCallType(scene);
            row.setStatus(status);
            row.setErrorCode(errorCode);
            row.setPromptTokens(promptTokens);
            row.setCompletionTokens(completionTokens);
            row.setLatencyMs(latencyMs);
            row.setCreatedAt(LocalDateTime.now());
            usageMapper.insert(row);
        } catch (Exception e) {
            // 计量失败不能影响主流程，且不得打印异常详情
            log.warn("大模型用量记录失败 type={}", e.getClass().getSimpleName());
        }
    }
}
