package com.chiyu.feedback;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Feedback;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.FeedbackCommand;
import com.chiyu.dto.FeedbackReplyCommand;
import com.chiyu.dto.FeedbackView;
import com.chiyu.repository.FeedbackMapper;
import com.chiyu.repository.TenantMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 使用反馈。
 * <p>
 * 商户提问题、运营回问题。可见范围与操作权限分开：
 * 商户只能看到自己门店的反馈且只能提交；回复只对平台运营开放。
 */
@Service
public class FeedbackService {

    private static final Set<String> CATEGORIES = Set.of("功能建议", "使用问题", "数据错误", "其他");
    private static final int MAX_LIMIT = 500;

    private final FeedbackMapper feedbackMapper;
    private final TenantMapper tenantMapper;

    public FeedbackService(FeedbackMapper feedbackMapper, TenantMapper tenantMapper) {
        this.feedbackMapper = feedbackMapper;
        this.tenantMapper = tenantMapper;
    }

    /**
     * 反馈列表。平台看全部（可跨门店），商户只看当前门店。
     * 表本身参与租户插件过滤，这里再显式加一次门店条件，避免多门店账号未选门店时串数据。
     */
    public List<FeedbackView> list(String status, int limit) {
        AuthUser me = AuthContext.require();
        Long tenantId = TenantContext.get();
        if (!me.isPlatform() && tenantId == null) {
            return List.of();
        }
        LambdaQueryWrapper<Feedback> query = new LambdaQueryWrapper<Feedback>()
                .orderByDesc(Feedback::getCreatedAt)
                .last("LIMIT " + Math.min(Math.max(limit, 1), MAX_LIMIT));
        if (!me.isPlatform()) {
            query.eq(Feedback::getTenantId, tenantId);
        }
        if (status != null && !status.isBlank()) {
            query.eq(Feedback::getStatus, status.trim());
        }
        List<Feedback> rows = feedbackMapper.selectList(query);
        Map<Long, String> names = tenantNames(rows);
        return rows.stream().map(f -> view(f, names.get(f.getTenantId()))).toList();
    }

    /** 商户提交反馈：门店取当前上下文，提交人取登录态 */
    @Transactional
    public FeedbackView submit(FeedbackCommand cmd) {
        AuthUser me = AuthContext.require();
        Long tenantId = TenantContext.get();
        if (tenantId == null) {
            throw new BizException(40050, "请先选择门店再提交反馈");
        }
        LocalDateTime now = LocalDateTime.now();
        Feedback feedback = new Feedback();
        feedback.setTenantId(tenantId);
        feedback.setUserId(me.userId());
        feedback.setUserName(displayName(me));
        feedback.setCategory(normalizeCategory(cmd.category()));
        feedback.setContent(cmd.content().trim());
        feedback.setContact(trimToNull(cmd.contact()));
        feedback.setStatus("PENDING");
        feedback.setCreatedAt(now);
        feedback.setUpdatedAt(now);
        feedbackMapper.insert(feedback);

        Tenant tenant = tenantMapper.selectById(tenantId);
        return view(feedback, tenant == null ? null : tenant.getName());
    }

    /** 平台运营回复反馈：写入回复内容并把状态置为已回复 */
    @Transactional
    public FeedbackView reply(Long id, FeedbackReplyCommand cmd) {
        AuthUser me = AuthContext.require();
        if (!me.isPlatform()) {
            throw new BizException(40350, "只有平台运营可以回复反馈");
        }
        Feedback feedback = feedbackMapper.selectById(id);
        if (feedback == null) {
            throw new BizException(40450, "反馈不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        feedback.setReply(cmd.reply().trim());
        feedback.setStatus("REPLIED");
        feedback.setRepliedBy(displayName(me));
        feedback.setRepliedAt(now);
        feedback.setUpdatedAt(now);
        feedbackMapper.updateById(feedback);

        Tenant tenant = tenantMapper.selectById(feedback.getTenantId());
        return view(feedback, tenant == null ? null : tenant.getName());
    }

    private Map<Long, String> tenantNames(List<Feedback> rows) {
        Set<Long> ids = rows.stream().map(Feedback::getTenantId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return tenantMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Tenant::getId, Tenant::getName, (a, b) -> a));
    }

    private FeedbackView view(Feedback f, String tenantName) {
        return new FeedbackView(f.getId(), f.getTenantId(), tenantName,
                f.getUserId(), f.getUserName(), f.getCategory(), f.getContent(), f.getContact(),
                f.getStatus(), f.getReply(), f.getRepliedBy(), f.getRepliedAt(), f.getCreatedAt());
    }

    private String normalizeCategory(String raw) {
        String value = trimToNull(raw);
        return value != null && CATEGORIES.contains(value) ? value : "其他";
    }

    private String displayName(AuthUser user) {
        String name = trimToNull(user.displayName());
        return name == null ? user.username() : name;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
