package com.chiyu.dto;

import java.time.LocalDateTime;

/**
 * 反馈视图。
 *
 * @param tenantName 门店名称，平台侧跨门店查看时用于区分来源
 */
public record FeedbackView(Long id, Long tenantId, String tenantName,
                           Long userId, String userName,
                           String category, String content, String contact,
                           String status, String reply, String repliedBy,
                           LocalDateTime repliedAt, LocalDateTime createdAt) {
}
