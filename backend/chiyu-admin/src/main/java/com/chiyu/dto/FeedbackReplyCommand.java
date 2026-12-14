package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 平台运营回复反馈 */
public record FeedbackReplyCommand(
        @NotBlank(message = "回复内容不能为空")
        @Size(max = 2000, message = "回复内容最多 2000 字") String reply) {
}
