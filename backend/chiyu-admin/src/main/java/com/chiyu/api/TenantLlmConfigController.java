package com.chiyu.api;

import com.chiyu.assistant.LlmCallResult;
import com.chiyu.assistant.LlmClient;
import com.chiyu.assistant.TenantLlmConfigService;
import com.chiyu.assistant.TenantLlmConfigService.KeyStatus;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.audit.Audited;
import com.chiyu.common.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 门店自带大模型凭证配置（v25，BYOK）。
 * <p>
 * 只面向门店/平台管理员（assistant:config）。<b>所有接口都不返回明文或密文</b>，
 * 状态接口只返回掩码；保存接口把明文交给加密服务后立刻离开作用域。
 */
@Tag(name = "AI 助理配置", description = "门店自带大模型 Key（BYOK）")
@RestController
@RequestMapping("/api/v1/assistant/llm-config")
@RequiresPerm(Perm.ASSISTANT_CONFIG)
public class TenantLlmConfigController {

    private final TenantLlmConfigService configService;
    private final LlmClient llmClient;

    public TenantLlmConfigController(TenantLlmConfigService configService, LlmClient llmClient) {
        this.configService = configService;
        this.llmClient = llmClient;
    }

    @Operation(summary = "查看配置状态", description = "只返回掩码，绝不返回明文或密文")
    @GetMapping
    public R<KeyStatus> status() {
        return R.ok(configService.status());
    }

    @Operation(summary = "保存门店模型配置", description = "模型/地址/Key 一次保存；Key 留空表示保留原值")
    @PutMapping
    @Audited(action = "ASSISTANT_KEY_SAVE", targetType = "ASSISTANT",
            note = "配置门店大模型参数（Key 内容不记录）")
    public R<KeyStatus> save(@RequestBody TenantLlmConfigService.ModelConfigCommand cmd) {
        configService.save(cmd);
        return R.ok(configService.status());
    }

    @Operation(summary = "停用门店 Key")
    @DeleteMapping
    @Audited(action = "ASSISTANT_KEY_REMOVE", targetType = "ASSISTANT", note = "停用门店大模型Key")
    public R<KeyStatus> remove() {
        configService.remove();
        return R.ok(configService.status());
    }

    /**
     * 连通性检查：用门店当前 Key 发一次最小请求，只回固定文案结果，
     * 既不回显 Key，也不回显模型原始错误。
     */
    @Operation(summary = "测试当前 Key 是否可用")
    @PostMapping("/test")
    public R<Map<String, Object>> test() {
        LlmCallResult r = llmClient.chatWithResult(
                "只输出 OK 两个字母，不要解释。", "ping");
        Map<String, Object> result = new LinkedHashMap<>();
        boolean ok = r.success();
        result.put("ok", ok);
        result.put("message", switch (r.errorCode() == null ? "OK" : r.errorCode()) {
            case "OK" -> "API Key 可用，大模型调用正常";
            case "NO_KEY" -> "门店尚未配置 API Key";
            case "INVALID_KEY" -> "API Key 无效或已过期，请检查后重新填写";
            case "TIMEOUT" -> "调用超时，请稍后重试";
            case "RATE_LIMITED" -> "调用过于频繁或额度不足，请稍后重试";
            default -> "暂时无法连接大模型，请稍后重试";
        });
        return R.ok(result);
    }
}
