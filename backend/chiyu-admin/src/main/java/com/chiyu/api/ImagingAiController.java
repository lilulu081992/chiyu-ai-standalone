package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.ImagingAiInference;
import com.chiyu.domain.ImagingCorrection;
import com.chiyu.domain.ImagingModel;
import com.chiyu.domain.ImagingTrainSample;
import com.chiyu.dto.ImagingAiCommands.CorrectionCommand;
import com.chiyu.dto.ImagingAiCommands.ExportCommand;
import com.chiyu.dto.ImagingAiCommands.ModelCommand;
import com.chiyu.imaging.ImagingAiService;
import com.chiyu.imaging.ImagingAiService.AiStatus;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 影像 AI（v46）：模型登记、推理、纠错、训练集导出。
 * <p>
 * 推理与纠错复用影像中心的查看/维护权限；导出训练集需要单独的
 * {@code clinic:imaging:ai:export}，因为快照会被带出门店。
 */
@Tag(name = "影像 AI")
@RestController
@RequestMapping("/api/v1/clinic/imaging/ai")
public class ImagingAiController {

    private final ImagingAiService service;

    public ImagingAiController(ImagingAiService service) {
        this.service = service;
    }

    /** 边车是否已接入；未接入时前端只显示「人工阅片」，不提供「AI 推理」按钮。 */
    @RequiresPerm(Perm.IMAGING_VIEW)
    @GetMapping("/status")
    public R<AiStatus> status() {
        return R.ok(service.status());
    }

    @RequiresPerm(Perm.IMAGING_VIEW)
    @GetMapping("/models")
    public R<List<ImagingModel>> models() {
        return R.ok(service.models());
    }

    @RequiresPerm(Perm.IMAGING_MANAGE)
    @Audited(action = "CLINIC_IMAGING_AI_MODEL_CREATE", targetType = "IMAGING_MODEL")
    @PostMapping("/models")
    public R<ImagingModel> createModel(@RequestBody ModelCommand cmd) {
        return R.ok(service.createModel(cmd));
    }

    @RequiresPerm(Perm.IMAGING_MANAGE)
    @Audited(action = "CLINIC_IMAGING_AI_MODEL_UPDATE", targetType = "IMAGING_MODEL", targetIdArg = 0)
    @PutMapping("/models/{id}")
    public R<ImagingModel> updateModel(@PathVariable Long id, @RequestBody ModelCommand cmd) {
        return R.ok(service.updateModel(id, cmd));
    }

    @RequiresPerm(Perm.IMAGING_MANAGE)
    @Audited(action = "CLINIC_IMAGING_AI_MODEL_DISABLE", targetType = "IMAGING_MODEL", targetIdArg = 0)
    @PostMapping("/models/{id}/disable")
    public R<ImagingModel> disableModel(@PathVariable Long id) {
        return R.ok(service.disableModel(id));
    }

    /** 发起一次推理；modelId 省略时按影像类型自动挑启用的模型。 */
    @RequiresPerm(Perm.IMAGING_MANAGE)
    @Audited(action = "CLINIC_IMAGING_AI_INFER", targetType = "IMAGING_STUDY", targetIdArg = 0)
    @PostMapping("/studies/{studyId}/infer")
    public R<ImagingAiInference> infer(@PathVariable Long studyId,
                                       @RequestParam(required = false) Long modelId) {
        return R.ok(service.infer(studyId, modelId));
    }

    @RequiresPerm(Perm.IMAGING_VIEW)
    @GetMapping("/studies/{studyId}/inferences")
    public R<List<ImagingAiInference>> inferences(@PathVariable Long studyId) {
        return R.ok(service.inferences(studyId));
    }

    @RequiresPerm(Perm.IMAGING_MANAGE)
    @Audited(action = "CLINIC_IMAGING_AI_CORRECT", targetType = "IMAGING_INFERENCE", targetIdArg = 0)
    @PostMapping("/inferences/{id}/corrections")
    public R<ImagingCorrection> correct(@PathVariable Long id, @RequestBody CorrectionCommand cmd) {
        return R.ok(service.correct(id, cmd));
    }

    @RequiresPerm(Perm.IMAGING_VIEW)
    @GetMapping("/inferences/{id}/corrections")
    public R<List<ImagingCorrection>> corrections(@PathVariable Long id) {
        return R.ok(service.corrections(id));
    }

    /** 训练集导出：返回固化后的快照记录，导出内容不再随之后的纠正变化。 */
    @RequiresPerm(Perm.CLINIC_IMAGING_AI_EXPORT)
    @Audited(action = "CLINIC_IMAGING_AI_EXPORT", targetType = "IMAGING_TRAIN_SAMPLE")
    @PostMapping("/train-samples/export")
    public R<List<ImagingTrainSample>> export(@RequestBody ExportCommand cmd) {
        return R.ok(service.exportSamples(cmd == null ? null : cmd.inferenceIds(),
                cmd == null ? null : cmd.note()));
    }
}
