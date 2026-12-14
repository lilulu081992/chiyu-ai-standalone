package com.chiyu.api;

import com.chiyu.assistant.AssistantService;
import com.chiyu.assistant.TenantLlmConfigService;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.audit.Audited;
import com.chiyu.common.R;
import com.chiyu.dto.AssistantCommands.ChartResult;
import com.chiyu.dto.AssistantCommands.QueryCommand;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * AI 报表助理（v23）。
 * <p>
 * 只暴露问句入口，不接受 tenantId / doctorId 参数——防止前端伪造越权。
 * 权限分两层：入口 assistant:view（本类注解决校验）+ 指标级（Service 内按 metric 校验）。
 */
@RestController
@RequestMapping("/api/v1/assistant")
@RequiresPerm(Perm.ASSISTANT_VIEW)
public class AssistantController {

    private final AssistantService service;
    private final TenantLlmConfigService configService;

    public AssistantController(AssistantService service, TenantLlmConfigService configService) {
        this.service = service;
        this.configService = configService;
    }

    /** v23 原有入口：本地词典报表查询（保留兼容） */
    @PostMapping("/query")
    @Audited(action = "ASSISTANT_QUERY", targetType = "ASSISTANT")
    public R<ChartResult> query(@RequestBody QueryCommand cmd) {
        return R.ok(service.query(cmd));
    }

    /**
     * v24 统一入口：大模型分类 → 报表或检索。
     * 返回 ChartResult 或 SearchResult，前端按类型字段区分渲染。
     */
    @PostMapping("/ask")
    @Audited(action = "ASSISTANT_ASK", targetType = "ASSISTANT")
    public R<Object> ask(@RequestBody QueryCommand cmd) {
        return R.ok(service.ask(cmd));
    }

    /** 按当前权限返回引导问法 */
    @GetMapping("/suggestions")
    public R<List<Map<String, Object>>> suggestions() {
        return R.ok(service.suggestions());
    }

    /**
     * 只读配置状态（普通员工可见）：只回掩码与是否配置，不回明文/密文。
     * 前端据此显示"未配置 Key"提示，避免用户误以为 AI 问答已启用。
     */
    @GetMapping("/llm-status")
    public R<TenantLlmConfigService.KeyStatus> llmStatus() {
        return R.ok(configService.status());
    }
}
