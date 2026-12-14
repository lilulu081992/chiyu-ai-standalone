package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.clinic.ClinicImportService;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.clinic.MiniAppPatientLinkService;
import com.chiyu.common.R;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicTag;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.TagCommand;
import com.chiyu.dto.ImportCommands.ImportResult;
import com.chiyu.dto.ImportCommands.PatientImportRow;
import com.chiyu.dto.MiniAppPatientView;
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

/** 门诊患者档案：建档、检索、合并、标签、回收站。作用域恒为当前门店。 */
@Tag(name = "患者档案")
@RestController
@RequestMapping("/api/v1/clinic/patients")
public class ClinicPatientController {

    private final ClinicPatientService service;
    private final MiniAppPatientLinkService linkService;
    private final ClinicImportService importService;

    public ClinicPatientController(ClinicPatientService service,
                                   MiniAppPatientLinkService linkService,
                                   ClinicImportService importService) {
        this.service = service;
        this.linkService = linkService;
        this.importService = importService;
    }

    /**
     * 批量导入患者档案。dryRun=true 只做逐行校验不写库，前端先展示预览再确认导入。
     * 单次上限 200 行，重复手机号跳过而非覆盖，逐行失败不影响其余行。
     */
    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_PATIENT_IMPORT", targetType = "CLINIC_PATIENT", note = "患者档案批量导入")
    @PostMapping("/import")
    public R<ImportResult> importBatch(@RequestBody List<PatientImportRow> rows,
                                       @RequestParam(defaultValue = "false") boolean dryRun) {
        return R.ok(importService.importPatients(rows, dryRun));
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_VIEW)
    @GetMapping
    public R<List<ClinicPatient>> list(@RequestParam(required = false) String keyword,
                                       @RequestParam(required = false) String group,
                                       @RequestParam(required = false) String tag,
                                       @RequestParam(defaultValue = "false") boolean includeDeleted) {
        return R.ok(service.list(keyword, group, tag, includeDeleted));
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_VIEW)
    @GetMapping("/{id}")
    public R<ClinicPatient> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    /**
     * 建档。手机号在门店内默认唯一：重复号码会被拒（40942）并回带已有档案姓名与档案号。
     * 家属共用手机号（孩子用家长号码）确需另建一份时，前端二次确认后带 forceNew=true 重发。
     */
    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_PATIENT_CREATE", targetType = "CLINIC_PATIENT")
    @PostMapping
    public R<ClinicPatient> create(@RequestBody PatientCommand cmd,
                                   @RequestParam(defaultValue = "false") boolean forceNew) {
        return R.ok(service.create(cmd, forceNew));
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_PATIENT_UPDATE", targetType = "CLINIC_PATIENT", targetIdArg = 0)
    @PutMapping("/{id}")
    public R<ClinicPatient> update(@PathVariable Long id, @RequestBody PatientCommand cmd) {
        return R.ok(service.update(id, cmd));
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_PATIENT_MERGE", targetType = "CLINIC_PATIENT", targetIdArg = 0)
    @PostMapping("/{id}/merge")
    public R<ClinicPatient> merge(@PathVariable Long id, @RequestParam Long targetId) {
        return R.ok(service.merge(id, targetId));
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_PATIENT_DELETE", targetType = "CLINIC_PATIENT", targetIdArg = 0)
    @DeleteMapping("/{id}")
    public R<Void> softDelete(@PathVariable Long id) {
        service.softDelete(id);
        return R.ok();
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_PATIENT_RESTORE", targetType = "CLINIC_PATIENT", targetIdArg = 0)
    @PostMapping("/{id}/restore")
    public R<Void> restore(@PathVariable Long id) {
        service.restore(id);
        return R.ok();
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_PATIENT_PURGE", targetType = "CLINIC_PATIENT", targetIdArg = 0)
    @DeleteMapping("/{id}/purge")
    public R<Void> purge(@PathVariable Long id) {
        service.purge(id);
        return R.ok();
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_VIEW)
    @GetMapping("/miniapp/search")
    public R<List<MiniAppPatientView>> searchMiniApp(@RequestParam String keyword) {
        return R.ok(linkService.search(keyword));
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_VIEW)
    @GetMapping("/{id}/miniapp")
    public R<MiniAppPatientView> linkedMiniApp(@PathVariable Long id) {
        return R.ok(linkService.linked(id));
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_PATIENT_BIND_MINIAPP", targetType = "CLINIC_PATIENT", targetIdArg = 0)
    @PostMapping("/{id}/miniapp/bind")
    public R<MiniAppPatientView> bindMiniApp(@PathVariable Long id, @RequestParam Long patientId) {
        return R.ok(linkService.bind(id, patientId));
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @Audited(action = "CLINIC_PATIENT_UNBIND_MINIAPP", targetType = "CLINIC_PATIENT", targetIdArg = 0)
    @PostMapping("/{id}/miniapp/unbind")
    public R<Void> unbindMiniApp(@PathVariable Long id) {
        linkService.unbind(id);
        return R.ok();
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_VIEW)
    @GetMapping("/tags")
    public R<List<ClinicTag>> tags() {
        return R.ok(service.tags());
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @PostMapping("/tags")
    public R<ClinicTag> createTag(@RequestBody TagCommand cmd) {
        return R.ok(service.createTag(cmd));
    }

    @RequiresPerm(Perm.CLINIC_PATIENT_MANAGE)
    @DeleteMapping("/tags/{id}")
    public R<Void> deleteTag(@PathVariable Long id) {
        service.deleteTag(id);
        return R.ok();
    }
}
