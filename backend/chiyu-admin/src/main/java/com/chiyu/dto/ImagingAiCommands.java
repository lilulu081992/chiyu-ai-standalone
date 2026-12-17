package com.chiyu.dto;

import java.util.List;

/** 影像 AI 的写入命令（v46）。 */
public final class ImagingAiCommands {

    private ImagingAiCommands() {
    }

    /**
     * 模型登记。模型文件与密钥不入库，{@code configJson} 只放阈值、语言等非敏感参数。
     * <p>
     * {@code endpointPath} 是边车相对路径（如 {@code /v1/pano/caries}），必须是站内相对路径，
     * 服务端会拒绝绝对地址，避免把「模型登记」变成任意地址请求（SSRF）。
     */
    public record ModelCommand(
            String modelCode,
            String modelName,
            String version,
            String modality,
            String endpointPath,
            String configJson,
            String remark) {
    }

    /** 医生对 AI 结论的纠正；{@code afterJson} 是纠正后的完整结论，服务端只校验是合法 JSON。 */
    public record CorrectionCommand(String afterJson, String reason) {
    }

    /** 训练集导出：按推理 ID 导出只读快照，导出后不再随纠改变动。 */
    public record ExportCommand(List<Long> inferenceIds, String note) {
    }
}
