package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.clinic.OralExamService;
import com.chiyu.clinic.OralExamService.ExamDetail;
import com.chiyu.common.R;
import com.chiyu.dto.ClinicCommands.OralExamCommand;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 口腔专科检查：整体评估 + 逐牙发现（FDI 牙位）。 */
@Tag(name = "口腔专科检查")
@RestController
@RequestMapping("/api/v1/clinic/oral-exams")
public class OralExamController {

    private final OralExamService service;

    public OralExamController(OralExamService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.CLINIC_RECORD_VIEW)
    @GetMapping
    public R<List<ExamDetail>> list(@RequestParam(required = false) Long patientId,
                                    @RequestParam(required = false) String tooth) {
        return R.ok(service.list(patientId, tooth));
    }

    @RequiresPerm(Perm.CLINIC_RECORD_VIEW)
    @GetMapping("/{id}")
    public R<ExamDetail> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @RequiresPerm(Perm.CLINIC_RECORD_MANAGE)
    @Audited(action = "CLINIC_ORAL_EXAM_CREATE", targetType = "ORAL_EXAM")
    @PostMapping
    public R<ExamDetail> create(@RequestParam Long patientId, @RequestBody OralExamCommand cmd) {
        return R.ok(service.create(patientId, cmd));
    }
}
