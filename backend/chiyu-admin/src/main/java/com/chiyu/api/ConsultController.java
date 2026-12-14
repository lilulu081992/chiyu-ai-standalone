package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.consult.ConsultService;
import com.chiyu.consult.ConsultService.ConsultStats;
import com.chiyu.domain.ConsultMessage;
import com.chiyu.domain.ConsultSession;
import com.chiyu.domain.PatientReferral;
import com.chiyu.dto.ConsultCommands.ConvertCommand;
import com.chiyu.dto.ConsultCommands.ReferralCommand;
import com.chiyu.dto.ConsultCommands.ReferralStatusCommand;
import com.chiyu.dto.ConsultCommands.ReplyCommand;
import com.chiyu.dto.ConsultCommands.SessionCommand;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 咨询与转介：在线咨询接待、转化建档、患者转介奖励。 */
@Tag(name = "咨询与转介")
@RestController
@RequestMapping("/api/v1/clinic/consult")
public class ConsultController {

    private final ConsultService service;

    public ConsultController(ConsultService service) {
        this.service = service;
    }

    private String operator() {
        AuthUser me = AuthContext.require();
        return me.displayName() == null || me.displayName().isBlank() ? me.username() : me.displayName();
    }

    @RequiresPerm(Perm.CONSULT_VIEW)
    @GetMapping("/stats")
    public R<ConsultStats> stats() {
        return R.ok(service.stats());
    }

    @RequiresPerm(Perm.CONSULT_VIEW)
    @GetMapping("/sessions")
    public R<List<ConsultSession>> sessions(@RequestParam(required = false) String status,
                                            @RequestParam(required = false) String keyword) {
        return R.ok(service.sessions(status, keyword));
    }

    @RequiresPerm(Perm.CONSULT_VIEW)
    @GetMapping("/sessions/{id}/messages")
    public R<List<ConsultMessage>> messages(@PathVariable Long id) {
        return R.ok(service.messages(id));
    }

    @RequiresPerm(Perm.CONSULT_MANAGE)
    @Audited(action = "CLINIC_CONSULT_CREATE", targetType = "CONSULT_SESSION")
    @PostMapping("/sessions")
    public R<ConsultSession> createSession(@RequestBody SessionCommand cmd) {
        return R.ok(service.createSession(cmd, operator()));
    }

    @RequiresPerm(Perm.CONSULT_MANAGE)
    @Audited(action = "CLINIC_CONSULT_CLAIM", targetType = "CONSULT_SESSION", targetIdArg = 0)
    @PostMapping("/sessions/{id}/claim")
    public R<ConsultSession> claim(@PathVariable Long id) {
        return R.ok(service.claim(id, operator()));
    }

    @RequiresPerm(Perm.CONSULT_MANAGE)
    @Audited(action = "CLINIC_CONSULT_REPLY", targetType = "CONSULT_SESSION", targetIdArg = 0)
    @PostMapping("/sessions/{id}/messages")
    public R<ConsultSession> reply(@PathVariable Long id, @RequestBody ReplyCommand cmd) {
        return R.ok(service.reply(id, cmd == null ? null : cmd.content(), operator()));
    }

    @RequiresPerm(Perm.CONSULT_MANAGE)
    @Audited(action = "CLINIC_CONSULT_CONVERT", targetType = "CONSULT_SESSION", targetIdArg = 0)
    @PostMapping("/sessions/{id}/convert")
    public R<ConsultSession> convert(@PathVariable Long id, @RequestBody(required = false) ConvertCommand cmd) {
        return R.ok(service.convert(id, cmd, operator()));
    }

    @RequiresPerm(Perm.CONSULT_MANAGE)
    @Audited(action = "CLINIC_CONSULT_CLOSE", targetType = "CONSULT_SESSION", targetIdArg = 0)
    @PostMapping("/sessions/{id}/close")
    public R<ConsultSession> close(@PathVariable Long id, @RequestBody(required = false) ReplyCommand cmd) {
        return R.ok(service.close(id, cmd == null ? null : cmd.content(), operator()));
    }

    @RequiresPerm(Perm.CONSULT_MANAGE)
    @Audited(action = "CLINIC_CONSULT_INVALID", targetType = "CONSULT_SESSION", targetIdArg = 0)
    @PostMapping("/sessions/{id}/invalid")
    public R<ConsultSession> invalid(@PathVariable Long id, @RequestBody(required = false) ReplyCommand cmd) {
        return R.ok(service.invalid(id, cmd == null ? null : cmd.content(), operator()));
    }

    @RequiresPerm(Perm.CONSULT_VIEW)
    @GetMapping("/referrals")
    public R<List<PatientReferral>> referrals(@RequestParam(required = false) String status,
                                              @RequestParam(required = false) String keyword) {
        return R.ok(service.referrals(status, keyword));
    }

    @RequiresPerm(Perm.CONSULT_MANAGE)
    @Audited(action = "CLINIC_REFERRAL_CREATE", targetType = "PATIENT_REFERRAL")
    @PostMapping("/referrals")
    public R<PatientReferral> createReferral(@RequestBody ReferralCommand cmd) {
        return R.ok(service.createReferral(cmd, operator()));
    }

    @RequiresPerm(Perm.CONSULT_MANAGE)
    @Audited(action = "CLINIC_REFERRAL_STATUS", targetType = "PATIENT_REFERRAL", targetIdArg = 0)
    @PostMapping("/referrals/{id}/status")
    public R<PatientReferral> updateReferral(@PathVariable Long id,
                                             @RequestBody ReferralStatusCommand cmd) {
        return R.ok(service.updateReferral(id, cmd, operator()));
    }

    @RequiresPerm(Perm.CONSULT_MANAGE)
    @Audited(action = "CLINIC_REFERRAL_REWARD", targetType = "PATIENT_REFERRAL", targetIdArg = 0)
    @PostMapping("/referrals/{id}/reward")
    public R<PatientReferral> retryReward(@PathVariable Long id) {
        return R.ok(service.retryReward(id, operator()));
    }
}
