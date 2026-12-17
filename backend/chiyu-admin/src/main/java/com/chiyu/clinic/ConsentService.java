package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.ConsentDocument;
import com.chiyu.domain.ConsentTemplate;
import com.chiyu.dto.ClinicCommands.ConsentSignCommand;
import com.chiyu.dto.ClinicCommands.ConsentTemplateCommand;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.ClinicVisitMapper;
import com.chiyu.repository.ConsentDocumentMapper;
import com.chiyu.repository.ConsentTemplateMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 知情同意书：模板库 + 签署快照 + 作废留痕。
 * <p>
 * 设计取自单店版 DentOS：内置模板按门店租户初始化，不建全局模板表，
 * 这样租户插件照常生效；签署时把正文快照进文书，模板后续改版不改历史。
 * <p>
 * 内置文案仅提供结构骨架，上线前须由各机构法务审阅。
 */
@Service
public class ConsentService {

    private static final Set<String> SIGN_METHODS = Set.of("ELECTRONIC", "PAPER");
    private static final Set<String> CATEGORIES = Set.of("拔牙", "种植", "根管", "正畸", "麻醉", "修复", "通用");

    /** code, name, category, content；内容刻意保留为结构化骨架，不做法律承诺。 */
    private static final List<String[]> BUILTINS = List.of(
            new String[]{"BUILTIN_EXTRACTION", "拔牙知情同意书", "拔牙",
                    "患者姓名：____　诊断：____\n拟拔除牙位：____\n"
                            + "医师已说明拔牙理由、替代方案、手术过程、可能出血/感染/邻牙损伤等风险及术后注意事项。"
                            + "患者已充分理解并同意接受治疗。\n患者/家属签名：____　日期：____　医师签名：____"},
            new String[]{"BUILTIN_IMPLANT", "种植手术知情同意书", "种植",
                    "患者姓名：____　缺牙牙位：____\n方案：植入种植体 ____ 枚，二期修复方式 ____。\n"
                            + "医师已说明手术范围、骨增量需要、疗程、费用、失败风险与替代修复方案。"
                            + "患者已知悉并同意。\n患者/家属签名：____　日期：____　医师签名：____"},
            new String[]{"BUILTIN_ENDODONTIC", "根管治疗知情同意书", "根管",
                    "患者姓名：____　患牙：____\n治疗计划：根管预备、消毒、充填及后续冠修复建议。\n"
                            + "医师已说明可能需多次就诊、术中不适、根管遗漏/穿孔/器械分离等风险及替代方案。"
                            + "患者已知悉并同意。\n患者/家属签名：____　日期：____　医师签名：____"},
            new String[]{"BUILTIN_ORTHO", "正畸治疗知情同意书", "正畸",
                    "患者姓名：____　矫治方案：____\n疗程预估：____，复诊间隔：____。\n"
                            + "医师已说明牙齿移动原理、拔牙可能性、牙根吸收/牙龈萎缩风险、保持器佩戴要求与费用安排。"
                            + "患者已知悉并同意。\n患者/家属签名：____　日期：____　医师签名：____"},
            new String[]{"BUILTIN_ANESTHESIA", "麻醉知情同意书", "麻醉",
                    "患者姓名：____　麻醉方式：局部麻醉 / 其他 ____\n"
                            + "医师已说明麻醉目的、药物可能过敏、局部肿胀及罕见严重反应，并询问相关病史。"
                            + "患者已知悉并同意。\n患者/家属签名：____　日期：____　医师签名：____"},
            new String[]{"BUILTIN_CROWN", "修复治疗知情同意书", "修复",
                    "患者姓名：____　修复体类型：____　牙位：____\n"
                            + "医师已说明备牙、取模、临时冠、试戴与粘固流程，以及可能的敏感、边缘不密合与后续维护要求。"
                            + "患者已知悉并同意。\n患者/家属签名：____　日期：____　医师签名：____"},
            new String[]{"BUILTIN_IMAGING", "影像检查知情同意书", "通用",
                    "患者姓名：____　检查项目：口内照 / 全景片 / 根尖片 / CBCT ____\n"
                            + "医师已说明检查目的与必要性。患者已知悉影像资料用于本次诊疗与后续复诊对比，"
                            + "并同意按机构隐私政策存储。\n患者/家属签名：____　日期：____　医师签名：____"},
            new String[]{"BUILTIN_GENERAL", "一般诊疗知情同意书", "通用",
                    "患者姓名：____　诊疗项目：____\n医师已说明诊断、治疗方案、预期效果、主要风险、"
                            + "替代方案及费用。患者已充分理解并有提问机会，自愿接受治疗。"
                            + "\n患者/家属签名：____　日期：____　医师签名：____"}
    );

    private final ConsentTemplateMapper templateMapper;
    private final ConsentDocumentMapper documentMapper;
    private final ClinicPatientMapper patientMapper;
    private final ClinicVisitMapper visitMapper;

    public ConsentService(ConsentTemplateMapper templateMapper,
                          ConsentDocumentMapper documentMapper,
                          ClinicPatientMapper patientMapper,
                          ClinicVisitMapper visitMapper) {
        this.templateMapper = templateMapper;
        this.documentMapper = documentMapper;
        this.patientMapper = patientMapper;
        this.visitMapper = visitMapper;
    }

    /** 首次进入模板页或签署时按租户初始化内置模板；重复调用不会重写已有模板。 */
    @Transactional
    public void ensureBuiltins() {
        Long tenantId = TenantContext.require();
        long count = templateMapper.selectCount(new LambdaQueryWrapper<ConsentTemplate>()
                .eq(ConsentTemplate::getTenantId, tenantId)
                .likeRight(ConsentTemplate::getCode, "BUILTIN_"));
        if (count >= BUILTINS.size()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < BUILTINS.size(); i++) {
            String[] row = BUILTINS.get(i);
            Long exists = templateMapper.selectCount(new LambdaQueryWrapper<ConsentTemplate>()
                    .eq(ConsentTemplate::getTenantId, tenantId)
                    .eq(ConsentTemplate::getCode, row[0]));
            if (exists > 0) {
                continue;
            }
            ConsentTemplate t = new ConsentTemplate();
            t.setTenantId(tenantId);
            t.setCode(row[0]);
            t.setName(row[1]);
            t.setCategory(row[2]);
            t.setContent(row[3]);
            t.setBuiltin(1);
            t.setSortNo(i * 10);
            t.setStatus(1);
            t.setCreatedBy("system");
            t.setCreatedAt(now);
            t.setUpdatedAt(now);
            templateMapper.insert(t);
        }
    }

    public List<ConsentTemplate> templates() {
        ensureBuiltins();
        return templateMapper.selectList(new LambdaQueryWrapper<ConsentTemplate>()
                .eq(ConsentTemplate::getStatus, 1)
                .orderByAsc(ConsentTemplate::getBuiltin)
                .orderByAsc(ConsentTemplate::getSortNo)
                .orderByAsc(ConsentTemplate::getId));
    }

    @Transactional
    public ConsentTemplate createTemplate(ConsentTemplateCommand cmd) {
        String name = ClinicSupport.requireText(cmd.name(), "模板名称", 100);
        String category = ClinicSupport.requireText(cmd.category(), "模板分类", 32);
        if (!CATEGORIES.contains(category)) {
            throw new BizException(400, "模板分类只能是：" + String.join("/", CATEGORIES));
        }
        String content = ClinicSupport.requireText(cmd.content(), "模板正文", 20000);
        LocalDateTime now = LocalDateTime.now();
        ConsentTemplate t = new ConsentTemplate();
        t.setTenantId(TenantContext.require());
        t.setCode("CUSTOM_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        t.setName(name);
        t.setCategory(category);
        t.setContent(content);
        t.setBuiltin(0);
        t.setSortNo(cmd.sortNo() == null ? 900 : cmd.sortNo());
        t.setStatus(1);
        t.setCreatedBy(ClinicSupport.currentOperator());
        t.setCreatedAt(now);
        t.setUpdatedAt(now);
        templateMapper.insert(t);
        return t;
    }

    /** 关闭模板，不物理删除；历史文书已快照正文，不受影响。 */
    @Transactional
    public ConsentTemplate disableTemplate(Long id) {
        ConsentTemplate t = mustTemplate(id);
        t.setStatus(0);
        t.setUpdatedAt(LocalDateTime.now());
        templateMapper.updateById(t);
        return t;
    }

    public List<ConsentDocument> documents(Long clinicPatientId) {
        if (clinicPatientId == null) {
            throw new BizException(400, "缺少患者档案");
        }
        return documentMapper.selectList(new LambdaQueryWrapper<ConsentDocument>()
                .eq(ConsentDocument::getClinicPatientId, clinicPatientId)
                .orderByDesc(ConsentDocument::getSignedAt)
                .orderByDesc(ConsentDocument::getId));
    }

    public ConsentDocument detail(Long id) {
        ConsentDocument doc = documentMapper.selectById(id);
        if (doc == null) {
            throw new BizException(404, "同意书不存在");
        }
        return doc;
    }

    @Transactional
    public ConsentDocument sign(ConsentSignCommand cmd) {
        ensureBuiltins();
        ClinicPatient patient = requirePatient(cmd.clinicPatientId());
        ConsentTemplate template = mustTemplate(cmd.templateId());
        if (template.getStatus() == null || template.getStatus() != 1) {
            throw new BizException(400, "该模板已停用，不能签署");
        }
        if (cmd.visitId() != null) {
            ClinicVisit visit = visitMapper.selectById(cmd.visitId());
            if (visit == null) {
                throw new BizException(404, "关联的就诊记录不存在");
            }
        }
        String signMethod = ClinicSupport.trimToNull(cmd.signMethod());
        if (signMethod == null || !SIGN_METHODS.contains(signMethod)) {
            throw new BizException(400, "签署方式只能是 ELECTRONIC / PAPER");
        }
        String signer = ClinicSupport.trimToNull(cmd.signer());
        if (signer == null) {
            signer = patient.getName();
        }

        LocalDateTime now = LocalDateTime.now();
        // R8-E10：电子签必须有手写签名图或签署凭证，不能只是一个「电子签」标记
        if ("ELECTRONIC".equals(signMethod) && ClinicSupport.trimToNull(cmd.signatureUrl()) == null) {
            throw new BizException(400, "电子签署必须提供患者手写签名（签名板）或签名凭证");
        }
        ConsentDocument doc = new ConsentDocument();
        doc.setTenantId(TenantContext.require());
        doc.setClinicPatientId(cmd.clinicPatientId());
        doc.setVisitId(cmd.visitId());
        doc.setTemplateId(template.getId());
        doc.setTemplateName(template.getName());
        // R8-E10：签署时把患者姓名、诊断、牙位、日期、医师回填进文书，并附签署信息
        doc.setContent(fillConsentBlanks(template.getContent(), patient.getName(),
                cmd.diagnosis(), cmd.teeth(), cmd.doctorName(), signMethod, now));
        doc.setSigner(ClinicSupport.requireText(signer, "签署人", 64));
        doc.setSignMethod(signMethod);
        doc.setSignatureUrl(checkSignatureUrl(cmd.signatureUrl()));
        doc.setSignedAt(now);
        doc.setStatus("SIGNED");
        doc.setRemark(ClinicSupport.trimToNull(cmd.remark()));
        doc.setCreatedBy(ClinicSupport.currentOperator());
        doc.setCreatedAt(now);
        doc.setUpdatedAt(now);
        documentMapper.insert(doc);
        return doc;
    }

    @Transactional
    public ConsentDocument voidDocument(Long id, String reason) {
        ConsentDocument doc = detail(id);
        if (!"SIGNED".equals(doc.getStatus())) {
            throw new BizException(400, "只有已签署的同意书可以作废");
        }
        String text = ClinicSupport.requireText(reason, "作废原因", 200);
        doc.setStatus("VOID");
        doc.setVoidReason(text);
        doc.setVoidAt(LocalDateTime.now());
        doc.setUpdatedAt(doc.getVoidAt());
        documentMapper.updateById(doc);
        return doc;
    }

    /**
     * R8-E10：把模板里的「患者姓名：____」这类空白按签署信息回填。
     * 没有提供内容的空白保持原样（如「麻醉方式：局部麻醉 / 其他 ____」由医生视情况填写）。
     */
    static String fillConsentBlanks(String content, String patientName, String diagnosis, String teeth,
                                    String doctorName, String signMethod, LocalDateTime signedAt) {
        if (content == null) {
            return null;
        }
        String text = content;
        text = replaceBlank(text, "患者姓名", patientName);
        text = replaceBlank(text, "诊断", diagnosis);
        if (teeth != null && !teeth.isBlank()) {
            text = replaceBlank(text, "拟拔除牙位", teeth);
            text = replaceBlank(text, "缺牙牙位", teeth);
            text = replaceBlank(text, "患牙", teeth);
        }
        text = replaceBlank(text, "日期", signedAt.toLocalDate().toString());
        text = replaceBlank(text, "医师签名", doctorName);
        text = text + "\n\n—— 签署信息 ——\n"
                + "签署方式：" + ("ELECTRONIC".equals(signMethod) ? "电子签署（含患者手写签名）" : "纸质签署")
                + "\n签署医师：" + (doctorName == null || doctorName.isBlank() ? "—" : doctorName)
                + "\n签署时间：" + signedAt.withNano(0)
                + "\n病历号对应患者：" + (patientName == null ? "—" : patientName);
        return text;
    }

    private static String replaceBlank(String text, String label, String value) {
        if (value == null || value.isBlank()) {
            return text;
        }
        return text.replaceAll("(" + java.util.regex.Pattern.quote(label) + "\\s*[:：][ \\t　]*)_{2,}",
                "$1" + java.util.regex.Matcher.quoteReplacement(value.trim()));
    }

    /**
     * 签名图只接受 http(s) 地址或站内相对路径，长度上限 500。
     * 不接受 data:base64——正文快照已经保证可追溯，签名图塞进字段会把库撑爆。
     */
    private String checkSignatureUrl(String raw) {
        String url = ClinicSupport.trimToNull(raw);
        if (url == null) {
            return null;
        }
        if (url.length() > 500) {
            throw new BizException(400, "签名图片地址不能超过 500 字");
        }
        if (!(url.startsWith("http://") || url.startsWith("https://") || url.startsWith("/"))) {
            throw new BizException(400, "签名图片地址必须是 http(s) 链接或站内路径");
        }
        return url;
    }

    private ConsentTemplate mustTemplate(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少模板 ID");
        }
        ConsentTemplate t = templateMapper.selectById(id);
        if (t == null) {
            throw new BizException(404, "模板不存在");
        }
        return t;
    }

    private ClinicPatient requirePatient(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少患者档案");
        }
        ClinicPatient p = patientMapper.selectById(id);
        if (p == null || (p.getDeleted() != null && p.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
        return p;
    }
}
