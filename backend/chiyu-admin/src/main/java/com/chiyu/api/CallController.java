package com.chiyu.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.call.CallSessionService;
import com.chiyu.callcontrol.CallControlProvider;
import com.chiyu.common.BizException;
import com.chiyu.common.R;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.dialogue.DialogueEngine;
import com.chiyu.dialogue.DialogueReply;
import com.chiyu.domain.CallSession;
import com.chiyu.dto.CreateSessionRequest;
import com.chiyu.dto.TurnRequest;
import com.chiyu.dto.TurnResponse;
import com.chiyu.merchant.ServiceGuard;
import com.chiyu.repository.CallSessionMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 通话会话接口。
 * <p>
 * 这组接口模拟一通真实来电的完整生命周期：接入 → 多轮对话 → 转人工或预约成功 → 挂机。
 * 接真实线路时，网关层把语音流翻译成这里的 turn 调用，本层不用改。
 */
@Tag(name = "通话会话", description = "来电建立、对话推进、转人工、挂机")
@RestController
@RequestMapping("/api/v1/calls")
public class CallController {

    private final CallSessionMapper sessionMapper;
    private final DialogueEngine dialogueEngine;
    private final CallControlProvider callControl;
    private final CallSessionService callSessionService;
    private final ServiceGuard serviceGuard;

    public CallController(CallSessionMapper sessionMapper,
                          DialogueEngine dialogueEngine,
                          CallControlProvider callControl,
                          CallSessionService callSessionService,
                          ServiceGuard serviceGuard) {
        this.sessionMapper = sessionMapper;
        this.dialogueEngine = dialogueEngine;
        this.callControl = callControl;
        this.callSessionService = callSessionService;
        this.serviceGuard = serviceGuard;
    }

    @Operation(summary = "建立通话会话", description = "返回会话 ID 与开场告知语。患者一接通就会听到这句话")
    @PostMapping("/sessions")
    public R<TurnResponse> create(@RequestBody(required = false) CreateSessionRequest req) {
        Long tenantId = TenantContext.require();
        // 服务期校验必须在建会话之前：到期、模块关闭或额度用尽的门店不接智能电话，
        // 同时把呼叫转移关掉，让患者直接打到门店原号码
        serviceGuard.assertCallAvailable(tenantId, req == null || req.direction() == null ? 1 : req.direction());
        String caller = req == null ? null : req.callerNumber();

        CallSession session = callSessionService.open(tenantId, caller,
                req == null ? null : req.direction());

        DialogueReply welcome = dialogueEngine.welcome(session);
        return R.ok(new TurnResponse(session.getId(), welcome.reply(), welcome.intent().name(),
                welcome.state().name(), welcome.slots(), null, false, welcome.source()));
    }

    @Operation(summary = "提交一轮用户话语", description = "返回机器人应答、意图、状态、槽位与是否需转人工")
    @PostMapping("/sessions/{sessionId}/turns")
    public R<TurnResponse> turn(@PathVariable Long sessionId, @RequestBody TurnRequest req) {
        if (req == null || req.text() == null || req.text().isBlank()) {
            throw new BizException("对话内容不能为空");
        }
        CallSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BizException(404, "会话不存在");
        }
        if ("ENDED".equals(session.getStatus())) {
            throw new BizException("会话已结束");
        }

        DialogueReply reply = dialogueEngine.handle(sessionId, req.text());
        return R.ok(new TurnResponse(sessionId, reply.reply(), reply.intent().name(),
                reply.state().name(), reply.slots(), reply.appointmentId(),
                reply.needTransfer(), reply.source()));
    }

    @Operation(summary = "主动转人工", description = "不依赖对话判断，直接转接前台，附带已收集信息摘要")
    @PostMapping("/sessions/{sessionId}/transfer")
    public R<String> transfer(@PathVariable Long sessionId, @RequestParam(required = false) String reason) {
        CallSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BizException(404, "会话不存在");
        }
        String why = reason == null || reason.isBlank() ? "运营人员手动转接" : reason;
        String summary = session.getSummary() == null
                ? "来电 " + session.getCallerMasked() + "；" + why
                : session.getSummary();

        CallControlProvider.TransferResult result = callControl.transferToHuman(sessionId, summary);
        callSessionService.markTransferred(TenantContext.require(), sessionId, why, summary);

        return result.success() ? R.ok("已转接前台") : R.fail(500, result.message());
    }

    @Operation(summary = "挂机", description = "记录通话时长与用量，会话置为已结束")
    @PostMapping("/sessions/{sessionId}/hangup")
    public R<CallSession> hangup(@PathVariable Long sessionId) {
        return R.ok(callSessionService.end(sessionId));
    }

    @Operation(summary = "会话详情", description = "含状态、意图、槽位、预约结果与降级级别")
    @GetMapping("/sessions/{sessionId}")
    public R<CallSession> detail(@PathVariable Long sessionId) {
        CallSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BizException(404, "会话不存在");
        }
        return R.ok(session);
    }

    @Operation(summary = "最近通话", description = "默认最近 20 通")
    @GetMapping("/sessions")
    public R<List<CallSession>> recent(@RequestParam(defaultValue = "20") int limit) {
        // R6-P1-14：limit 越界（负数/超大值）直接 400，不再静默夹取成 1 条或 200 条
        if (limit < 1 || limit > 200) {
            throw new com.chiyu.common.BizException(400, "limit 取值范围 1–200，当前为 " + limit);
        }
        return R.ok(sessionMapper.selectList(
                new LambdaQueryWrapper<CallSession>()
                        .orderByDesc(CallSession::getStartTime)
                        .last("LIMIT " + limit)));
    }
}
