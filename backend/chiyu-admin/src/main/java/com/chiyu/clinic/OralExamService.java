package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.ToothCodes;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.OralExam;
import com.chiyu.domain.OralExamFinding;
import com.chiyu.dto.ClinicCommands.OralExamCommand;
import com.chiyu.dto.ClinicCommands.OralExamFindingCommand;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.OralExamFindingMapper;
import com.chiyu.repository.OralExamMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 口腔专科检查。
 * <p>
 * 一次检查 = 主记录 + 逐牙发现。牙位按 FDI 校验后结构化落库，
 * 同一次检查里同一牙位只允许一条（与表上的唯一键一致），
 * 在写入前先校验并给出可读的错误，而不是把数据库唯一键冲突抛给前端。
 */
@Service
public class OralExamService {

    /** 单次检查最多记录的牙位数：恒牙 32 + 乳牙 20，取上限防止恶意刷量 */
    private static final int MAX_FINDINGS = 52;

    private static final Set<String> SEVERITIES = Set.of("较轻", "中等", "严重");

    private final OralExamMapper examMapper;
    private final OralExamFindingMapper findingMapper;
    private final ClinicPatientMapper patientMapper;
    private final com.chiyu.auth.PermissionRegistry permissionRegistry;
    private final com.chiyu.ops.FollowUpService followUpService;
    private final com.chiyu.repository.FollowUpTaskMapper followUpTaskMapper;

    public OralExamService(OralExamMapper examMapper,
                           OralExamFindingMapper findingMapper,
                           ClinicPatientMapper patientMapper,
                           com.chiyu.auth.PermissionRegistry permissionRegistry,
                           com.chiyu.ops.FollowUpService followUpService,
                           com.chiyu.repository.FollowUpTaskMapper followUpTaskMapper) {
        this.examMapper = examMapper;
        this.findingMapper = findingMapper;
        this.patientMapper = patientMapper;
        this.permissionRegistry = permissionRegistry;
        this.followUpService = followUpService;
        this.followUpTaskMapper = followUpTaskMapper;
    }

    /** 回访任务里的项目名，用于去重与识别来源 */
    public static final String RECALL_PROJECT = "口腔复查";

    /**
     * R8-E9：检查里填了「下次复查」，自动生成一条回访任务（而不是只把日期存起来）。
     * 同一患者同一天已有未完成的复查任务时不重复生成。
     */
    private void ensureRecallTask(Long patientId, LocalDate nextFollowup) {
        if (patientId == null || nextFollowup == null || nextFollowup.isBefore(LocalDate.now())) {
            return;
        }
        Long exists = followUpTaskMapper.selectCount(new LambdaQueryWrapper<com.chiyu.domain.FollowUpTask>()
                .eq(com.chiyu.domain.FollowUpTask::getClinicPatientId, patientId)
                .eq(com.chiyu.domain.FollowUpTask::getProjectName, RECALL_PROJECT)
                .eq(com.chiyu.domain.FollowUpTask::getDueDate, nextFollowup)
                .ne(com.chiyu.domain.FollowUpTask::getStatus, "CANCELLED"));
        if (exists != null && exists > 0) {
            return;
        }
        followUpService.create(new com.chiyu.dto.OpsCommands.FollowUpCommand(
                patientId, RECALL_PROJECT, nextFollowup, "RECALL", null, null,
                "口腔检查登记的复查日期，系统自动生成"));
    }

    /** 主记录 + 逐牙发现，前端一次请求就能渲染列表与详情。 */
    public record ExamDetail(OralExam exam, List<OralExamFinding> findings) {
    }

    /**
     * @param tooth 按牙位过滤（FDI），用于「36 号牙历次检查」这类追溯；
     *              为空表示不按牙位筛选。
     */
    public List<ExamDetail> list(Long patientId, String tooth) {
        LambdaQueryWrapper<OralExam> w = new LambdaQueryWrapper<OralExam>()
                .eq(patientId != null, OralExam::getClinicPatientId, patientId)
                .orderByDesc(OralExam::getExamDate)
                .orderByDesc(OralExam::getCreatedAt);
        String code = ToothCodes.normalizeOrNull(tooth);
        if (code != null) {
            List<Long> examIds = findingMapper.selectList(new LambdaQueryWrapper<OralExamFinding>()
                            .eq(OralExamFinding::getToothCode, code))
                    .stream().map(OralExamFinding::getExamId).distinct().collect(Collectors.toList());
            if (examIds.isEmpty()) {
                return List.of();
            }
            w.in(OralExam::getId, examIds);
        }
        List<OralExam> exams = examMapper.selectList(w);
        if (exams.isEmpty()) {
            return List.of();
        }
        Map<Long, List<OralExamFinding>> grouped = findingsOf(
                exams.stream().map(OralExam::getId).collect(Collectors.toList()));
        // 按牙位反查时，返回的发现也必须收敛到该牙位：
        // 否则「查 36 号牙」会把同一次检查里 46 号的记录一起带出来，看着像过滤没生效
        if (code != null) {
            Map<Long, List<OralExamFinding>> filtered = new LinkedHashMap<>();
            for (Map.Entry<Long, List<OralExamFinding>> e : grouped.entrySet()) {
                filtered.put(e.getKey(), e.getValue().stream()
                        .filter(f -> code.equals(f.getToothCode()))
                        .collect(Collectors.toList()));
            }
            grouped = filtered;
        }
        List<ExamDetail> out = new ArrayList<>(exams.size());
        for (OralExam e : exams) {
            out.add(new ExamDetail(e, withRisk(grouped.getOrDefault(e.getId(), List.of()))));
        }
        return out;
    }

    public ExamDetail detail(Long id) {
        OralExam e = mustExist(id);
        Map<Long, List<OralExamFinding>> grouped = findingsOf(List.of(id));
        return new ExamDetail(e, withRisk(grouped.getOrDefault(id, List.of())));
    }

    @Transactional
    public ExamDetail create(Long patientId, OralExamCommand cmd) {
        requirePatient(patientId);
        OralExam e = new OralExam();
        e.setTenantId(TenantContext.require());
        e.setClinicPatientId(patientId);
        e.setExamDate(cmd.examDate() == null ? LocalDate.now() : cmd.examDate());
        e.setDoctorId(cmd.doctorId());
        e.setDoctorName(ClinicSupport.trimToNull(cmd.doctorName()));
        e.setHealthLevel(ClinicSupport.requireText(cmd.healthLevel(), "口腔健康程度", 16));
        e.setNextFollowup(cmd.nextFollowup());
        e.setNote(optionalText(cmd.note(), "备注", 500));
        e.setCreatedBy(ClinicSupport.currentOperator());
        e.setCreatedAt(LocalDateTime.now());
        e.setUpdatedAt(e.getCreatedAt());
        examMapper.insert(e);

        List<OralExamFinding> findings = buildFindings(e, cmd.findings());
        for (OralExamFinding f : findings) {
            findingMapper.insert(f);
        }
        ensureRecallTask(patientId, e.getNextFollowup());
        return new ExamDetail(e, withRisk(findings));
    }

    private List<OralExamFinding> buildFindings(OralExam exam, List<OralExamFindingCommand> commands) {
        if (commands == null || commands.isEmpty()) {
            return List.of();
        }
        if (commands.size() > MAX_FINDINGS) {
            throw new BizException(400, "单次检查最多记录 " + MAX_FINDINGS + " 颗牙");
        }
        Set<String> seen = new HashSet<>();
        List<OralExamFinding> rows = new ArrayList<>(commands.size());
        LocalDateTime now = LocalDateTime.now();
        boolean perioTouched = false;
        for (OralExamFindingCommand c : commands) {
            String code = ToothCodes.normalizeOrNull(c.toothCode());
            if (code == null) {
                throw new BizException(400, "逐牙发现必须填写牙位，如 36");
            }
            if (!seen.add(code)) {
                throw new BizException(400, "牙位 " + code + " 重复，同一次检查中每颗牙只能记录一条");
            }
            OralExamFinding f = new OralExamFinding();
            f.setTenantId(exam.getTenantId());
            f.setExamId(exam.getId());
            f.setToothCode(code);
            f.setSymptom(ClinicSupport.requireText(c.symptom(), "检查所见", 200));
            f.setSeverity(severity(c.severity()));
            f.setSuggestTime(optionalText(c.suggestTime(), "建议时间", 64));
            f.setNote(optionalText(c.note(), "牙位备注", 200));
            // v41 牙周指标：范围校验，超范围直接拒绝而不是静默截断——
            // 病历数字被悄悄改小比报错更危险。
            f.setPocketDepth(range(c.pocketDepth(), "牙周袋深度", 0, 15));
            f.setMobility(range(c.mobility(), "松动度", 0, 3));
            f.setBleeding(range(c.bleeding(), "探诊出血", 0, 1));
            f.setAttachmentLoss(range(c.attachmentLoss(), "附着丧失", 0, 15));
            f.setFurcation(range(c.furcation(), "根分叉病变", 0, 3));
            if (c.pocketDepth() != null || c.mobility() != null || c.bleeding() != null
                    || c.attachmentLoss() != null || c.furcation() != null) {
                perioTouched = true;
            }
            f.setCreatedAt(now);
            rows.add(f);
        }
        // 录了牙周指标才校验权限：没有该权限的角色仍可正常写普通检查所见，
        // 不会被这次升级挡住原有工作流。
        if (perioTouched) {
            requirePerioPerm();
        }
        return rows;
    }

    /**
     * 牙周指标权限校验。
     * <p>
     * 服务层再校验一次而不是只靠前端隐藏：直接调接口也要被拦住。
     * 无登录上下文（后台任务、单元测试内部调用）时跳过，与 {@code OpsSupport.operator()} 的兜底口径一致。
     */
    private void requirePerioPerm() {
        if (com.chiyu.auth.AuthContext.get() == null) {
            return;
        }
        Long tenantId = TenantContext.get();
        String role = com.chiyu.auth.AuthContext.require().roleIn(tenantId);
        if (!permissionRegistry.permsOf(role).contains("clinic:oralexam:perio")) {
            throw new BizException(403, "没有牙周指标录入权限，请联系管理员授权");
        }
    }

    /** 计算并回填牙周风险指数（只读字段，不落库） */
    private List<OralExamFinding> withRisk(List<OralExamFinding> findings) {
        findings.forEach(PerioRisk::apply);
        return findings;
    }

    /** 可空整数范围校验：null 放行，越界抛 400 */
    private Integer range(Integer value, String label, int min, int max) {
        if (value == null) {
            return null;
        }
        if (value < min || value > max) {
            throw new BizException(400, label + "应在 " + min + " 到 " + max + " 之间");
        }
        return value;
    }

    /** 可空文本：空串归一为 null，超长直接拒绝。 */
    private String optionalText(String value, String label, int maxLen) {
        String t = ClinicSupport.trimToNull(value);
        if (t != null && t.length() > maxLen) {
            throw new BizException(400, label + "不能超过 " + maxLen + " 字");
        }
        return t;
    }

    private String severity(String raw) {
        String s = ClinicSupport.trimToNull(raw);
        if (s == null) {
            return null;
        }
        if (!SEVERITIES.contains(s)) {
            throw new BizException(400, "程度只能是：较轻 / 中等 / 严重");
        }
        return s;
    }

    private Map<Long, List<OralExamFinding>> findingsOf(List<Long> examIds) {
        if (examIds == null || examIds.isEmpty()) {
            return Map.of();
        }
        return findingMapper.selectList(new LambdaQueryWrapper<OralExamFinding>()
                        .in(OralExamFinding::getExamId, examIds)
                        .orderByAsc(OralExamFinding::getToothCode))
                .stream().collect(Collectors.groupingBy(OralExamFinding::getExamId));
    }

    private void requirePatient(Long patientId) {
        ClinicSupport.requirePatient(patientMapper, patientId);
    }

    private OralExam mustExist(Long id) {
        OralExam e = examMapper.selectById(id);
        if (e == null) {
            throw new BizException(404, "口腔检查记录不存在");
        }
        return e;
    }
}
