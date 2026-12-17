package com.chiyu.imaging;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.clinic.AttachmentService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ImagingAiInference;
import com.chiyu.domain.ImagingCorrection;
import com.chiyu.domain.ImagingModel;
import com.chiyu.domain.ImagingStudy;
import com.chiyu.domain.ImagingTrainSample;
import com.chiyu.domain.RecordAttachment;
import com.chiyu.dto.ImagingAiCommands.CorrectionCommand;
import com.chiyu.dto.ImagingAiCommands.ModelCommand;
import com.chiyu.repository.ImagingAiInferenceMapper;
import com.chiyu.repository.ImagingCorrectionMapper;
import com.chiyu.repository.ImagingModelMapper;
import com.chiyu.repository.ImagingStudyMapper;
import com.chiyu.repository.ImagingTrainSampleMapper;
import com.chiyu.repository.RecordAttachmentMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import static com.chiyu.common.Operators.currentOperator;
import static com.chiyu.common.Texts.*;

/**
 * 影像 AI 推理与纠错闭环（v46）。
 * <p>
 * 五条不可动摇的口径：
 * <ol>
 *   <li><b>不阻断业务</b>：边车没配、超时、报错都只写成一条带 {@code error_code} 的推理记录，
 *       方法本身不抛异常，医生照常手工阅片、写报告；</li>
 *   <li><b>不伪造结论</b>：没有模型或没有边车时 {@code findings_json} 一律为空，状态是 UNAVAILABLE；</li>
 *   <li><b>纠错 append-only</b>：纠正只新增，不改不删；{@code before_json} 记录纠正前的结论，
 *       便于回放「模型当时说了什么、医生改成了什么」；</li>
 *   <li><b>训练集是只读快照</b>：导出时把影像属性、AI 结论、医生纠正一次性固化进
 *       {@code snapshot_json}，之后模型升级或再次纠正都不影响已导出的样本；</li>
 *   <li><b>原始影像不搬家</b>：仍在 record_attachment，推理表只存业务索引与结论。</li>
 * </ol>
 */
@Service
public class ImagingAiService {

    private static final Logger log = LoggerFactory.getLogger(ImagingAiService.class);

    private static final Set<String> MODALITIES = Set.of(
            "PANORAMIC", "CEPH", "INTRAORAL", "PERIAPICAL", "CBCT", "OTHER");

    private static final Pattern MODEL_CODE = Pattern.compile("[A-Z0-9_]{2,64}");
    private static final Pattern ENDPOINT = Pattern.compile("^/[A-Za-z0-9._/-]*$");

    private static final int MAX_CONFIG_JSON = 4000;
    private static final int MAX_FINDINGS_JSON = 20000;
    private static final int MAX_LIST = 200;
    /** 一次导出的样本上限，避免一次请求把整库拖出来 */
    private static final int MAX_EXPORT = 200;

    private final ImagingModelMapper modelMapper;
    private final ImagingAiInferenceMapper inferenceMapper;
    private final ImagingCorrectionMapper correctionMapper;
    private final ImagingTrainSampleMapper sampleMapper;
    private final ImagingStudyMapper studyMapper;
    private final RecordAttachmentMapper attachmentMapper;
    private final AttachmentService attachmentService;
    private final ImagingAiClient client;
    private final ImagingAiProperties props;
    private final ObjectMapper mapper;

    public ImagingAiService(ImagingModelMapper modelMapper,
                            ImagingAiInferenceMapper inferenceMapper,
                            ImagingCorrectionMapper correctionMapper,
                            ImagingTrainSampleMapper sampleMapper,
                            ImagingStudyMapper studyMapper,
                            RecordAttachmentMapper attachmentMapper,
                            AttachmentService attachmentService,
                            ImagingAiClient client,
                            ImagingAiProperties props,
                            ObjectMapper mapper) {
        this.modelMapper = modelMapper;
        this.inferenceMapper = inferenceMapper;
        this.correctionMapper = correctionMapper;
        this.sampleMapper = sampleMapper;
        this.studyMapper = studyMapper;
        this.attachmentMapper = attachmentMapper;
        this.attachmentService = attachmentService;
        this.client = client;
        this.props = props;
        this.mapper = mapper;
    }

    /** 边车接入状态，供前端提示「当前只能人工阅片」。 */
    public record AiStatus(boolean sidecarConfigured) {
    }

    public AiStatus status() {
        return new AiStatus(client.configured());
    }

    // ------------------------------------------------------------------ 模型登记

    public List<ImagingModel> models() {
        return modelMapper.selectList(new LambdaQueryWrapper<ImagingModel>()
                .orderByDesc(ImagingModel::getStatus)
                .orderByDesc(ImagingModel::getUpdatedAt)
                .orderByDesc(ImagingModel::getId)
                .last("LIMIT " + MAX_LIST));
    }

    @Transactional
    public ImagingModel createModel(ModelCommand cmd) {
        return saveModel(null, cmd);
    }

    @Transactional
    public ImagingModel updateModel(Long id, ModelCommand cmd) {
        return saveModel(id, cmd);
    }

    /** 停用只改状态：历史推理记录里已经固化了当时的模型编码与版本，不受影响。 */
    @Transactional
    public ImagingModel disableModel(Long id) {
        ImagingModel model = mustModel(id);
        model.setStatus(0);
        model.setUpdatedAt(LocalDateTime.now());
        modelMapper.updateById(model);
        return model;
    }

    private ImagingModel saveModel(Long id, ModelCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "模型内容不能为空");
        }
        String code = requireText(cmd.modelCode(), "模型编码", 64).toUpperCase(Locale.ROOT);
        if (!MODEL_CODE.matcher(code).matches()) {
            throw new BizException(400, "模型编码只能由大写字母、数字、下划线组成，长度 2-64");
        }
        String name = requireText(cmd.modelName(), "模型名称", 128);
        String version = requireText(cmd.version(), "版本", 32);
        String modality = normalizeModality(cmd.modality());
        String endpoint = normalizeEndpoint(cmd.endpointPath());
        String config = normalizeConfig(cmd.configJson());

        ImagingModel model = id == null ? new ImagingModel() : mustModel(id);
        Long duplicated = modelMapper.selectCount(new LambdaQueryWrapper<ImagingModel>()
                .eq(ImagingModel::getModelCode, code)
                .eq(ImagingModel::getVersion, version)
                .ne(id != null, ImagingModel::getId, id));
        if (duplicated != null && duplicated > 0) {
            throw new BizException(400, "模型 " + code + " 的 " + version + " 版本已登记");
        }
        if (id == null) {
            model.setTenantId(TenantContext.require());
            model.setStatus(1);
            model.setCreatedAt(LocalDateTime.now());
        }
        model.setModelCode(code);
        model.setModelName(name);
        model.setVersion(version);
        model.setModality(modality);
        model.setEndpointPath(endpoint);
        model.setConfigJson(config);
        model.setRemark(text(cmd.remark(), "备注", 255));
        model.setUpdatedAt(LocalDateTime.now());
        if (id == null) {
            modelMapper.insert(model);
        } else {
            modelMapper.updateById(model);
        }
        return model;
    }

    // ------------------------------------------------------------------ 推理

    /**
     * 对一张检查单发起推理。
     * <p>
     * 任何失败都只会落在返回记录的 status / error_code 上，不抛异常：
     * 阅片流程不能因为边车抖一下就断掉。
     */
    public ImagingAiInference infer(Long studyId, Long modelId) {
        ImagingStudy study = mustStudy(studyId);
        // 显式指定了模型但不可用（停用/模态不符）属于调用方错误，直接告知，而不是记一条 UNAVAILABLE
        ImagingModel model = resolveModel(study, modelId);

        ImagingAiInference rec = new ImagingAiInference();
        rec.setTenantId(TenantContext.require());
        rec.setStudyId(study.getId());
        rec.setModelId(model == null ? null : model.getId());
        rec.setModelCode(model == null ? null : model.getModelCode());
        rec.setModelVersion(model == null ? null : model.getVersion());
        rec.setStatus("PENDING");
        rec.setOperator(currentOperator());
        rec.setCreatedAt(LocalDateTime.now());
        inferenceMapper.insert(rec);

        if (model == null) {
            return finish(rec, "UNAVAILABLE", null, null, 0, "NO_MODEL",
                    "没有匹配 " + study.getImageType() + " 的启用模型");
        }
        if (!client.configured()) {
            return finish(rec, "UNAVAILABLE", null, null, 0, "SIDECAR_DISABLED",
                    "影像 AI 边车未配置，已保留人工阅片");
        }

        byte[] image;
        String contentType;
        try {
            RecordAttachment att = study.getAttachmentId() == null
                    ? null : attachmentMapper.selectById(study.getAttachmentId());
            contentType = att == null ? null : att.getContentType();
            AttachmentService.AttachmentFile file = attachmentService.load(study.getAttachmentId());
            try (InputStream in = file.stream()) {
                image = in.readNBytes(props.getMaxImageBytes() + 1);
            }
        } catch (BizException e) {
            return finish(rec, "FAILED", null, null, 0, "IMAGE_UNREADABLE", e.getMessage());
        } catch (IOException | RuntimeException e) {
            log.warn("影像 AI 读取影像失败 studyId={} type={}", studyId, e.getClass().getSimpleName());
            return finish(rec, "FAILED", null, null, 0, "IMAGE_UNREADABLE", "读取影像失败");
        }
        if (image.length > props.getMaxImageBytes()) {
            return finish(rec, "FAILED", null, null, 0, "IMAGE_TOO_LARGE",
                    "影像超过边车单张上限，请先生成缩略图再推理");
        }

        ImagingAiClient.CallResult result = client.infer(model, study, image, contentType);
        if ("SUCCESS".equals(result.status())) {
            return finish(rec, "SUCCESS", result.findingsJson(), result.confidence(),
                    result.latencyMs(), null, null);
        }
        return finish(rec, "FAILED", null, null, result.latencyMs(),
                result.errorCode(), result.errorMessage());
    }

    public List<ImagingAiInference> inferences(Long studyId) {
        mustStudy(studyId);
        return inferenceMapper.selectList(new LambdaQueryWrapper<ImagingAiInference>()
                .eq(ImagingAiInference::getStudyId, studyId)
                .orderByDesc(ImagingAiInference::getCreatedAt)
                .orderByDesc(ImagingAiInference::getId)
                .last("LIMIT " + MAX_LIST));
    }

    private ImagingAiInference finish(ImagingAiInference rec, String status, String findingsJson,
                                      BigDecimal confidence, int latencyMs,
                                      String errorCode, String errorMessage) {
        rec.setStatus(status);
        rec.setFindingsJson(findingsJson);
        rec.setConfidence(confidence);
        rec.setLatencyMs(latencyMs);
        rec.setErrorCode(errorCode);
        rec.setErrorMessage(errorMessage);
        rec.setFinishedAt(LocalDateTime.now());
        inferenceMapper.updateById(rec);
        return rec;
    }

    /** 显式 modelId 必须存在、启用且模态匹配；未指定时自动挑同模态最新一个启用的。 */
    private ImagingModel resolveModel(ImagingStudy study, Long modelId) {
        if (modelId != null) {
            ImagingModel model = mustModel(modelId);
            if (model.getStatus() == null || model.getStatus() != 1) {
                throw new BizException(400, "模型已停用，不能用于推理");
            }
            if (!modalityMatches(model.getModality(), study.getImageType())) {
                throw new BizException(400, "模型模态 " + model.getModality()
                        + " 与影像类型 " + study.getImageType() + " 不匹配");
            }
            return model;
        }
        List<ImagingModel> hit = modelMapper.selectList(new LambdaQueryWrapper<ImagingModel>()
                .eq(ImagingModel::getStatus, 1)
                .and(w -> w.eq(ImagingModel::getModality, study.getImageType())
                        .or().eq(ImagingModel::getModality, "OTHER"))
                .orderByDesc(ImagingModel::getUpdatedAt)
                .orderByDesc(ImagingModel::getId)
                .last("LIMIT 1"));
        return hit.isEmpty() ? null : hit.get(0);
    }

    // ------------------------------------------------------------------ 纠错

    /**
     * 医生纠正 AI 结论。只新增记录（append-only），不改历史。
     * {@code beforeJson} 取「当前生效结论」：有历史纠正时是最近一次纠正后的结论，
     * 否则是 AI 原始结论——这样整条纠错链可以按顺序回放。
     */
    @Transactional
    public ImagingCorrection correct(Long inferenceId, CorrectionCommand cmd) {
        ImagingAiInference inference = mustInference(inferenceId);
        if (!"SUCCESS".equals(inference.getStatus())) {
            throw new BizException(400, "该推理状态为 " + inference.getStatus() + "，没有可纠正的 AI 结论");
        }
        if (cmd == null) {
            throw new BizException(400, "纠正内容不能为空");
        }
        String after = requireJson(cmd.afterJson(), "纠正后的结论");
        ImagingCorrection last = latestCorrection(inferenceId);

        ImagingCorrection correction = new ImagingCorrection();
        correction.setTenantId(TenantContext.require());
        correction.setInferenceId(inferenceId);
        correction.setStudyId(inference.getStudyId());
        correction.setBeforeJson(last == null ? inference.getFindingsJson() : last.getAfterJson());
        correction.setAfterJson(after);
        correction.setReason(text(cmd.reason(), "纠正原因", 255));
        correction.setOperator(currentOperator());
        correction.setCreatedAt(LocalDateTime.now());
        correctionMapper.insert(correction);
        return correction;
    }

    public List<ImagingCorrection> corrections(Long inferenceId) {
        mustInference(inferenceId);
        return correctionMapper.selectList(new LambdaQueryWrapper<ImagingCorrection>()
                .eq(ImagingCorrection::getInferenceId, inferenceId)
                .orderByAsc(ImagingCorrection::getCreatedAt)
                .orderByAsc(ImagingCorrection::getId)
                .last("LIMIT " + MAX_LIST));
    }

    private ImagingCorrection latestCorrection(Long inferenceId) {
        List<ImagingCorrection> hit = correctionMapper.selectList(new LambdaQueryWrapper<ImagingCorrection>()
                .eq(ImagingCorrection::getInferenceId, inferenceId)
                .orderByDesc(ImagingCorrection::getCreatedAt)
                .orderByDesc(ImagingCorrection::getId)
                .last("LIMIT 1"));
        return hit.isEmpty() ? null : hit.get(0);
    }

    // ------------------------------------------------------------------ 训练集导出

    /**
     * 把推理记录导出为训练集快照（只读）。
     * <p>
     * 快照里放「影像属性 + AI 结论 + 最近一次医生纠正」，一次固化；之后再次纠正、
     * 或者模型登记被改，都不会回头改这份快照。
     */
    @Transactional
    public List<ImagingTrainSample> exportSamples(List<Long> inferenceIds, String note) {
        if (inferenceIds == null || inferenceIds.isEmpty()) {
            throw new BizException(400, "请选择要导出的推理记录");
        }
        List<Long> ids = inferenceIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            throw new BizException(400, "请选择要导出的推理记录");
        }
        if (ids.size() > MAX_EXPORT) {
            throw new BizException(400, "一次最多导出 " + MAX_EXPORT + " 条");
        }
        String noteText = text(note, "导出说明", 255);
        String operator = currentOperator();
        LocalDateTime now = LocalDateTime.now();

        List<ImagingTrainSample> out = new ArrayList<>(ids.size());
        for (Long inferenceId : ids) {
            ImagingAiInference inference = mustInference(inferenceId);
            if (!"SUCCESS".equals(inference.getStatus())) {
                throw new BizException(400, "推理 " + inferenceId + " 状态为 "
                        + inference.getStatus() + "，没有可作为样本的结论");
            }
            ImagingStudy study = studyMapper.selectById(inference.getStudyId());
            if (study == null) {
                throw new BizException(404, "推理 " + inferenceId + " 对应的影像不存在");
            }
            ImagingCorrection last = latestCorrection(inferenceId);

            ImagingTrainSample sample = new ImagingTrainSample();
            sample.setTenantId(TenantContext.require());
            sample.setStudyId(study.getId());
            sample.setInferenceId(inferenceId);
            sample.setCorrectionId(last == null ? null : last.getId());
            sample.setSnapshotJson(snapshot(study, inference, last));
            sample.setNote(noteText);
            sample.setExportedBy(operator);
            sample.setExportedAt(now);
            sampleMapper.insert(sample);
            out.add(sample);
        }
        return out;
    }

    /** 快照结构见 README「v46」：study / inference / correction 三段，空字段不写。 */
    private String snapshot(ImagingStudy study, ImagingAiInference inference, ImagingCorrection last) {
        ObjectNode root = mapper.createObjectNode();

        ObjectNode s = root.putObject("study");
        s.put("id", study.getId());
        s.put("clinicPatientId", study.getClinicPatientId());
        putText(s, "imageType", study.getImageType());
        putText(s, "shotDate", study.getShotDate() == null ? null : study.getShotDate().toString());
        putText(s, "bodyPart", study.getBodyPart());
        putText(s, "device", study.getDevice());
        RecordAttachment att = study.getAttachmentId() == null
                ? null : attachmentMapper.selectById(study.getAttachmentId());
        if (att != null) {
            putText(s, "fileName", att.getFileName());
            putText(s, "contentType", att.getContentType());
            s.put("sizeBytes", att.getSizeBytes());
        }

        ObjectNode i = root.putObject("inference");
        i.put("id", inference.getId());
        putText(i, "modelCode", inference.getModelCode());
        putText(i, "modelVersion", inference.getModelVersion());
        i.put("confidence", inference.getConfidence());
        putText(i, "createdAt", inference.getCreatedAt() == null
                ? null : inference.getCreatedAt().toString());
        i.set("findings", readTreeQuietly(inference.getFindingsJson()));

        if (last != null) {
            ObjectNode c = root.putObject("correction");
            c.put("id", last.getId());
            putText(c, "reason", last.getReason());
            putText(c, "operator", last.getOperator());
            putText(c, "createdAt", last.getCreatedAt() == null
                    ? null : last.getCreatedAt().toString());
            c.set("after", readTreeQuietly(last.getAfterJson()));
        }
        return root.toString();
    }

    // ------------------------------------------------------------------ 内部工具

    private ImagingStudy mustStudy(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少影像 ID");
        }
        ImagingStudy study = studyMapper.selectById(id);
        if (study == null || (study.getDeleted() != null && study.getDeleted() == 1)) {
            throw new BizException(404, "影像不存在或已删除");
        }
        return study;
    }

    private ImagingModel mustModel(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少模型 ID");
        }
        ImagingModel model = modelMapper.selectById(id);
        if (model == null) {
            throw new BizException(404, "模型不存在");
        }
        return model;
    }

    private ImagingAiInference mustInference(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少推理记录 ID");
        }
        ImagingAiInference inference = inferenceMapper.selectById(id);
        if (inference == null) {
            throw new BizException(404, "推理记录不存在");
        }
        return inference;
    }

    private String normalizeModality(String raw) {
        String t = trimToNull(raw);
        String v = t == null ? "PANORAMIC" : t.toUpperCase(Locale.ROOT);
        if (!MODALITIES.contains(v)) {
            throw new BizException(400, "模型模态只支持 PANORAMIC / CEPH / INTRAORAL / PERIAPICAL / CBCT / OTHER");
        }
        return v;
    }

    /**
     * 边车路径只允许站内相对路径：`//evil.com/x`、`http://...` 这类能改目标主机的写法一律拒绝，
     * 否则「模型登记」就变成了任意地址请求。
     */
    private String normalizeEndpoint(String raw) {
        String t = trimToNull(raw);
        if (t == null) {
            return null;
        }
        if (t.length() > 255) {
            throw new BizException(400, "边车路径不能超过 255 字");
        }
        if (!ENDPOINT.matcher(t).matches() || t.contains("//") || t.contains("..")) {
            throw new BizException(400, "边车路径必须是站内相对路径，如 /v1/pano/caries");
        }
        return t;
    }

    /** 模型配置只接受 JSON 对象：阈值、语言、输入尺寸等；密钥请放边车自己的环境变量。 */
    private String normalizeConfig(String raw) {
        String t = trimToNull(raw);
        if (t == null) {
            return null;
        }
        if (t.length() > MAX_CONFIG_JSON) {
            throw new BizException(400, "模型配置不能超过 " + MAX_CONFIG_JSON + " 字");
        }
        JsonNode node = readTreeQuietly(t);
        if (node == null || !node.isObject()) {
            throw new BizException(400, "模型配置必须是 JSON 对象");
        }
        return t;
    }

    private String requireJson(String raw, String label) {
        String t = trimToNull(raw);
        if (t == null) {
            throw new BizException(400, label + "不能为空");
        }
        if (t.length() > MAX_FINDINGS_JSON) {
            throw new BizException(400, label + "不能超过 " + MAX_FINDINGS_JSON + " 字");
        }
        if (readTreeQuietly(t) == null) {
            throw new BizException(400, label + "不是合法的 JSON");
        }
        return t;
    }

    private JsonNode readTreeQuietly(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return mapper.readTree(json);
        } catch (IOException e) {
            return null;
        }
    }

    private static void putText(ObjectNode node, String key, String value) {
        if (value != null && !value.isBlank()) {
            node.put(key, value);
        }
    }

    private static boolean modalityMatches(String modelModality, String imageType) {
        if (modelModality == null || modelModality.isBlank() || "OTHER".equalsIgnoreCase(modelModality)) {
            return true;
        }
        return modelModality.equalsIgnoreCase(imageType);
    }

}

