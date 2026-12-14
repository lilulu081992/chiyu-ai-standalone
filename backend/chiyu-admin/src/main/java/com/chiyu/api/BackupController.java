package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.backup.BackupService;
import com.chiyu.backup.BackupService.BackupFile;
import com.chiyu.backup.BackupService.BackupStats;
import com.chiyu.backup.BackupService.RestoreResult;
import com.chiyu.common.R;
import com.chiyu.domain.BackupConfig;
import com.chiyu.domain.BackupRecord;
import com.chiyu.dto.BackupCommands.ConfigCommand;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** 备份中心：配置、手动备份、记录、下载、还原。 */
@Tag(name = "备份中心")
@RestController
@RequestMapping("/api/v1/clinic/backup")
public class BackupController {

    private final BackupService service;

    public BackupController(BackupService service) {
        this.service = service;
    }

    private String operator() {
        AuthUser me = AuthContext.require();
        return me.displayName() == null || me.displayName().isBlank() ? me.username() : me.displayName();
    }

    @RequiresPerm(Perm.BACKUP_VIEW)
    @GetMapping("/stats")
    public R<BackupStats> stats() {
        return R.ok(service.stats());
    }

    @RequiresPerm(Perm.BACKUP_VIEW)
    @GetMapping("/config")
    public R<BackupConfig> config() {
        return R.ok(service.config());
    }

    @RequiresPerm(Perm.BACKUP_MANAGE)
    @Audited(action = "CLINIC_BACKUP_CONFIG", targetType = "BACKUP_CONFIG")
    @PutMapping("/config")
    public R<BackupConfig> updateConfig(@RequestBody ConfigCommand cmd) {
        return R.ok(service.updateConfig(cmd));
    }

    @RequiresPerm(Perm.BACKUP_VIEW)
    @GetMapping("/records")
    public R<List<BackupRecord>> records() {
        return R.ok(service.records());
    }

    @RequiresPerm(Perm.BACKUP_MANAGE)
    @Audited(action = "CLINIC_BACKUP_CREATE", targetType = "BACKUP_RECORD")
    @PostMapping("/records")
    public R<BackupRecord> backup() {
        return R.ok(service.backup(operator()));
    }

    @RequiresPerm(Perm.BACKUP_MANAGE)
    @Audited(action = "CLINIC_BACKUP_DELETE", targetType = "BACKUP_RECORD", targetIdArg = 0)
    @DeleteMapping("/records/{id}")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    @RequiresPerm(Perm.BACKUP_VIEW)
    @GetMapping("/records/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable Long id) {
        BackupFile f = service.download(id);
        String fileName = f.record().getFileName() == null ? "backup.json" : f.record().getFileName();
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(fileName, StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentLength(f.bytes().length)
                .body(new ByteArrayResource(f.bytes()));
    }

    @RequiresPerm(Perm.BACKUP_MANAGE)
    @Audited(action = "CLINIC_BACKUP_RESTORE", targetType = "BACKUP_RECORD")
    @PostMapping(value = "/restore", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<RestoreResult> restore(@RequestParam("file") MultipartFile file,
                                    @RequestParam("confirm") String confirm) {
        return R.ok(service.restore(file, confirm, operator()));
    }
}
