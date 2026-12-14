package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.Hotword;
import com.chiyu.dto.VoiceCommands.HitCommand;
import com.chiyu.dto.VoiceCommands.HotwordCommand;
import com.chiyu.dto.VoiceCommands.ImportCommand;
import com.chiyu.voice.VoiceHotwordService;
import com.chiyu.voice.VoiceHotwordService.ImportResult;
import com.chiyu.voice.VoiceHotwordService.VoiceStats;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 语音助手：牙科热词库、联想与命中统计。 */
@Tag(name = "语音助手")
@RestController
@RequestMapping("/api/v1/clinic/voice")
public class VoiceController {

    private final VoiceHotwordService service;

    public VoiceController(VoiceHotwordService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.VOICE_VIEW)
    @GetMapping("/stats")
    public R<VoiceStats> stats() {
        return R.ok(service.stats());
    }

    @RequiresPerm(Perm.VOICE_VIEW)
    @GetMapping("/hotwords")
    public R<List<Hotword>> list(@RequestParam(required = false) String category,
                                 @RequestParam(required = false) String keyword,
                                 @RequestParam(required = false) Boolean enabled) {
        return R.ok(service.list(category, keyword, enabled));
    }

    @RequiresPerm(Perm.VOICE_VIEW)
    @GetMapping("/hotwords/suggest")
    public R<List<Hotword>> suggest(@RequestParam(required = false) String q) {
        return R.ok(service.suggest(q));
    }

    @RequiresPerm(Perm.VOICE_MANAGE)
    @Audited(action = "CLINIC_HOTWORD_CREATE", targetType = "HOTWORD")
    @PostMapping("/hotwords")
    public R<Hotword> create(@RequestBody HotwordCommand cmd) {
        return R.ok(service.create(cmd));
    }

    @RequiresPerm(Perm.VOICE_MANAGE)
    @Audited(action = "CLINIC_HOTWORD_UPDATE", targetType = "HOTWORD", targetIdArg = 0)
    @PutMapping("/hotwords/{id}")
    public R<Hotword> update(@PathVariable Long id, @RequestBody HotwordCommand cmd) {
        return R.ok(service.update(id, cmd));
    }

    @RequiresPerm(Perm.VOICE_MANAGE)
    @Audited(action = "CLINIC_HOTWORD_DELETE", targetType = "HOTWORD", targetIdArg = 0)
    @DeleteMapping("/hotwords/{id}")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    @RequiresPerm(Perm.VOICE_MANAGE)
    @Audited(action = "CLINIC_HOTWORD_IMPORT", targetType = "HOTWORD")
    @PostMapping("/hotwords/import")
    public R<ImportResult> importWords(@RequestBody ImportCommand cmd) {
        return R.ok(service.importWords(cmd));
    }

    @RequiresPerm(Perm.VOICE_VIEW)
    @PostMapping("/hotwords/hit")
    public R<Integer> hit(@RequestBody HitCommand cmd) {
        return R.ok(service.hit(cmd == null ? null : cmd.words()));
    }
}
