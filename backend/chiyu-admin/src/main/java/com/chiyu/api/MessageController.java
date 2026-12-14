package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.MessageRecord;
import com.chiyu.domain.MessageTemplate;
import com.chiyu.dto.MessageCommands.SendCommand;
import com.chiyu.dto.MessageCommands.TemplateCommand;
import com.chiyu.message.MessageService;
import com.chiyu.message.MessageService.MessageStats;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** 消息触达：模板、群发、记录、重发。 */
@Tag(name = "消息触达")
@RestController
@RequestMapping("/api/v1/clinic/message")
public class MessageController {

    private final MessageService service;

    public MessageController(MessageService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.MESSAGE_VIEW)
    @GetMapping("/stats")
    public R<MessageStats> stats() {
        return R.ok(service.stats());
    }

    @RequiresPerm(Perm.MESSAGE_VIEW)
    @GetMapping("/templates")
    public R<List<MessageTemplate>> templates() {
        return R.ok(service.templates());
    }

    @RequiresPerm(Perm.MESSAGE_MANAGE)
    @Audited(action = "CLINIC_MESSAGE_TEMPLATE", targetType = "MESSAGE_TEMPLATE")
    @PostMapping("/templates")
    public R<MessageTemplate> addTemplate(@RequestBody TemplateCommand cmd) {
        return R.ok(service.addTemplate(cmd));
    }

    @RequiresPerm(Perm.MESSAGE_MANAGE)
    @Audited(action = "CLINIC_MESSAGE_TEMPLATE_UPDATE", targetType = "MESSAGE_TEMPLATE", targetIdArg = 0)
    @PutMapping("/templates/{id}")
    public R<MessageTemplate> updateTemplate(@PathVariable Long id, @RequestBody TemplateCommand cmd) {
        return R.ok(service.updateTemplate(id, cmd));
    }

    @RequiresPerm(Perm.MESSAGE_MANAGE)
    @Audited(action = "CLINIC_MESSAGE_TEMPLATE_DISABLE", targetType = "MESSAGE_TEMPLATE", targetIdArg = 0)
    @DeleteMapping("/templates/{id}")
    public R<Void> disableTemplate(@PathVariable Long id) {
        service.disableTemplate(id);
        return R.ok();
    }

    @RequiresPerm(Perm.MESSAGE_VIEW)
    @GetMapping("/records")
    public R<List<MessageRecord>> records(
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return R.ok(service.records(patientId, channel, status, keyword, from, to));
    }

    @RequiresPerm(Perm.MESSAGE_MANAGE)
    @Audited(action = "CLINIC_MESSAGE_SEND", targetType = "MESSAGE_RECORD")
    @PostMapping("/send")
    public R<List<MessageRecord>> send(@RequestBody SendCommand cmd) {
        return R.ok(service.send(cmd));
    }

    @RequiresPerm(Perm.MESSAGE_MANAGE)
    @Audited(action = "CLINIC_MESSAGE_RESEND", targetType = "MESSAGE_RECORD", targetIdArg = 0)
    @PostMapping("/records/{id}/resend")
    public R<MessageRecord> resend(@PathVariable Long id) {
        return R.ok(service.resend(id));
    }

    @RequiresPerm(Perm.MESSAGE_MANAGE)
    @Audited(action = "CLINIC_MESSAGE_READ", targetType = "MESSAGE_RECORD", targetIdArg = 0)
    @PutMapping("/records/{id}/read")
    public R<Void> markRead(@PathVariable Long id) {
        service.markRead(id);
        return R.ok();
    }
}
