package com.chiyu.api;

import com.chiyu.appointment.AppointmentService;
import com.chiyu.call.CallSessionService;
import com.chiyu.common.BizException;
import com.chiyu.common.R;
import com.chiyu.dialogue.DialogueEngine;
import com.chiyu.dialogue.DialogueReply;
import com.chiyu.domain.CallSession;
import com.chiyu.dto.PatientRequests;
import com.chiyu.dto.TurnResponse;
import com.chiyu.merchant.ServiceGuard;
import com.chiyu.patient.PatientAuthSupport;
import com.chiyu.patient.PatientStoreGuard;
import com.chiyu.repository.CallSessionMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

/**
 * 患者在线咨询：复用电话场景的对话引擎，只是把音频换成了文字。
 * <p>
 * 会话仍落在 call_session，用量照常计入——对商户来说，一次文字咨询与一次来电
 * 消耗的是同一套服务，计费口径不能有两套。
 * 对话里成功预约后，会把预约归属补到当前患者，保证"我的预约"能看到。
 */
@Tag(name = "患者端-在线咨询", description = "复用 AI 对话引擎的文字咨询")
@RestController
@RequestMapping("/api/v1/public/patient/chat")
public class PatientChatController {

    private final CallSessionMapper sessionMapper;
    private final CallSessionService callSessionService;
    private final DialogueEngine dialogueEngine;
    private final AppointmentService appointmentService;
    private final ServiceGuard serviceGuard;
    private final PatientAuthSupport authSupport;
    private final PatientStoreGuard storeGuard;

    public PatientChatController(CallSessionMapper sessionMapper,
                                 CallSessionService callSessionService,
                                 DialogueEngine dialogueEngine,
                                 AppointmentService appointmentService,
                                 ServiceGuard serviceGuard,
                                 PatientAuthSupport authSupport,
                                 PatientStoreGuard storeGuard) {
        this.sessionMapper = sessionMapper;
        this.callSessionService = callSessionService;
        this.dialogueEngine = dialogueEngine;
        this.appointmentService = appointmentService;
        this.serviceGuard = serviceGuard;
        this.authSupport = authSupport;
        this.storeGuard = storeGuard;
    }

    @Operation(summary = "开始咨询", description = "创建会话并返回 AI 开场白")
    @PostMapping("/sessions")
    public R<TurnResponse> open(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody(required = false) PatientRequests.ChatOpen req) {
        authSupport.requirePatientId(authorization);
        if (req == null || req.storeId() == null) {
            throw new BizException("请先选择门店");
        }
        return storeGuard.call(req.storeId(), () -> {
            serviceGuard.assertAvailable(req.storeId());
            CallSession session = callSessionService.open(req.storeId(), null, 1);
            return R.ok(toResponse(session.getId(), dialogueEngine.welcome(session)));
        });
    }

    @Operation(summary = "发送一条消息", description = "返回 AI 应答；若本轮完成预约，自动归属到当前患者")
    @PostMapping("/sessions/{sessionId}/turns")
    public R<TurnResponse> turn(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long sessionId,
            @RequestBody(required = false) PatientRequests.ChatTurn req) {
        Long patientId = authSupport.requirePatientId(authorization);
        if (req == null || req.storeId() == null) {
            throw new BizException("请先选择门店");
        }
        if (req.text() == null || req.text().isBlank()) {
            throw new BizException("消息内容不能为空");
        }
        return storeGuard.call(req.storeId(), () -> {
            CallSession session = sessionMapper.selectById(sessionId);
            if (session == null || !Objects.equals(session.getTenantId(), req.storeId())) {
                throw new BizException(404, "会话不存在");
            }
            if ("ENDED".equals(session.getStatus())) {
                throw new BizException("会话已结束");
            }
            DialogueReply reply = dialogueEngine.handle(sessionId, req.text());
            appointmentService.attachPatient(reply.appointmentId(), patientId);
            return R.ok(toResponse(sessionId, reply));
        });
    }

    private TurnResponse toResponse(Long sessionId, DialogueReply reply) {
        return new TurnResponse(sessionId, reply.reply(), reply.intent().name(),
                reply.state().name(), reply.slots(), reply.appointmentId(),
                reply.needTransfer(), reply.source());
    }
}
