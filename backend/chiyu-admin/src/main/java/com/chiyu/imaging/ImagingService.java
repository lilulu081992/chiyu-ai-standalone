package com.chiyu.imaging;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.clinic.AttachmentService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ImagingAnnotation;
import com.chiyu.domain.ImagingReport;
import com.chiyu.domain.ImagingStudy;
import com.chiyu.domain.RecordAttachment;
import com.chiyu.dto.ImagingCommands.AnnotationBatch;
import com.chiyu.dto.ImagingCommands.AnnotationCommand;
import com.chiyu.dto.ImagingCommands.ReportCommand;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.ImagingAnnotationMapper;
import com.chiyu.repository.ImagingReportMapper;
import com.chiyu.repository.ImagingStudyMapper;
import com.chiyu.repository.RecordAttachmentMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 影像中心。
 * <p>
 * 由「智齿云口腔管理系统」的影像模块改造而来，保留它真正在用的三件事：
 * 影像归档、阅片标注、诊断报告；舍弃了原系统的本地文件目录与明文令牌，
 * 文件统一走 {@link AttachmentService}（对象存储 + 按权限取流 + 服务端嗅探类型）。
 * <p>
 * 与源系统的差异（有意为之）：
 * <ul>
 *   <li>标注按检查单存，不再按「图片指纹」猜归属；</li>
 *   <li>报告挂在检查单上并有草稿/定稿状态，定稿才把片子从「待出报告」移走；</li>
 *   <li>AI 影像推理依赖外部模型，本系统未接入时只保留医生结论，不做假结果。</li>
 * </ul>
 */
@Service
public class ImagingService {

    /** 影像类型，与前端下拉一一对应 */
    private static final Set<String> TYPES = Set.of(
            "PANORAMIC", "CEPH", "INTRAORAL", "PERIAPICAL", "CBCT", "OTHER");

    private static final Set<String> ANNO_TYPES = Set.of("TEXT", "DISTANCE", "RECT");

    /** 单张片子最多 200 条标注，防止误触或脚本刷爆表 */
    private static final int MAX_ANNOTATIONS = 200;

    private static final int MAX_LABEL = 200;
    private static final int MAX_DATA_JSON = 4000;
    private static final int MAX_REPORT_TEXT = 4000;
    private static final int MAX_LIST = 300;

    private final ImagingStudyMapper studyMapper;
    private final ImagingAnnotationMapper annotationMapper;
    private final ImagingReportMapper reportMapper;
    private final RecordAttachmentMapper attachmentMapper;
    private final ClinicPatientMapper patientMapper;
    private final AttachmentService attachmentService;

    public ImagingService(ImagingStudyMapper studyMapper,
                          ImagingAnnotationMapper annotationMapper,
                          ImagingReportMapper reportMapper,
                          RecordAttachmentMapper attachmentMapper,
                          ClinicPatientMapper patientMapper,
                          AttachmentService attachmentService) {
        this.studyMapper = studyMapper;
        this.annotationMapper = annotationMapper;
        this.reportMapper = reportMapper;
        this.attachmentMapper = attachmentMapper;
        this.patientMapper = patientMapper;
        this.attachmentService = attachmentService;
    }

    /** 列表行：检查单 + 患者 + 文件 + 报告状态，一次查完，前端不用再逐个补数据。 */
    public record StudyView(Long id, Long clinicPatientId, String patientName, String chartNo,
                            String imageType, LocalDate shotDate, String bodyPart, String device,
                            String remark, String status, Long attachmentId, String fileName,
                            String contentType, Long sizeBytes, LocalDateTime uploadedAt,
                            boolean reportFinal, String reportDoctor, LocalDateTime reportedAt) {
    }

    public record StudyDetail(StudyView study, List<ImagingAnnotation> annotations, ImagingReport report) {
    }

    public record ImagingStats(long total, long reported, long waiting, long monthNew) {
    }

    public List<StudyView> list(Long patientId, String imageType, String status, String keyword,
                                LocalDate from, LocalDate to) {
        LambdaQueryWrapper<ImagingStudy> w = new LambdaQueryWrapper<ImagingStudy>()
                .eq(ImagingStudy::getDeleted, 0)
                .eq(patientId != null, ImagingStudy::getClinicPatientId, patientId)
                .eq(imageType != null, ImagingStudy::getImageType, normalizeTypeOrNull(imageType))
                .eq(status != null, ImagingStudy::getStatus, normalizeStatusOrNull(status))
                .ge(from != null, ImagingStudy::getShotDate, from)
                .le(to != null, ImagingStudy::getShotDate, to)
                .orderByDesc(ImagingStudy::getShotDate)
                .orderByDesc(ImagingStudy::getCreatedAt)
                .last("LIMIT " + MAX_LIST);

        String kw = trimToNull(keyword);
        if (kw != null) {
            List<Long> patientIds = patientMapper.selectList(new LambdaQueryWrapper<ClinicPatient>()
                            .eq(ClinicPatient::getDeleted, 0)
                            .and(q -> q.like(ClinicPatient::getName, kw)
                                    .or().like(ClinicPatient::getChartNo, kw)
                                    .or().like(ClinicPatient::getPhone, kw))
                            .last("LIMIT 200"))
                    .stream().map(ClinicPatient::getId).collect(Collectors.toList());
            if (patientIds.isEmpty()) {
                return List.of();
            }
            w.in(ImagingStudy::getClinicPatientId, patientIds);
        }

        List<ImagingStudy> studies = studyMapper.selectList(w);
        return toViews(studies);
    }

    public ImagingStats stats() {
        List<ImagingStudy> all = studyMapper.selectList(new LambdaQueryWrapper<ImagingStudy>()
                .eq(ImagingStudy::getDeleted, 0)
                .select(ImagingStudy::getId, ImagingStudy::getStatus, ImagingStudy::getCreatedAt));
        LocalDate monthStart = YearMonth.now().atDay(1);
        long reported = all.stream().filter(s -> "REPORTED".equals(s.getStatus())).count();
        long monthNew = all.stream()
                .filter(s -> s.getCreatedAt() != null && !s.getCreatedAt().toLocalDate().isBefore(monthStart))
                .count();
        return new ImagingStats(all.size(), reported, all.size() - reported, monthNew);
    }

    public StudyDetail detail(Long id) {
        ImagingStudy study = mustExist(id);
        StudyView view = toViews(List.of(study)).get(0);
        List<ImagingAnnotation> annos = annotations(id);
        ImagingReport report = reportMapper.selectOne(new LambdaQueryWrapper<ImagingReport>()
                .eq(ImagingReport::getStudyId, id).last("LIMIT 1"));
        return new StudyDetail(view, annos, report);
    }

    @Transactional
    public StudyDetail create(Long patientId, Long recordId, MultipartFile file, String imageType,
                              LocalDate shotDate, String bodyPart, String device, String remark) {
        ClinicPatient patient = requirePatient(patientId);
        String type = normalizeType(imageType);
        String category = attachmentCategory(type);
        AttachmentService.AttachmentView uploaded =
                attachmentService.upload(file, patient.getId(), recordId, category);

        ImagingStudy study = new ImagingStudy();
        study.setTenantId(patient.getTenantId() != null ? patient.getTenantId() : TenantContext.require());
        study.setClinicPatientId(patient.getId());
        study.setRecordId(recordId);
        study.setAttachmentId(uploaded.id());
        study.setImageType(type);
        study.setShotDate(shotDate == null ? LocalDate.now() : shotDate);
        study.setBodyPart(text(bodyPart, "拍摄部位", 64));
        study.setDevice(text(device, "拍摄设备", 64));
        study.setRemark(text(remark, "备注", 255));
        study.setStatus("WAITING");
        study.setDeleted(0);
        study.setCreatedBy(currentOperator());
        study.setCreatedAt(LocalDateTime.now());
        study.setUpdatedAt(study.getCreatedAt());
        studyMapper.insert(study);
        return detail(study.getId());
    }

    /** 删除检查单：片子与检查单一起软删，标注与报告保留用于追溯。 */
    @Transactional
    public void delete(Long id) {
        ImagingStudy study = mustExist(id);
        study.setDeleted(1);
        study.setUpdatedAt(LocalDateTime.now());
        studyMapper.updateById(study);
        try {
            attachmentService.delete(study.getAttachmentId());
        } catch (BizException e) {
            // 附件已被人从病历页删掉：检查单照样删，不因此卡住
        }
    }

    public List<ImagingAnnotation> annotations(Long studyId) {
        return annotationMapper.selectList(new LambdaQueryWrapper<ImagingAnnotation>()
                .eq(ImagingAnnotation::getStudyId, studyId)
                .orderByAsc(ImagingAnnotation::getCreatedAt));
    }

    /** 整份覆盖：前端「保存标注」= 当前画布上的全部标注。 */
    @Transactional
    public List<ImagingAnnotation> saveAnnotations(Long studyId, AnnotationBatch batch) {
        mustExist(studyId);
        List<AnnotationCommand> commands = batch == null || batch.annos() == null ? List.of() : batch.annos();
        if (commands.size() > MAX_ANNOTATIONS) {
            throw new BizException(400, "单张影像最多 " + MAX_ANNOTATIONS + " 条标注");
        }
        annotationMapper.delete(new LambdaQueryWrapper<ImagingAnnotation>()
                .eq(ImagingAnnotation::getStudyId, studyId));
        LocalDateTime now = LocalDateTime.now();
        String operator = currentOperator();
        for (AnnotationCommand c : commands) {
            String type = trimToNull(c.annoType());
            if (type == null || !ANNO_TYPES.contains(type.toUpperCase(Locale.ROOT))) {
                throw new BizException(400, "标注类型只支持 TEXT / DISTANCE / RECT");
            }
            String data = trimToNull(c.dataJson());
            if (data == null) {
                throw new BizException(400, "标注缺少坐标数据");
            }
            if (data.length() > MAX_DATA_JSON) {
                throw new BizException(400, "单条标注坐标数据过长");
            }
            ImagingAnnotation a = new ImagingAnnotation();
            a.setTenantId(TenantContext.require());
            a.setStudyId(studyId);
            a.setAnnoType(type.toUpperCase(Locale.ROOT));
            a.setLabel(text(c.label(), "标注文字", MAX_LABEL));
            a.setDataJson(data);
            a.setColor(normalizeColor(c.color()));
            a.setCreatedBy(operator);
            a.setCreatedAt(now);
            annotationMapper.insert(a);
        }
        return annotations(studyId);
    }

    @Transactional
    public ImagingReport saveReport(Long studyId, ReportCommand cmd) {
        ImagingStudy study = mustExist(studyId);
        if (cmd == null) {
            throw new BizException(400, "缺少报告内容");
        }
        boolean doFinalize = Boolean.TRUE.equals(cmd.finalized());
        String findings = reportText(cmd.findings(), "检查所见");
        String conclusion = reportText(cmd.conclusion(), "诊断意见");
        if (doFinalize && conclusion == null) {
            throw new BizException(400, "定稿前必须填写诊断意见");
        }
        LocalDateTime now = LocalDateTime.now();
        ImagingReport report = reportMapper.selectOne(new LambdaQueryWrapper<ImagingReport>()
                .eq(ImagingReport::getStudyId, studyId).last("LIMIT 1"));
        if (report == null) {
            report = new ImagingReport();
            report.setTenantId(study.getTenantId());
            report.setStudyId(studyId);
            report.setClinicPatientId(study.getClinicPatientId());
            report.setCreatedBy(currentOperator());
            report.setCreatedAt(now);
        }
        report.setFindings(findings);
        report.setConclusion(conclusion);
        report.setSuggestion(reportText(cmd.suggestion(), "处理建议"));
        report.setReportDoctor(text(cmd.reportDoctor(), "报告医生", 64));
        report.setStatus(doFinalize ? "FINAL" : "DRAFT");
        report.setReportedAt(doFinalize ? now : null);
        report.setUpdatedAt(now);
        if (report.getId() == null) {
            reportMapper.insert(report);
        } else {
            reportMapper.updateById(report);
        }

        study.setStatus(doFinalize ? "REPORTED" : "WAITING");
        study.setUpdatedAt(now);
        studyMapper.updateById(study);
        return report;
    }

    // ---------------------------------------------------------------- 内部工具

    private List<StudyView> toViews(List<ImagingStudy> studies) {
        if (studies.isEmpty()) {
            return List.of();
        }
        List<Long> patientIds = studies.stream().map(ImagingStudy::getClinicPatientId)
                .distinct().collect(Collectors.toList());
        Map<Long, ClinicPatient> patients = patientMapper.selectBatchIds(patientIds).stream()
                .collect(Collectors.toMap(ClinicPatient::getId, Function.identity(), (a, b) -> a));

        List<Long> attachmentIds = studies.stream().map(ImagingStudy::getAttachmentId)
                .distinct().collect(Collectors.toList());
        Map<Long, RecordAttachment> attachments = attachmentMapper.selectBatchIds(attachmentIds).stream()
                .collect(Collectors.toMap(RecordAttachment::getId, Function.identity(), (a, b) -> a));

        List<Long> studyIds = studies.stream().map(ImagingStudy::getId).collect(Collectors.toList());
        Map<Long, ImagingReport> reports = reportMapper.selectList(new LambdaQueryWrapper<ImagingReport>()
                        .in(ImagingReport::getStudyId, studyIds))
                .stream().collect(Collectors.toMap(ImagingReport::getStudyId, Function.identity(), (a, b) -> a));

        List<StudyView> out = new ArrayList<>(studies.size());
        for (ImagingStudy s : studies) {
            ClinicPatient p = patients.get(s.getClinicPatientId());
            RecordAttachment a = attachments.get(s.getAttachmentId());
            ImagingReport r = reports.get(s.getId());
            out.add(new StudyView(
                    s.getId(), s.getClinicPatientId(),
                    p == null ? null : p.getName(),
                    p == null ? null : p.getChartNo(),
                    s.getImageType(), s.getShotDate(), s.getBodyPart(), s.getDevice(),
                    s.getRemark(), s.getStatus(), s.getAttachmentId(),
                    a == null ? null : a.getFileName(),
                    a == null ? null : a.getContentType(),
                    a == null ? null : a.getSizeBytes(),
                    a == null ? null : a.getUploadedAt(),
                    r != null && "FINAL".equals(r.getStatus()),
                    r == null ? null : r.getReportDoctor(),
                    r == null ? null : r.getReportedAt()));
        }
        return out;
    }

    private ImagingStudy mustExist(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少影像 ID");
        }
        ImagingStudy s = studyMapper.selectById(id);
        if (s == null || (s.getDeleted() != null && s.getDeleted() == 1)) {
            throw new BizException(404, "影像不存在或已删除");
        }
        return s;
    }

    private ClinicPatient requirePatient(Long patientId) {
        if (patientId == null) {
            throw new BizException(400, "缺少患者档案");
        }
        ClinicPatient p = patientMapper.selectById(patientId);
        if (p == null || (p.getDeleted() != null && p.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
        return p;
    }

    private static String normalizeType(String raw) {
        String t = trimToNull(raw);
        String v = t == null ? "OTHER" : t.toUpperCase(Locale.ROOT);
        if (!TYPES.contains(v)) {
            throw new BizException(400, "影像类型只支持 PANORAMIC / CEPH / INTRAORAL / PERIAPICAL / CBCT / OTHER");
        }
        return v;
    }

    private static String normalizeTypeOrNull(String raw) {
        String t = trimToNull(raw);
        if (t == null) {
            return null;
        }
        String v = t.toUpperCase(Locale.ROOT);
        return TYPES.contains(v) ? v : "OTHER";
    }

    private static String normalizeStatusOrNull(String raw) {
        String t = trimToNull(raw);
        if (t == null) {
            return null;
        }
        String v = t.toUpperCase(Locale.ROOT);
        if (!"WAITING".equals(v) && !"REPORTED".equals(v)) {
            throw new BizException(400, "状态只支持 WAITING / REPORTED");
        }
        return v;
    }

    /** 影像类型 → 病历影像分类，保证两张表的分类口径一致。 */
    private static String attachmentCategory(String imageType) {
        switch (imageType) {
            case "PANORAMIC":
                return "PANORAMIC";
            case "CBCT":
                return "CBCT";
            case "INTRAORAL":
                return "PHOTO";
            case "CEPH":
            case "PERIAPICAL":
                return "XRAY";
            default:
                return "OTHER";
        }
    }

    private static String normalizeColor(String raw) {
        String c = trimToNull(raw);
        if (c == null) {
            return "#f04438";
        }
        if (!c.matches("^#[0-9a-fA-F]{6}$")) {
            return "#f04438";
        }
        return c.toLowerCase(Locale.ROOT);
    }

    private static String text(String value, String label, int maxLen) {
        String t = trimToNull(value);
        if (t != null && t.length() > maxLen) {
            throw new BizException(400, label + "不能超过 " + maxLen + " 字");
        }
        return t;
    }

    private static String reportText(String value, String label) {
        String t = trimToNull(value);
        if (t != null && t.length() > MAX_REPORT_TEXT) {
            throw new BizException(400, label + "不能超过 " + MAX_REPORT_TEXT + " 字");
        }
        return t;
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String currentOperator() {
        try {
            return AuthContext.require().username();
        } catch (RuntimeException e) {
            return "system";
        }
    }
}
