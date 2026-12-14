package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 商户提交使用反馈 */
public record FeedbackCommand(
        @Size(max = 32, message = "反馈类型过长") String category,
        @NotBlank(message = "反馈内容不能为空")
        @Size(max = 2000, message = "反馈内容最多 2000 字") String content,
        @Size(max = 64, message = "联系方式最多 64 字") String contact) {
}
