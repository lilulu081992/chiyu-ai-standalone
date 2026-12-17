package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.Texts;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.FollowUpRule;
import com.chiyu.domain.FollowUpTask;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.dto.OpsCommands.CompleteFollowUpCommand;
import com.chiyu.dto.OpsCommands.FollowUpCommand;
import com.chiyu.dto.OpsCommands.RuleCommand;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.BillMapper;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.ClinicVisitMapper;
import com.chiyu.repository.FollowUpRuleMapper;
import com.chiyu.repository.FollowUpTaskMapper;
import com.chiyu.repository.MedicalRecordMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 诊后回访与来电弹屏。
 * <p>
 * 规则生成用 sourceKey 做幂等；AI_CALL 通道的任务就是后续 AI 外呼的队列，
 * 弹屏接口把患者、最近就诊、待回访、未结账单一次聚合给前台。
 */
@Service
public class FollowUpService {

    private static final Set<String> TASK_STATUS = Set.of("PENDING", "DONE", "CANCELLED");
    private static final Set<String> CHANNELS = Set.of("PHONE", "AI_CALL", "WECHAT");

    private final FollowUpTaskMapper taskMapper;
    private final FollowUpRuleMapper ruleMapper;
    private final ClinicPatientMapper patientMapper;
    private final ClinicVisitMapper visitMapper;
    private final MedicalRecordMapper recordMapper;
    private final BillMapper billMapper;
    private final AppointmentMapper appointmentMapper;

    public FollowUpService(FollowUpTaskMapper taskMapper, FollowUpRuleMapper ruleMapper,
                           ClinicPatientMapper patientMapper, ClinicVisitMapper visitMapper,
                           MedicalRecordMapper recordMapper, BillMapper billMapper,
                           AppointmentMapper appointmentMapper) {
        this.taskMapper = taskMapper;
        this.ruleMapper = ruleMapper;
        this.patientMapper = patientMapper;
        this.visitMapper = visitMapper;
        this.recordMapper = recordMapper;
        this.billMapper = billMapper;
        this.appointmentMapper = appointmentMapper;
    }

    public List<FollowUpTask> tasks(String status, String channel, LocalDate from, LocalDate to) {
        return taskMapper.selectList(new LambdaQueryWrapper<FollowUpTask>()
                .eq(status != null && !status.isBlank(), FollowUpTask::getStatus, status)
                .eq(channel != null && !channel.isBlank(), FollowUpTask::getChannel, channel)
                .ge(from != null, FollowUpTask::getDueDate, from)
                .le(to != null, FollowUpTask::getDueDate, to)
                .orderByAsc(FollowUpTask::getDueDate, FollowUpTask::getId));
    }

    /**
     * 分页查询回访任务（R6-P1-14）：limit / page 在服务端生效并返回 total；
     * limit 默认 20、范围 1–100，page 从 1 开始，越界直接 400 而非静默返回全部。
     */
    public Map<String, Object> tasksPage(String status, String channel, LocalDate from, LocalDate to,
                                         Integer page, Integer limit) {
        int p = page == null ? 1 : page;
        int l = limit == null ? 20 : limit;
        if (p < 1) {
            throw new BizException(400, "page 必须大于等于 1，当前为 " + p);
        }
        if (l < 1 || l > 100) {
            throw new BizException(400, "limit 取值范围 1–100，当前为 " + l);
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new BizException(400, "开始日期不能晚于结束日期（from=" + from + "，to=" + to + "）");
        }
        List<FollowUpTask> all = tasks(status, channel, from, to);
        int total = all.size();
        int offset = (p - 1) * l;
        List<FollowUpTask> items = offset >= total ? List.of() : all.subList(offset, Math.min(offset + l, total));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("total", total);
        result.put("page", p);
        result.put("limit", l);
        return result;
    }

    /** 单条任务详情：结果、备注、完成时间都在这里，供前台回看 */
    public FollowUpTask detail(Long id) {
        FollowUpTask task = taskMapper.selectById(id);
        if (task == null) {
            throw new BizException(404, "回访任务不存在");
        }
        return task;
    }

    public List<FollowUpTask> aiQueue() {
        return taskMapper.selectList(new LambdaQueryWrapper<FollowUpTask>()
                .eq(FollowUpTask::getStatus, "PENDING")
                .eq(FollowUpTask::getChannel, "AI_CALL")
                .le(FollowUpTask::getDueDate, LocalDate.now())
                .orderByAsc(FollowUpTask::getDueDate));
    }

    /** P1-8：回访类型枚举，与前端下拉一致。 */
    private static final Set<String> TYPES = Set.of("POSTOP", "RECALL", "PROJECT");

    @Transactional
    public FollowUpTask create(FollowUpCommand cmd) {
        ClinicPatient patient = mustPatient(cmd.clinicPatientId());
        // P1-8：项目名必填——规则引擎靠 projectKeyword 匹配，空项目名会让任务静默失效。
        String projectName = OpsSupport.requireText(cmd.projectName(), "回访项目", 128);
        String type = OpsSupport.trimToNull(cmd.type()) == null ? "PROJECT" : cmd.type();
        if (!TYPES.contains(type)) {
            throw new BizException(400, "回访类型只能是 POSTOP / RECALL / PROJECT");
        }
        // P1-7：到期日不允许过去；为空则默认今天。
        LocalDate due = Texts.notPast(
                cmd.dueDate() == null ? LocalDate.now() : cmd.dueDate(), "到期日期");
        String channel = normalizeChannel(cmd.channel());
        FollowUpTask task = newTask(patient, null, projectName, due, type, channel,
                cmd.assignee(), cmd.remark(), null);
        taskMapper.insert(task);
        return task;
    }

    /** 按启用的规则为一次就诊生成回访任务；重复调用只产生同一批任务。 */
    @Transactional
    public List<FollowUpTask> generate(Long visitId) {
        ClinicVisit visit = visitMapper.selectById(visitId);
        if (visit == null) {
            throw new BizException(40401, "就诊记录不存在");
        }
        ClinicPatient patient = mustPatient(visit.getClinicPatientId());
        MedicalRecord record = recordMapper.selectOne(new LambdaQueryWrapper<MedicalRecord>()
                .eq(MedicalRecord::getVisitId, visitId).last("LIMIT 1"));
        String project = record == null ? null : OpsSupport.trimToNull(record.getTreatment());
        if (project == null && record != null) {
            project = OpsSupport.trimToNull(record.getDiagnosis());
        }
        if (project == null) {
            project = OpsSupport.trimToNull(visit.getRemark());
        }
        String projectName = project == null ? "常规诊疗" : project;

        List<FollowUpRule> rules = ruleMapper.selectList(new LambdaQueryWrapper<FollowUpRule>()
                .eq(FollowUpRule::getStatus, 1)
                .orderByAsc(FollowUpRule::getId));
        List<FollowUpTask> created = new ArrayList<>();
        for (FollowUpRule rule : rules) {
            String keyword = rule.getProjectKeyword();
            if (keyword == null || !projectName.contains(keyword)) {
                continue;
            }
            String sourceKey = "VISIT-" + visitId + "-RULE-" + rule.getId();
            FollowUpTask exists = taskMapper.selectOne(new LambdaQueryWrapper<FollowUpTask>()
                    .eq(FollowUpTask::getSourceKey, sourceKey));
            if (exists != null) {
                continue;
            }
            int offset = rule.getOffsetDays() == null ? 0 : rule.getOffsetDays();
            LocalDate due = (visit.getVisitDate() == null ? LocalDate.now() : visit.getVisitDate()).plusDays(offset);
            FollowUpTask task = newTask(patient, visitId, projectName, due, "POSTOP",
                    normalizeChannel(rule.getChannel()), null, rule.getTemplate(), sourceKey);
            taskMapper.insert(task);
            created.add(task);
        }
        return created;
    }

    @Transactional
    public FollowUpTask complete(Long id, CompleteFollowUpCommand cmd) {
        FollowUpTask task = mustTask(id);
        if (!"PENDING".equals(task.getStatus())) {
            throw new BizException(40920, "只有待回访的任务可以完成");
        }
        String result = OpsSupport.requireText(cmd.result(), "回访结果", 1000);
        task.setStatus("DONE");
        task.setResult(result);
        task.setRemark(OpsSupport.trimToNull(cmd.remark()));
        task.setCompletedAt(LocalDateTime.now());
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        return task;
    }

    @Transactional
    public FollowUpTask cancel(Long id, String reason) {
        FollowUpTask task = mustTask(id);
        if (!"PENDING".equals(task.getStatus())) {
            throw new BizException(40920, "只有待回访的任务可以取消");
        }
        task.setStatus("CANCELLED");
        task.setRemark(OpsSupport.trimToNull(reason));
        task.setUpdatedAt(LocalDateTime.now());
        taskMapper.updateById(task);
        return task;
    }

    public List<FollowUpRule> rules() {
        return ruleMapper.selectList(new LambdaQueryWrapper<FollowUpRule>()
                .orderByAsc(FollowUpRule::getId));
    }

    @Transactional
    public FollowUpRule saveRule(RuleCommand cmd) {
        String keyword = OpsSupport.requireText(cmd.projectKeyword(), "项目关键字", 128);
        FollowUpRule rule = cmd.id() == null ? null : ruleMapper.selectById(cmd.id());
        if (rule == null) {
            rule = new FollowUpRule();
            rule.setTenantId(OpsSupport.tenant());
            rule.setCreatedAt(LocalDateTime.now());
        }
        FollowUpRule duplicate = ruleMapper.selectOne(new LambdaQueryWrapper<FollowUpRule>()
                .eq(FollowUpRule::getProjectKeyword, keyword)
                .ne(cmd.id() != null, FollowUpRule::getId, cmd.id()));
        if (duplicate != null) {
            throw new BizException(40921, "该项目关键字已有规则");
        }
        rule.setProjectKeyword(keyword);
        rule.setOffsetDays(cmd.offsetDays() == null ? 0 : cmd.offsetDays());
        if (rule.getOffsetDays() < 0 || rule.getOffsetDays() > 365) {
            throw new BizException(400, "回访天数应在 0 到 365 之间");
        }
        rule.setChannel(normalizeChannel(cmd.channel()));
        rule.setTemplate(OpsSupport.trimToNull(cmd.template()));
        rule.setStatus(cmd.status() == null ? 1 : cmd.status());
        if (rule.getId() == null) {
            ruleMapper.insert(rule);
        } else {
            ruleMapper.updateById(rule);
        }
        return rule;
    }

    @Transactional
    public void deleteRule(Long id) {
        ruleMapper.deleteById(id);
    }

    /** 来电弹屏：按手机号（明文或掩码）一次聚合患者画像。 */
    public Map<String, Object> popup(String phone) {
        Map<String, Object> result = new LinkedHashMap<>();
        String digits = OpsSupport.digits(phone);
        String masked = OpsSupport.maskPhone(phone);
        result.put("found", false);
        if (digits.length() < 7 && masked == null) {
            return result;
        }
        ClinicPatient patient = patientMapper.selectOne(new LambdaQueryWrapper<ClinicPatient>()
                .eq(ClinicPatient::getDeleted, 0)
                .and(w -> w.eq(digits.length() >= 7, ClinicPatient::getPhone, digits)
                        .or(masked != null, q -> q.eq(ClinicPatient::getPhoneMasked, masked)))
                .last("LIMIT 1"));
        if (patient == null) {
            return result;
        }
        result.put("found", true);
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("id", patient.getId());
        profile.put("name", patient.getName());
        profile.put("chartNo", patient.getChartNo());
        profile.put("phoneMasked", patient.getPhoneMasked());
        profile.put("tags", patient.getTags());
        profile.put("allergyHistory", patient.getAllergyHistory());
        profile.put("source", patient.getSource());
        result.put("patient", profile);

        result.put("visits", visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getClinicPatientId, patient.getId())
                .orderByDesc(ClinicVisit::getVisitDate).last("LIMIT 3")));
        result.put("tasks", taskMapper.selectList(new LambdaQueryWrapper<FollowUpTask>()
                .eq(FollowUpTask::getClinicPatientId, patient.getId())
                .eq(FollowUpTask::getStatus, "PENDING")
                .orderByAsc(FollowUpTask::getDueDate)));
        List<Appointment> appointments = appointmentMapper.selectList(new LambdaQueryWrapper<Appointment>()
                .eq(patient.getPhoneMasked() != null, Appointment::getPatientPhoneMasked, patient.getPhoneMasked())
                .orderByDesc(Appointment::getAppointDate).last("LIMIT 3"));
        result.put("appointments", appointments);

        BigDecimal outstanding = BigDecimal.ZERO;
        for (Bill bill : billMapper.selectList(new LambdaQueryWrapper<Bill>()
                .eq(Bill::getClinicPatientId, patient.getId())
                .ne(Bill::getStatus, "VOID"))) {
            BigDecimal paid = bill.getPaidAmount() == null ? BigDecimal.ZERO : bill.getPaidAmount();
            BigDecimal refunded = bill.getRefundedAmount() == null ? BigDecimal.ZERO : bill.getRefundedAmount();
            BigDecimal remain = (bill.getReceivable() == null ? BigDecimal.ZERO : bill.getReceivable())
                    .subtract(paid.subtract(refunded));
            if (remain.signum() > 0) {
                outstanding = outstanding.add(remain);
            }
        }
        result.put("outstanding", outstanding);
        return result;
    }

    private FollowUpTask newTask(ClinicPatient patient, Long visitId, String project, LocalDate due,
                                 String type, String channel, String assignee, String remark, String sourceKey) {
        FollowUpTask task = new FollowUpTask();
        task.setTenantId(OpsSupport.tenant());
        task.setClinicPatientId(patient.getId());
        task.setPatientName(patient.getName());
        task.setPhoneMasked(patient.getPhoneMasked());
        task.setVisitId(visitId);
        task.setProjectName(project);
        task.setDueDate(due);
        task.setType(type);
        task.setChannel(channel);
        task.setAssignee(OpsSupport.trimToNull(assignee));
        task.setStatus("PENDING");
        task.setRemark(OpsSupport.trimToNull(remark));
        task.setSourceKey(sourceKey);
        task.setCreatedBy(OpsSupport.operator());
        task.setCreatedAt(LocalDateTime.now());
        task.setUpdatedAt(LocalDateTime.now());
        return task;
    }

    private ClinicPatient mustPatient(Long id) {
        ClinicPatient patient = patientMapper.selectById(id);
        if (patient == null || (patient.getDeleted() != null && patient.getDeleted() == 1)) {
            throw new BizException(40401, "患者档案不存在或已在回收站");
        }
        return patient;
    }

    private FollowUpTask mustTask(Long id) {
        FollowUpTask task = taskMapper.selectById(id);
        if (task == null) {
            throw new BizException(40401, "回访任务不存在");
        }
        return task;
    }

    private String normalizeChannel(String channel) {
        String value = OpsSupport.trimToNull(channel);
        return value != null && CHANNELS.contains(value.toUpperCase(java.util.Locale.ROOT))
                ? value.toUpperCase(java.util.Locale.ROOT) : "PHONE";
    }
}
