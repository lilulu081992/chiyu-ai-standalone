package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.ToothCodes;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ChargeItem;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.domain.MedicalRecordItem;
import com.chiyu.domain.MedicalRecordTooth;
import com.chiyu.dto.ClinicCommands.RecordCommand;
import com.chiyu.dto.ClinicCommands.RecordItemCommand;
import com.chiyu.dto.ClinicCommands.RecordToothCommand;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.MedicalRecordItemMapper;
import com.chiyu.repository.MedicalRecordMapper;
import com.chiyu.repository.MedicalRecordToothMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 电子病历。
 * <p>
 * 医疗文书的修改边界：DRAFT 可编辑；FINAL 后禁止任何修改，只能 VOID 作废。
 * 病历号与门店绑定唯一，避免跨店撞号。处置明细的 amount 一律由服务端
 * quantity × unitPrice 重算，前端传的汇总金额不采信。
 */
@Service
public class MedicalRecordService {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** 单次最多标记的牙位数：恒牙 32 + 乳牙 20，取上限防止恶意刷量 */
    private static final int MAX_TEETH = 52;

    private final MedicalRecordMapper recordMapper;
    private final MedicalRecordItemMapper itemMapper;
    private final MedicalRecordToothMapper toothMapper;
    private final ClinicPatientMapper patientMapper;
    private final AttachmentService attachmentService;
    private final ChargeItemCatalog chargeCatalog;

    public MedicalRecordService(MedicalRecordMapper recordMapper,
                                MedicalRecordItemMapper itemMapper,
                                MedicalRecordToothMapper toothMapper,
                                ClinicPatientMapper patientMapper,
                                AttachmentService attachmentService,
                                ChargeItemCatalog chargeCatalog) {
        this.recordMapper = recordMapper;
        this.itemMapper = itemMapper;
        this.toothMapper = toothMapper;
        this.patientMapper = patientMapper;
        this.attachmentService = attachmentService;
        this.chargeCatalog = chargeCatalog;
    }

    /**
     * 详情 = 病历主体 + 处置明细 + 牙位 + 影像。
     * <p>
     * 影像以前只按患者维度单独查一次，打开病历详情时前端拿到的是「没有图片」的详情，
     * 得等第二个请求回来才补上；网络稍慢就表现为「病历详情没把图片带过来」。
     * 这里随详情一次性返回，前端只读一次接口就能渲染完整病历。
     */
    public record RecordDetail(MedicalRecord record, List<MedicalRecordItem> items,
                               List<MedicalRecordTooth> teeth,
                               List<AttachmentService.AttachmentView> attachments) {
        /** 兼容不需要影像的内部调用，附件列表为空。 */
        public RecordDetail(MedicalRecord record, List<MedicalRecordItem> items,
                            List<MedicalRecordTooth> teeth) {
            this(record, items, teeth, List.of());
        }
    }

    private List<AttachmentService.AttachmentView> attachmentsOf(Long recordId) {
        return attachmentService.list(null, recordId);
    }

    /** 书写病历支持「下拉常用语 + 自由手输」，字段顺序与前端表单一致。 */
    private static final List<String> PHRASE_FIELDS = List.of(
            "chiefComplaint", "presentIllness", "oralExam", "diagnosis", "treatment", "advice");

    private static final Map<String, List<String>> BUILTIN_PHRASES = Map.of(
            "chiefComplaint", List.of(
                    "左上后牙冷热刺激痛 3 天", "右下后牙咬合痛 1 周", "牙龈肿胀出血 2 周",
                    "牙齿缺失要求修复", "前牙排列不齐要求矫治", "定期口腔检查",
                    "补牙材料脱落", "智齿反复发炎", "牙齿冷热敏感", "口腔异味"),
            "presentIllness", List.of(
                    "无明显自发痛，冷热刺激一过性敏感", "既往有类似疼痛史，未做治疗",
                    "曾于外院充填，近期出现咬合不适", "刷牙出血，牙齿无松动",
                    "缺牙后未修复，邻牙无明显倾斜", "无明显不适，常规复查"),
            "oralExam", List.of(
                    "36 牙合面深龋，探诊敏感，叩诊(-)，不松动", "牙龈红肿，探诊出血，牙周袋 3-4mm",
                    "16 充填体边缘不密合，继发龋", "牙列不齐，覆合覆盖异常",
                    "口腔卫生一般，牙石(+)，色素(+)", "口腔黏膜未见明显异常", "颞下颌关节无弹响压痛"),
            "diagnosis", List.of(
                    "36 慢性牙髓炎", "36 深龋", "慢性牙周炎", "牙列缺损", "16 继发龋",
                    "48 阻生齿冠周炎", "牙本质敏感", "错颌畸形", "牙体缺损"),
            "treatment", List.of(
                    "局麻下开髓引流，择期根管治疗", "去腐备洞，树脂充填", "洁治 + 抛光，口腔卫生宣教",
                    "取模，拟种植修复", "拔除 48，搔刮牙囊", "调合，脱敏治疗",
                    "拍摄 CBCT 评估骨量", "根管预备消毒，暂封"),
            "advice", List.of(
                    "术后 2 小时内勿进食，避免患侧咀嚼", "保持口腔清洁，三餐后漱口",
                    "一周后复诊，如有肿痛不适随时就诊", "避免过硬、过黏食物",
                    "按医嘱服用抗生素 3 天", "建议 3-6 个月定期复查", "使用含氟牙膏，巴氏刷牙法"));

    /**
     * 常用语候选 = 内置口腔常用语 + 本店最近病历里出现过的原文（按频次降序）。
     * <p>
     * 不做成一张需要维护的字典表：门诊的书写习惯会随医生变化，从历史病历里
     * 自动沉淀比让前台先配一遍字典更省事，也天然带租户隔离。
     */
    public Map<String, List<String>> phrases() {
        Map<String, Map<String, Integer>> freq = new LinkedHashMap<>();
        for (String field : PHRASE_FIELDS) {
            freq.put(field, new HashMap<>());
        }
        List<MedicalRecord> recent = recordMapper.selectList(new LambdaQueryWrapper<MedicalRecord>()
                .orderByDesc(MedicalRecord::getCreatedAt)
                .last("LIMIT 500"));
        for (MedicalRecord r : recent) {
            count(freq.get("chiefComplaint"), r.getChiefComplaint());
            count(freq.get("presentIllness"), r.getPresentIllness());
            count(freq.get("oralExam"), r.getOralExam());
            count(freq.get("diagnosis"), r.getDiagnosis());
            count(freq.get("treatment"), r.getTreatment());
            count(freq.get("advice"), r.getAdvice());
        }
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (String field : PHRASE_FIELDS) {
            List<String> merged = new ArrayList<>(BUILTIN_PHRASES.getOrDefault(field, List.of()));
            Set<String> seen = new HashSet<>(merged);
            freq.get(field).entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                    .limit(20)
                    .forEach(e -> {
                        if (seen.add(e.getKey())) {
                            merged.add(e.getKey());
                        }
                    });
            out.put(field, merged.size() > 40 ? new ArrayList<>(merged.subList(0, 40)) : merged);
        }
        return out;
    }

    private static void count(Map<String, Integer> bucket, String raw) {
        if (raw == null) {
            return;
        }
        String text = raw.trim();
        // 长段落是医生自由书写的完整描述，不适合当下拉候选项
        if (text.isEmpty() || text.length() > 120) {
            return;
        }
        bucket.merge(text, 1, Integer::sum);
    }

    /**
     * @param toothCode 按牙位过滤（FDI），用于「36 号牙历史」这类追溯；
     *                  为空表示不按牙位筛选。
     */
    /** 保留旧签名兼容其他调用方 */
    public List<MedicalRecord> list(Long clinicPatientId, String status, String toothCode) {
        return list(clinicPatientId, status, toothCode, null);
    }

    public List<MedicalRecord> list(Long clinicPatientId, String status, String toothCode, String keyword) {
        return list(clinicPatientId, status, toothCode, keyword, null);
    }

    /** keyword 支持患者姓名、病历号、主诉、诊断模糊搜索；date 按就诊日期精确过滤（R4-09） */
    public List<MedicalRecord> list(Long clinicPatientId, String status, String toothCode, String keyword,
                                    LocalDate visitDate) {
        LambdaQueryWrapper<MedicalRecord> w = new LambdaQueryWrapper<MedicalRecord>()
                .eq(clinicPatientId != null, MedicalRecord::getClinicPatientId, clinicPatientId)
                .eq(status != null && !status.isBlank(), MedicalRecord::getStatus, status)
                .eq(visitDate != null, MedicalRecord::getVisitDate, visitDate)
                .orderByDesc(MedicalRecord::getVisitDate)
                .orderByDesc(MedicalRecord::getCreatedAt);
        String code = ToothCodes.normalizeOrNull(toothCode);
        if (code != null) {
            List<Long> ids = toothMapper.selectList(new LambdaQueryWrapper<MedicalRecordTooth>()
                            .eq(MedicalRecordTooth::getToothCode, code))
                    .stream().map(MedicalRecordTooth::getRecordId).distinct().collect(Collectors.toList());
            if (ids.isEmpty()) {
                return List.of();
            }
            w.in(MedicalRecord::getId, ids);
        }
        String kw = keyword == null ? "" : keyword.trim();
        if (!kw.isEmpty()) {
            // 患者姓名先解析成档案 ID 集合；再叠加病历号/主诉/诊断的文本匹配
            List<Long> nameMatched = patientMapper.selectList(new LambdaQueryWrapper<ClinicPatient>()
                            .like(ClinicPatient::getName, kw))
                    .stream().map(ClinicPatient::getId).collect(Collectors.toList());
            w.and(wrapper -> wrapper
                    .like(MedicalRecord::getRecordNo, kw)
                    .or().like(MedicalRecord::getChiefComplaint, kw)
                    .or().like(MedicalRecord::getDiagnosis, kw)
                    .or(nameMatched.isEmpty() ? c -> c.eq(MedicalRecord::getClinicPatientId, -1L)
                        : c -> c.in(MedicalRecord::getClinicPatientId, nameMatched)));
        }
        return recordMapper.selectList(w);
    }

    public RecordDetail detail(Long id) {
        return new RecordDetail(mustExist(id), itemsOf(id), teethOf(id), attachmentsOf(id));
    }

    @Transactional
    public RecordDetail create(RecordCommand cmd) {
        requirePatient(cmd.clinicPatientId());
        MedicalRecord r = new MedicalRecord();
        r.setTenantId(TenantContext.require());
        r.setClinicPatientId(cmd.clinicPatientId());
        r.setVisitId(cmd.visitId());
        r.setRecordNo(nextRecordNo());
        r.setCreatedAt(LocalDateTime.now());
        r.setCreatedBy(ClinicSupport.currentOperator());
        r.setStatus("DRAFT");
        apply(r, cmd);
        List<MedicalRecordTooth> teeth = buildTeeth(cmd.teeth());
        r.setToothPositions(joinToothCodes(teeth));
        r.setUpdatedAt(r.getCreatedAt());
        recordMapper.insert(r);
        replaceItems(r, cmd.items());
        persistTeeth(r.getId(), r.getTenantId(), teeth);
        return new RecordDetail(r, itemsOf(r.getId()), teethOf(r.getId()), List.of());
    }

    @Transactional
    public RecordDetail update(Long id, RecordCommand cmd) {
        MedicalRecord r = mustExist(id);
        assertDraft(r);
        apply(r, cmd);
        List<MedicalRecordTooth> teeth = buildTeeth(cmd.teeth());
        r.setToothPositions(joinToothCodes(teeth));
        r.setUpdatedAt(LocalDateTime.now());
        recordMapper.updateById(r);
        replaceItems(r, cmd.items());
        persistTeeth(r.getId(), r.getTenantId(), teeth);
        return new RecordDetail(r, itemsOf(id), teethOf(id), attachmentsOf(id));
    }

    /** 定稿：医疗文书锁定，之后只能作废不能改。 */
    @Transactional
    public MedicalRecord finalize(Long id) {
        MedicalRecord r = mustExist(id);
        assertDraft(r);
        r.setStatus("FINAL");
        r.setFinalizedAt(LocalDateTime.now());
        r.setFinalizedBy(ClinicSupport.currentOperator());
        r.setUpdatedAt(r.getFinalizedAt());
        recordMapper.updateById(r);
        return r;
    }

    @Transactional
    public MedicalRecord voidRecord(Long id) {
        MedicalRecord r = mustExist(id);
        if ("VOID".equals(r.getStatus())) {
            throw new BizException(400, "病历已作废");
        }
        r.setStatus("VOID");
        r.setUpdatedAt(LocalDateTime.now());
        recordMapper.updateById(r);
        return r;
    }

    /** 供收费模块读取可划价的明细（仅定稿病历，且排除已作废）。 */
    public List<MedicalRecordItem> billableItems(Long recordId) {
        MedicalRecord r = mustExist(recordId);
        if ("VOID".equals(r.getStatus())) {
            throw new BizException(400, "已作废的病历不能生成账单");
        }
        if (!"FINAL".equals(r.getStatus())) {
            throw new BizException(400, "病历尚未定稿，定稿后才能生成账单");
        }
        return itemsOf(recordId);
    }

    private void apply(MedicalRecord r, RecordCommand cmd) {
        r.setVisitDate(cmd.visitDate() == null ? LocalDate.now() : cmd.visitDate());
        r.setDoctorId(cmd.doctorId());
        r.setDoctorName(ClinicSupport.trimToNull(cmd.doctorName()));
        r.setChiefComplaint(ClinicSupport.trimToNull(cmd.chiefComplaint()));
        r.setPresentIllness(ClinicSupport.trimToNull(cmd.presentIllness()));
        r.setOralExam(ClinicSupport.trimToNull(cmd.oralExam()));
        r.setDiagnosis(ClinicSupport.trimToNull(cmd.diagnosis()));
        r.setTreatment(ClinicSupport.trimToNull(cmd.treatment()));
        r.setAdvice(ClinicSupport.trimToNull(cmd.advice()));
    }

    /**
     * 校验并去重牙位。FDI 编码规则：第一位是象限（1-4 恒牙，5-8 乳牙），
     * 第二位是牙位序号（恒牙 1-8，乳牙 1-5）。不做这层校验的话，
     * 前端写错一个数字就会在库里留下 99 号这种不存在的牙。
     */
    private List<MedicalRecordTooth> buildTeeth(List<RecordToothCommand> commands) {
        if (commands == null || commands.isEmpty()) {
            return List.of();
        }
        if (commands.size() > MAX_TEETH) {
            throw new BizException(400, "单份病历最多标记 " + MAX_TEETH + " 个牙位");
        }
        Set<String> seen = new LinkedHashSet<>();
        List<MedicalRecordTooth> list = new ArrayList<>();
        for (RecordToothCommand c : commands) {
            String code = ToothCodes.normalizeOrNull(c == null ? null : c.toothCode());
            if (code == null) {
                throw new BizException(400, "牙位编码不能为空");
            }
            if (!seen.add(code)) {
                throw new BizException(400, code + " 号牙位重复，请合并后再保存");
            }
            String condition = ClinicSupport.trimToNull(c.toothCondition());
            if (condition != null && !ToothCodes.CONDITIONS.contains(condition)) {
                throw new BizException(400, "牙位状况「" + condition + "」不在可选范围内");
            }
            String note = ClinicSupport.trimToNull(c.note());
            if (note != null && note.length() > 200) {
                throw new BizException(400, "牙位备注不能超过 200 字");
            }
            MedicalRecordTooth t = new MedicalRecordTooth();
            t.setToothCode(code);
            t.setToothCondition(condition);
            t.setNote(note);
            t.setCreatedAt(LocalDateTime.now());
            list.add(t);
        }
        // 按牙位数值排序，界面上永远是 11 → 48，而不是用户点击顺序
        list.sort(Comparator.comparingInt(t -> Integer.parseInt(t.getToothCode())));
        return list;
    }

    private static String joinToothCodes(List<MedicalRecordTooth> teeth) {
        if (teeth.isEmpty()) {
            return null;
        }
        String joined = teeth.stream().map(MedicalRecordTooth::getToothCode).collect(Collectors.joining(","));
        return joined.length() > 200 ? joined.substring(0, 200) : joined;
    }

    /** 先删后插：草稿可反复保存，牙位集合整体替换，不做差异比对。 */
    private void persistTeeth(Long recordId, Long tenantId, List<MedicalRecordTooth> teeth) {
        toothMapper.delete(new LambdaQueryWrapper<MedicalRecordTooth>()
                .eq(MedicalRecordTooth::getRecordId, recordId));
        for (MedicalRecordTooth t : teeth) {
            t.setTenantId(tenantId);
            t.setRecordId(recordId);
            toothMapper.insert(t);
        }
    }

    private List<MedicalRecordTooth> teethOf(Long recordId) {
        return toothMapper.selectList(new LambdaQueryWrapper<MedicalRecordTooth>()
                .eq(MedicalRecordTooth::getRecordId, recordId)
                .orderByAsc(MedicalRecordTooth::getToothCode));
    }

    /** 草稿明细整体替换：先删后插，避免"改了一条却留着旧金额"。 */
    private void replaceItems(MedicalRecord r, List<RecordItemCommand> commands) {
        itemMapper.delete(new LambdaQueryWrapper<MedicalRecordItem>()
                .eq(MedicalRecordItem::getRecordId, r.getId()));
        if (commands == null || commands.isEmpty()) {
            return;
        }
        Long tenantId = r.getTenantId();
        LocalDateTime now = LocalDateTime.now();
        for (RecordItemCommand c : commands) {
            BigDecimal qty = ClinicSupport.money(c.quantity(), "数量");
            if (qty.signum() <= 0) {
                throw new BizException(400, "数量必须大于 0");
            }
            MedicalRecordItem item = new MedicalRecordItem();
            item.setTenantId(tenantId);
            item.setRecordId(r.getId());
            item.setServiceItemId(c.serviceItemId());
            item.setQuantity(qty);
            item.setRemark(ClinicSupport.trimToNull(c.remark()));
            item.setCreatedAt(now);
            String name;
            BigDecimal price;
            if (c.chargeItemId() != null) {
                // 引用价目：名称与单价以价目表为准，划价即价格快照，医生不能手改单价
                ChargeItem ci = chargeCatalog.require(c.chargeItemId());
                name = ci.getName();
                price = ClinicSupport.money(ci.getOutpatientPrice(), "价目单价");
                item.setChargeItemId(ci.getId());
                item.setItemCode(ci.getCode());
                item.setBillingUnit(ClinicSupport.trimToNull(ci.getBillingUnit()));
                item.setInsuranceType(ClinicSupport.trimToNull(ci.getMedicalInsurance()));
                item.setStandardPrice(price);
            } else {
                name = ClinicSupport.requireText(c.itemName(), "处置项目名称", 128);
                price = ClinicSupport.money(c.unitPrice(), "单价");
                item.setStandardPrice(BigDecimal.ZERO);
            }
            item.setItemName(name);
            item.setUnitPrice(price);
            item.setAmount(qty.multiply(price).setScale(2, java.math.RoundingMode.HALF_UP));
            itemMapper.insert(item);
        }
    }

    private List<MedicalRecordItem> itemsOf(Long recordId) {
        return itemMapper.selectList(new LambdaQueryWrapper<MedicalRecordItem>()
                .eq(MedicalRecordItem::getRecordId, recordId)
                .orderByAsc(MedicalRecordItem::getId));
    }

    private void requirePatient(Long patientId) {
        ClinicSupport.requirePatient(patientMapper, patientId);
    }

    private MedicalRecord mustExist(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少病历 ID");
        }
        MedicalRecord r = recordMapper.selectById(id);
        if (r == null) {
            throw new BizException(404, "病历不存在");
        }
        return r;
    }

    private void assertDraft(MedicalRecord r) {
        if (!"DRAFT".equals(r.getStatus())) {
            throw new BizException(400, "只有草稿病历可以修改，已定稿请走作废流程");
        }
    }

    private String nextRecordNo() {
        String prefix = "MR" + LocalDate.now().format(NO_DATE);
        for (int i = 0; i < 20; i++) {
            String no = prefix + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
            Long exists = recordMapper.selectCount(new LambdaQueryWrapper<MedicalRecord>()
                    .eq(MedicalRecord::getRecordNo, no));
            if (exists == 0) {
                return no;
            }
        }
        throw new BizException(500, "病历号生成失败，请重试");
    }
}
