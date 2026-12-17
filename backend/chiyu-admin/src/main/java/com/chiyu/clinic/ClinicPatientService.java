package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.Texts;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicTag;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ClinicCommands.TagCommand;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.BillMapper;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.ClinicTagMapper;
import com.chiyu.repository.ClinicVisitMapper;
import com.chiyu.repository.MedicalRecordMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 门诊患者档案。
 * <p>
 * 三条边界：
 * <ol>
 *   <li>所有查询都带 deleted 过滤，回收站必须显式 includeDeleted 才可见；</li>
 *   <li>合并不是"删一条"：source 的病历/账单/就诊记录全部改挂到 target，否则历史数据变孤儿；</li>
 *   <li>永久删除前检查是否有关联业务数据，有则拒绝，只准进回收站。</li>
 * </ol>
 * 租户条件由 MyBatis-Plus 插件自动追加，这里不重复手写 tenant_id。
 */
@Service
public class ClinicPatientService {

    private static final Logger log = LoggerFactory.getLogger(ClinicPatientService.class);
    private static final DateTimeFormatter CHART_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final java.util.regex.Pattern PHONE = java.util.regex.Pattern.compile("1[3-9]\\d{9}");

    private final ClinicPatientMapper patientMapper;
    private final ClinicTagMapper tagMapper;
    private final MedicalRecordMapper recordMapper;
    private final BillMapper billMapper;
    private final ClinicVisitMapper visitMapper;
    private final MiniAppPatientLinkService linkService;
    private final MembershipService membershipService;
    private final AppointmentMapper appointmentMapper;

    public ClinicPatientService(ClinicPatientMapper patientMapper,
                                ClinicTagMapper tagMapper,
                                MedicalRecordMapper recordMapper,
                                BillMapper billMapper,
                                ClinicVisitMapper visitMapper,
                                MiniAppPatientLinkService linkService,
                                MembershipService membershipService,
                                AppointmentMapper appointmentMapper) {
        this.patientMapper = patientMapper;
        this.tagMapper = tagMapper;
        this.recordMapper = recordMapper;
        this.billMapper = billMapper;
        this.visitMapper = visitMapper;
        this.linkService = linkService;
        this.membershipService = membershipService;
        this.appointmentMapper = appointmentMapper;
    }

    public List<ClinicPatient> list(String keyword, String patientGroup, String tag,
                                    boolean includeDeleted) {
        String kw = ClinicSupport.trimToNull(keyword);
        String grp = ClinicSupport.trimToNull(patientGroup);
        String t = ClinicSupport.trimToNull(tag);
        LambdaQueryWrapper<ClinicPatient> q = new LambdaQueryWrapper<ClinicPatient>()
                .eq(!includeDeleted, ClinicPatient::getDeleted, 0)
                .eq(grp != null, ClinicPatient::getPatientGroup, grp)
                .like(t != null, ClinicPatient::getTags, t)
                .and(kw != null, w -> w.like(ClinicPatient::getName, kw)
                        .or().like(ClinicPatient::getChartNo, kw)
                        .or().like(ClinicPatient::getPhoneMasked, kw)
                        .or().like(ClinicPatient::getPhone, kw))
                .orderByDesc(ClinicPatient::getCreatedAt);
        return patientMapper.selectList(q);
    }

    public ClinicPatient detail(Long id) {
        ClinicPatient patient = mustExist(id, true);
        // 累计实收不信任可能过期的 total_spent 快照：每次展示都按 Payment 流水回算。
        // 只读回算，不写库——避免查看档案产生业务写入；会员等级仍由收款链路的 recalc 固化。
        patient.setTotalSpent(membershipService.totalSpent(id));
        return patient;
    }

    @Transactional
    public ClinicPatient create(PatientCommand cmd) {
        return create(cmd, false);
    }

    /**
     * @param forceNew 手机号已有档案时仍然强行新建。默认关闭：同一个号码在门店内只能有一份档案，
     *                 否则病历、账单、积分散落到不同档案，只能靠人工合并回溯。
     *                 仅在家属共用手机号（如孩子建档用家长号码）这类确属不同自然人的场景，
     *                 由调用方在界面上二次确认后显式打开。
     */
    @Transactional
    public ClinicPatient create(PatientCommand cmd, boolean forceNew) {
        String name = ClinicSupport.requireText(cmd.name(), "患者姓名", 64);
        ClinicPatient p = new ClinicPatient();
        p.setTenantId(TenantContext.require());
        // 建档时允许直接关联小程序用户，不再要求「先保存、再进详情关联」。
        // 与详情里的手工绑定共用同一套校验，避免一个小程序用户被挂到多份档案。
        if (cmd.patientId() != null) {
            linkService.assertBindable(p.getTenantId(), cmd.patientId(), null);
        }
        p.setPatientId(cmd.patientId());
        p.setChartNo(nextChartNo());
        p.setName(name);
        String phone = checkedPhone(cmd.phone());
        if (!forceNew) {
            assertPhoneUnique(phone, null);
        }
        p.setPhone(phone);
        p.setPhoneMasked(ClinicSupport.maskPhone(phone));
        p.setSex(ClinicSupport.trimToNull(cmd.sex()));
        // P1-6：生日不得晚于今天，身份证必须 18 位校验位合法。
        p.setBirthday(Texts.birthday(cmd.birthday()));
        String idCard = Texts.idCard(cmd.idCard());
        p.setIdCardMasked(ClinicSupport.maskIdCard(idCard));
        p.setAddress(trimOr(cmd.address(), 255));
        p.setAllergyHistory(trimOr(cmd.allergyHistory(), 500));
        p.setMedicationHistory(trimOr(cmd.medicationHistory(), 500));
        p.setPastHistory(trimOr(cmd.pastHistory(), 500));
        p.setSource(trimOr(cmd.source(), 32));
        p.setReferrer(trimOr(cmd.referrer(), 64));
        p.setTags(trimOr(cmd.tags(), 255));
        p.setPatientGroup(trimOr(cmd.patientGroup(), 64));
        p.setRemark(trimOr(cmd.remark(), 500));
        p.setDeleted(0);
        p.setStatus(1);
        p.setCreatedBy(ClinicSupport.currentOperator());
        p.setCreatedAt(LocalDateTime.now());
        p.setUpdatedAt(p.getCreatedAt());
        patientMapper.insert(p);
        log.info("患者建档 {} / {}（门店 {}）{}", p.getChartNo(), p.getName(), p.getTenantId(),
                forceNew ? "【强制新建：手机号与已有档案重复】" : "");
        return p;
    }

    @Transactional
    public ClinicPatient update(Long id, PatientCommand cmd) {
        ClinicPatient p = mustExist(id, false);
        if (p.getMergedInto() != null) {
            throw new BizException(400, "该档案已合并，请操作主档");
        }
        p.setName(ClinicSupport.requireText(cmd.name(), "患者姓名", 64));
        String phone = checkedPhone(cmd.phone());
        assertPhoneUnique(phone, id);
        p.setPhone(phone);
        p.setPhoneMasked(ClinicSupport.maskPhone(phone));
        p.setSex(ClinicSupport.trimToNull(cmd.sex()));
        // P1-6：更新同样校验生日与身份证，避免绕过建档校验写入非法值。
        p.setBirthday(Texts.birthday(cmd.birthday()));
        String idCard = Texts.idCard(cmd.idCard());
        if (idCard != null) {
            p.setIdCardMasked(ClinicSupport.maskIdCard(idCard));
        }
        p.setAddress(trimOr(cmd.address(), 255));
        p.setAllergyHistory(trimOr(cmd.allergyHistory(), 500));
        p.setMedicationHistory(trimOr(cmd.medicationHistory(), 500));
        p.setPastHistory(trimOr(cmd.pastHistory(), 500));
        p.setSource(trimOr(cmd.source(), 32));
        p.setReferrer(trimOr(cmd.referrer(), 64));
        p.setTags(trimOr(cmd.tags(), 255));
        p.setPatientGroup(trimOr(cmd.patientGroup(), 64));
        p.setRemark(trimOr(cmd.remark(), 500));
        p.setUpdatedAt(LocalDateTime.now());
        patientMapper.updateById(p);
        return p;
    }

    /** 合并：source 作废并指向 target，历史业务数据整体改挂。 */
    @Transactional
    public ClinicPatient merge(Long sourceId, Long targetId) {
        if (sourceId.equals(targetId)) {
            throw new BizException(400, "不能把档案合并到自身");
        }
        ClinicPatient source = mustExist(sourceId, false);
        ClinicPatient target = mustExist(targetId, false);
        if (source.getMergedInto() != null || target.getMergedInto() != null) {
            throw new BizException(400, "已合并过的档案不能再次作为合并对象");
        }
        // 小程序身份是积分与代金券的归属依据，两份档案关联不同用户时不能合并
        if (source.getPatientId() != null && target.getPatientId() != null
                && !source.getPatientId().equals(target.getPatientId())) {
            throw new BizException(400, "两份档案关联了不同的小程序用户，请先解除其中一份再合并");
        }
        // 三处改挂都只按 sourceId 定位、只改 patient_id，租户条件由插件自动追加
        recordMapper.update(null, new LambdaUpdateWrapper<MedicalRecord>()
                .eq(MedicalRecord::getClinicPatientId, sourceId)
                .set(MedicalRecord::getClinicPatientId, targetId));
        billMapper.update(null, new LambdaUpdateWrapper<Bill>()
                .eq(Bill::getClinicPatientId, sourceId)
                .set(Bill::getClinicPatientId, targetId));
        visitMapper.update(null, new LambdaUpdateWrapper<ClinicVisit>()
                .eq(ClinicVisit::getClinicPatientId, sourceId)
                .set(ClinicVisit::getClinicPatientId, targetId));
        // 把小程序身份留给合并后的档案，避免积分和代金券失去归属
        if (source.getPatientId() != null) {
            target.setPatientId(source.getPatientId());
            target.setUpdatedAt(LocalDateTime.now());
            patientMapper.updateById(target);
            source.setPatientId(null);
        }
        source.setMergedInto(targetId);
        source.setDeleted(1);
        source.setStatus(0);
        source.setUpdatedAt(LocalDateTime.now());
        patientMapper.updateById(source);
        log.info("患者合并 {} → {}（门店 {}）", sourceId, targetId, source.getTenantId());
        return target;
    }

    /**
     * 移入回收站（R6-P0-1 / P1-10）：删除前做关联校验，
     * 存在未完成预约、在途就诊或未结清账单时拒绝并说明影响，避免删除后队列/账单成为孤儿。
     */
    @Transactional
    public void softDelete(Long id) {
        ClinicPatient p = mustExist(id, false);
        long activeAppointments = appointmentMapper.selectCount(
                new LambdaQueryWrapper<Appointment>()
                        .eq(Appointment::getPatientId, id)
                        .in(Appointment::getStatus, "CONFIRMED", "ARRIVED"));
        long activeVisits = visitMapper.selectCount(new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getClinicPatientId, id)
                .in(ClinicVisit::getStatus, "WAITING", "CALLED", "IN_TREATMENT", "SKIPPED"));
        long unpaidBills = billMapper.selectList(new LambdaQueryWrapper<Bill>()
                        .eq(Bill::getClinicPatientId, id)
                        .ne(Bill::getStatus, "VOID"))
                .stream()
                .filter(b -> remaining(b).signum() > 0)
                .count();
        java.util.List<String> blockers = new java.util.ArrayList<>();
        if (activeAppointments > 0) {
            blockers.add(activeAppointments + " 个未完成的预约");
        }
        if (activeVisits > 0) {
            blockers.add(activeVisits + " 条在途就诊记录");
        }
        if (unpaidBills > 0) {
            blockers.add(unpaidBills + " 张未结清账单");
        }
        if (!blockers.isEmpty()) {
            throw new BizException(400, "该患者存在" + String.join("、", blockers) + "，请先处理后再移入回收站");
        }
        p.setDeleted(1);
        p.setUpdatedAt(LocalDateTime.now());
        patientMapper.updateById(p);
    }

    private static java.math.BigDecimal remaining(Bill b) {
        java.math.BigDecimal rec = b.getReceivable() == null ? java.math.BigDecimal.ZERO : b.getReceivable();
        java.math.BigDecimal paid = b.getPaidAmount() == null ? java.math.BigDecimal.ZERO : b.getPaidAmount();
        java.math.BigDecimal refunded = b.getRefundedAmount() == null ? java.math.BigDecimal.ZERO : b.getRefundedAmount();
        return rec.subtract(paid.subtract(refunded));
    }

    @Transactional
    public void restore(Long id) {
        ClinicPatient p = mustExist(id, true);
        if (p.getMergedInto() != null) {
            throw new BizException(400, "已合并的档案不能恢复");
        }
        // 回收站期间小程序身份可能已被其他档案绑定，恢复前先确认不会出现重复权益
        if (p.getPatientId() != null) {
            ClinicPatient other = patientMapper.selectOne(new LambdaQueryWrapper<ClinicPatient>()
                    .eq(ClinicPatient::getTenantId, p.getTenantId())
                    .eq(ClinicPatient::getPatientId, p.getPatientId())
                    .ne(ClinicPatient::getId, id)
                    .eq(ClinicPatient::getDeleted, 0)
                    .last("LIMIT 1"));
            if (other != null) {
                throw new BizException(400, "该小程序用户已关联档案「" + other.getName() + "」，请先解除后再恢复");
            }
        }
        p.setDeleted(0);
        p.setUpdatedAt(LocalDateTime.now());
        patientMapper.updateById(p);
    }

    /** 永久删除：有关联业务数据一律拒绝，避免产生无法追溯的孤儿记录。 */
    @Transactional
    public void purge(Long id) {
        ClinicPatient p = mustExist(id, true);
        long refs = recordMapper.selectCount(new LambdaQueryWrapper<MedicalRecord>()
                        .eq(MedicalRecord::getClinicPatientId, id))
                + billMapper.selectCount(new LambdaQueryWrapper<Bill>()
                        .eq(Bill::getClinicPatientId, id))
                + visitMapper.selectCount(new LambdaQueryWrapper<ClinicVisit>()
                        .eq(ClinicVisit::getClinicPatientId, id));
        if (refs > 0) {
            throw new BizException(400, "该档案下还有病历/账单/就诊记录，只能移入回收站");
        }
        patientMapper.deleteById(id);
    }

    // ---------------- 标签字典 ----------------

    public List<ClinicTag> tags() {
        return tagMapper.selectList(new LambdaQueryWrapper<ClinicTag>()
                .eq(ClinicTag::getStatus, 1)
                .orderByAsc(ClinicTag::getSortNo).orderByAsc(ClinicTag::getName));
    }

    @Transactional
    public ClinicTag createTag(TagCommand cmd) {
        String name = ClinicSupport.requireText(cmd.name(), "标签名", 32);
        Long exists = tagMapper.selectCount(new LambdaQueryWrapper<ClinicTag>()
                .eq(ClinicTag::getName, name));
        if (exists > 0) {
            throw new BizException(40030, "标签已存在");
        }
        ClinicTag tag = new ClinicTag();
        tag.setTenantId(TenantContext.require());
        tag.setName(name);
        tag.setColor(ClinicSupport.trimToNull(cmd.color()));
        tag.setSortNo(cmd.sortNo() == null ? 0 : cmd.sortNo());
        tag.setStatus(1);
        tag.setCreatedAt(LocalDateTime.now());
        tagMapper.insert(tag);
        return tag;
    }

    @Transactional
    public void deleteTag(Long id) {
        tagMapper.deleteById(id);
    }

    // ---------------- 内部 ----------------

    private String checkedPhone(String raw) {
        String phone = ClinicSupport.trimToNull(raw);
        if (phone != null && !PHONE.matcher(phone).matches()) {
            throw new BizException(400, "手机号格式不正确，请输入 11 位大陆手机号");
        }
        return phone;
    }

    /**
     * 手机号是门店内事实上的患者唯一标识，一人两档会让病历、账单、积分散落到不同档案，
     * 只能靠人工合并回溯。批量导入早就按这条规则跳过重复行，手工建档与编辑必须同口径，
     * 否则同一个号码走不同入口结果不一样。
     * <p>
     * 已合并的档案（mergedInto 有值）和回收站里的档案不参与判重：
     * 前者是历史残留，后者是用户主动删掉的，都不该挡住新患者建档。
     */
    private void assertPhoneUnique(String phone, Long excludeId) {
        if (phone == null) {
            return;
        }
        ClinicPatient exists = patientMapper.selectOne(new LambdaQueryWrapper<ClinicPatient>()
                .eq(ClinicPatient::getPhone, phone)
                .eq(ClinicPatient::getDeleted, 0)
                .isNull(ClinicPatient::getMergedInto)
                .ne(excludeId != null, ClinicPatient::getId, excludeId)
                .last("LIMIT 1"));
        if (exists == null) {
            return;
        }
        throw new BizException(40942, "手机号 " + phone + " 已有档案：" + exists.getName()
                + "（档案号 " + exists.getChartNo() + "）。请直接搜索该档案使用；"
                + "确属同一人的重复档案，请在档案详情里用「合并」处理，不要重复建档");
    }

    private ClinicPatient mustExist(Long id, boolean allowDeleted) {
        if (id == null) {
            throw new BizException(400, "缺少档案 ID");
        }
        ClinicPatient p = patientMapper.selectById(id);
        if (p == null || (!allowDeleted && p.getDeleted() != null && p.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
        return p;
    }

    private String nextChartNo() {
        String prefix = "P" + LocalDate.now().format(CHART_DATE);
        for (int i = 0; i < 20; i++) {
            String no = prefix + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
            Long exists = patientMapper.selectCount(new LambdaQueryWrapper<ClinicPatient>()
                    .eq(ClinicPatient::getChartNo, no));
            if (exists == 0) {
                return no;
            }
        }
        throw new BizException(500, "病历号生成失败，请重试");
    }

    private static String trimOr(String v, int maxLen) {
        String t = ClinicSupport.trimToNull(v);
        if (t != null && t.length() > maxLen) {
            throw new BizException(400, "字段长度不能超过 " + maxLen + " 字");
        }
        return t;
    }
}
