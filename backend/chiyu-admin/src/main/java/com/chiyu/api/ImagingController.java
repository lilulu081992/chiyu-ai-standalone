package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.ImagingAnnotation;
import com.chiyu.domain.ImagingReport;
import com.chiyu.dto.ImagingCommands.AnnotationBatch;
import com.chiyu.dto.ImagingCommands.ReportCommand;
import com.chiyu.imaging.ImagingService;
import com.chiyu.imaging.ImagingService.ImagingStats;
import com.chiyu.imaging.ImagingService.StudyDetail;
import com.chiyu.imaging.ImagingService.StudyView;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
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

import java.time.LocalDate;
import java.util.List;

/** 影像中心：影像归档、阅片标注、诊断报告。 */
@Tag(name = "影像中心")
@RestController
@RequestMapping("/api/v1/clinic/imaging")
public class ImagingController {

    private final ImagingService service;

    public ImagingController(ImagingService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.IMAGING_VIEW)
    @GetMapping("/studies")
    public R<List<StudyView>> list(
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return R.ok(service.list(patientId, type, status, keyword, from, to));
    }

    @RequiresPerm(Perm.IMAGING_VIEW)
    @GetMapping("/stats")
    public R<ImagingStats> stats() {
        return R.ok(service.stats());
    }

    @RequiresPerm(Perm.IMAGING_VIEW)
    @GetMapping("/studies/{id}")
    public R<StudyDetail> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @RequiresPerm(Perm.IMAGING_MANAGE)
    @Audited(action = "CLINIC_IMAGING_UPLOAD", targetType = "IMAGING_STUDY")
    @PostMapping(value = "/studies", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<StudyDetail> create(@RequestParam("file") MultipartFile file,
                                 @RequestParam("patientId") Long patientId,
                                 @RequestParam(required = false) Long recordId,
                                 @RequestParam(required = false) String type,
                                 @RequestParam(required = false)
                                 @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate shotDate,
                                 @RequestParam(required = false) String bodyPart,
                                 @RequestParam(required = false) String device,
                                 @RequestParam(required = false) String remark) {
        return R.ok(service.create(patientId, recordId, file, type, shotDate, bodyPart, device, remark));
    }

    @RequiresPerm(Perm.IMAGING_MANAGE)
    @Audited(action = "CLINIC_IMAGING_DELETE", targetType = "IMAGING_STUDY", targetIdArg = 0)
    @DeleteMapping("/studies/{id}")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    @RequiresPerm(Perm.IMAGING_VIEW)
    @GetMapping("/studies/{id}/annotations")
    public R<List<ImagingAnnotation>> annotations(@PathVariable Long id) {
        return R.ok(service.annotations(id));
    }

    @RequiresPerm(Perm.IMAGING_MANAGE)
    @Audited(action = "CLINIC_IMAGING_ANNOTATE", targetType = "IMAGING_STUDY", targetIdArg = 0)
    @PutMapping("/studies/{id}/annotations")
    public R<List<ImagingAnnotation>> saveAnnotations(@PathVariable Long id,
                                                      @RequestBody AnnotationBatch batch) {
        return R.ok(service.saveAnnotations(id, batch));
    }

    @RequiresPerm(Perm.IMAGING_VIEW)
    @GetMapping("/studies/{id}/report")
    public R<ImagingReport> report(@PathVariable Long id) {
        return R.ok(service.detail(id).report());
    }

    @RequiresPerm(Perm.IMAGING_MANAGE)
    @Audited(action = "CLINIC_IMAGING_REPORT", targetType = "IMAGING_STUDY", targetIdArg = 0)
    @PutMapping("/studies/{id}/report")
    public R<ImagingReport> saveReport(@PathVariable Long id, @RequestBody ReportCommand cmd) {
        return R.ok(service.saveReport(id, cmd));
    }
}
