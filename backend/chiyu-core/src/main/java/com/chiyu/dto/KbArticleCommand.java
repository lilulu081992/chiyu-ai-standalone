package com.chiyu.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 知识库条目维护参数。
 * <p>
 * {@code keywords} 是最关键的字段：患者不会照着你写的问法提问，
 * "能刷医保吗""医保卡能用吗""医保报销吗"都要能命中同一条，靠的就是别名。
 */
public record KbArticleCommand(
        @NotBlank(message = "不能为空") String question,
        @NotBlank(message = "不能为空") String answer,
        String keywords,
        String category,
        Integer priority,
        Integer status) {
}
