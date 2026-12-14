package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.clinic.ConsentService;
import com.chiyu.common.R;
import com.chiyu.domain.ConsentDocument;
import com.chiyu.domain.ConsentTemplate;
import com.chiyu.dto.ClinicCommands.ConsentSignCommand;
import com.chiyu.dto.ClinicCommands.ConsentTemplateCommand;
import com.chiyu.dto.ClinicCommands.ConsentVoidCommand;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 知情同意书：模板库 + 签署快照 + 作废留痕。 */
@Tag(name = "知情同意书")
@RestController
@RequestMapping("/api/v1/clinic/consents")
public class ConsentController {

    private final ConsentService service;

    public ConsentController(ConsentService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.CLINIC_CONSENT_VIEW)
    @GetMapping("/templates")
    public R<List<ConsentTemplate>> templates() {
        return R.ok(service.templates());
    }

    @RequiresPerm(Perm.CLINIC_CONSENT_MANAGE)
    @Audited(action = "CLINIC_CONSENT_TEMPLATE_CREATE", targetType = "CONSENT_TEMPLATE")
    @PostMapping("/templates")
    public R<ConsentTemplate> createTemplate(@RequestBody ConsentTemplateCommand cmd) {
        return R.ok(service.createTemplate(cmd));
    }

    @RequiresPerm(Perm.CLINIC_CONSENT_MANAGE)
    @Audited(action = "CLINIC_CONSENT_TEMPLATE_DISABLE", targetType = "CONSENT_TEMPLATE", targetIdArg = 0)
    @PostMapping("/templates/{id}/disable")
    public R<ConsentTemplate> disableTemplate(@PathVariable Long id) {
        return R.ok(service.disableTemplate(id));
    }

    @RequiresPerm(Perm.CLINIC_CONSENT_VIEW)
    @GetMapping("/documents")
    public R<List<ConsentDocument>> documents(@RequestParam Long patientId) {
        return R.ok(service.documents(patientId));
    }

    @RequiresPerm(Perm.CLINIC_CONSENT_VIEW)
    @GetMapping("/documents/{id}")
    public R<ConsentDocument> documentDetail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @RequiresPerm(Perm.CLINIC_CONSENT_MANAGE)
    @Audited(action = "CLINIC_CONSENT_SIGN", targetType = "CONSENT_DOCUMENT")
    @PostMapping("/documents/sign")
    public R<ConsentDocument> sign(@RequestBody ConsentSignCommand cmd) {
        return R.ok(service.sign(cmd));
    }

    /**
     * 作废必须写原因（医疗文书留痕要求）。请求体设为非必填，
     * 这样漏传 body 时走业务校验拿到「作废原因不能为空」的 400，
     * 而不是在参数绑定阶段就抛异常、调用方只看到一句笼统的格式错误。
     */
    @RequiresPerm(Perm.CLINIC_CONSENT_MANAGE)
    @Audited(action = "CLINIC_CONSENT_VOID", targetType = "CONSENT_DOCUMENT", targetIdArg = 0)
    @PostMapping("/documents/{id}/void")
    public R<ConsentDocument> voidDocument(@PathVariable Long id,
                                           @RequestBody(required = false) ConsentVoidCommand cmd) {
        return R.ok(service.voidDocument(id, cmd == null ? null : cmd.reason()));
    }
}
