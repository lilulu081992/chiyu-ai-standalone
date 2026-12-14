package com.chiyu.dto;

import java.util.List;

/** 影像中心的写入命令。 */
public final class ImagingCommands {

    private ImagingCommands() {
    }

    /**
     * 单条标注。
     * <p>
     * {@code dataJson} 是归一化坐标（0~1）的原始 JSON，服务端不解释具体形状：
     * 前端新增标注类型（角度、椭圆等）时不必改表结构，只要坐标仍是相对位置即可。
     */
    public record AnnotationCommand(String annoType, String label, String dataJson, String color) {
    }

    /** 整份标注一次性覆盖（与源系统「按影像指纹存取」的语义一致）。 */
    public record AnnotationBatch(List<AnnotationCommand> annos) {
    }

    /**
     * 报告保存；finalized=true 表示定稿，会同时把检查单推进到已出报告。
     * <p>
     * 字段不叫 finalize：record 的访问器会与 {@link Object#finalize()} 冲突，编译直接报错。
     */
    public record ReportCommand(String findings, String conclusion, String suggestion,
                                String reportDoctor, Boolean finalized) {
    }
}
