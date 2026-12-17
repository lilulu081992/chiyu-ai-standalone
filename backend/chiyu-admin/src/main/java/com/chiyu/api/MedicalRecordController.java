package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.clinic.ClinicImportService;
import com.chiyu.clinic.MedicalRecordService;
import com.chiyu.clinic.MedicalRecordService.RecordDetail;
import com.chiyu.common.R;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.dto.ClinicCommands.RecordCommand;
import com.chiyu.dto.ImportCommands.ImportResult;
import com.chiyu.dto.ImportCommands.RecordImportRow;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

/** 电子病历：草稿可改，定稿锁定，作废留痕。 */
@Tag(name = "电子病历")
@RestController
@RequestMapping("/api/v1/clinic/records")
public class MedicalRecordController {

    private final MedicalRecordService service;
    private final ClinicImportService importService;

    public MedicalRecordController(MedicalRecordService service,
                                   ClinicImportService importService) {
        this.service = service;
        this.importService = importService;
    }

    /**
     * 批量导入历史病历。按手机号/姓名匹配已有档案，匹配不到直接报错，不自动建档。
     * dryRun=true 只做逐行校验不写库；导入的病历为草稿，不含收费明细。
     */
    @RequiresPerm(Perm.CLINIC_RECORD_MANAGE)
    @Audited(action = "CLINIC_RECORD_IMPORT", targetType = "MEDICAL_RECORD", note = "电子病历批量导入")
    @PostMapping("/import")
    public R<ImportResult> importBatch(@RequestBody List<RecordImportRow> rows,
                                       @RequestParam(defaultValue = "false") boolean dryRun) {
        return R.ok(importService.importRecords(rows, dryRun));
    }

    @RequiresPerm(Perm.CLINIC_RECORD_VIEW)
    @GetMapping
    public R<List<MedicalRecord>> list(@RequestParam(required = false) Long patientId,
                                       @RequestParam(required = false) String status,
                                       @RequestParam(required = false) String tooth,
                                       @RequestParam(required = false) String keyword,
                                       @RequestParam(required = false) String date) {
        LocalDate visitDate = null;
        if (date != null && !date.isBlank()) {
            try {
                visitDate = LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("就诊日期格式不正确，应为 yyyy-MM-dd");
            }
        }
        return R.ok(service.list(patientId, status, tooth, keyword, visitDate));
    }

    /** 书写病历的常用语候选；字面量路径优先于 /{id}，不会被当成病历 ID 解析。 */
    @RequiresPerm(Perm.CLINIC_RECORD_VIEW)
    @GetMapping("/phrases")
    public R<Map<String, List<String>>> phrases() {
        return R.ok(service.phrases());
    }

    @RequiresPerm(Perm.CLINIC_RECORD_VIEW)
    @GetMapping("/{id}")
    public R<RecordDetail> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @RequiresPerm(Perm.CLINIC_RECORD_MANAGE)
    @Audited(action = "CLINIC_RECORD_CREATE", targetType = "MEDICAL_RECORD")
    @PostMapping
    public R<RecordDetail> create(@RequestBody RecordCommand cmd) {
        return R.ok(service.create(cmd));
    }

    @RequiresPerm(Perm.CLINIC_RECORD_MANAGE)
    @Audited(action = "CLINIC_RECORD_UPDATE", targetType = "MEDICAL_RECORD", targetIdArg = 0)
    @PutMapping("/{id}")
    public R<RecordDetail> update(@PathVariable Long id, @RequestBody RecordCommand cmd) {
        return R.ok(service.update(id, cmd));
    }

    @RequiresPerm(Perm.CLINIC_RECORD_MANAGE)
    @Audited(action = "CLINIC_RECORD_FINALIZE", targetType = "MEDICAL_RECORD", targetIdArg = 0)
    @PostMapping("/{id}/finalize")
    public R<MedicalRecord> finalize(@PathVariable Long id) {
        return R.ok(service.finalize(id));
    }

    @RequiresPerm(Perm.CLINIC_RECORD_MANAGE)
    @Audited(action = "CLINIC_RECORD_VOID", targetType = "MEDICAL_RECORD", targetIdArg = 0)
    @PostMapping("/{id}/void")
    public R<MedicalRecord> voidRecord(@PathVariable Long id) {
        return R.ok(service.voidRecord(id));
    }
}
