package com.chiyu.audit;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.AuditLog;
import com.chiyu.repository.AuditLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 审计日志写入与查询。
 * <p>
 * 写入用 {@link Propagation#REQUIRES_NEW}：业务失败要回滚，但"这次失败发生过"这件事必须留下来。
 * 如果和业务共用一个事务，报错退出时日志会被一起回滚掉——恰恰是最需要日志的时候没有日志。
 * <p>
 * 写入异常一律吞掉并只打应用日志：审计不能反向影响业务。
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final AuditLogMapper auditLogMapper;

    public AuditService(AuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String action, String targetType, String targetId, String detail,
                       String result, String errorMsg, String ip, int durationMs) {
        try {
            AuditLog entry = new AuditLog();
            entry.setTenantId(TenantContext.get());
            AuthUser user = AuthContext.get();
            if (user != null) {
                entry.setOperatorId(user.userId());
                entry.setOperatorName(user.username());
            } else {
                entry.setOperatorName("anonymous");
            }
            entry.setAction(action);
            entry.setTargetType(targetType);
            entry.setTargetId(targetId);
            entry.setDetail(truncate(detail, 1000));
            entry.setResult(result);
            entry.setErrorMsg(truncate(errorMsg, 500));
            entry.setIp(ip);
            entry.setDurationMs(durationMs);
            entry.setCreatedAt(LocalDateTime.now());
            auditLogMapper.insert(entry);
        } catch (RuntimeException e) {
            log.warn("审计日志写入失败，action={}，不影响业务", action, e);
        }
    }

    /**
     * 查询日志。平台管理员看全部，商户侧只看自己门店范围，由调用方传入作用域。
     */
    public List<AuditLog> query(List<Long> tenantScope, String action, String keyword,
                                LocalDateTime from, LocalDateTime to, int limit) {
        int size = Math.min(Math.max(limit, 1), 500);
        LambdaQueryWrapper<AuditLog> q = filter(tenantScope, action, keyword, from, to)
                .orderByDesc(AuditLog::getCreatedAt);
        pageable(q, size, 0);
        return auditLogMapper.selectList(q);
    }

    /**
     * 分页查询日志（列表页用）。
     * <p>
     * 先 count 再取一页：total 是分页器的地基，靠"这一页满了"猜有没有下一页，
     * 最后一页必然误导用户。排序除了时间还带 id：同一毫秒写入多条时（批量操作很常见），
     * 只按 created_at 排序在 MySQL 里顺序不稳定，翻页会出现重复或漏行。
     */
    public AuditPage queryPage(List<Long> tenantScope, String action, String keyword,
                               LocalDateTime from, LocalDateTime to, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        long total = auditLogMapper.selectCount(filter(tenantScope, action, keyword, from, to));
        if (total == 0) {
            return AuditPage.of(List.of(), 0, 1, safeSize);
        }
        int pages = (int) ((total + safeSize - 1) / safeSize);
        // 删除/筛选导致总量变小时，把页码拉回最后一页，而不是返回空列表
        int safePage = Math.min(Math.max(page, 1), pages);
        LambdaQueryWrapper<AuditLog> q = filter(tenantScope, action, keyword, from, to)
                .orderByDesc(AuditLog::getCreatedAt)
                .orderByDesc(AuditLog::getId);
        pageable(q, safeSize, (long) (safePage - 1) * safeSize);
        return AuditPage.of(auditLogMapper.selectList(q), total, safePage, safeSize);
    }

    /** 筛选条件集中一处，count 与 select 必须用同一套条件，否则总数和列表对不上 */
    private LambdaQueryWrapper<AuditLog> filter(List<Long> tenantScope, String action, String keyword,
                                                LocalDateTime from, LocalDateTime to) {
        LambdaQueryWrapper<AuditLog> q = new LambdaQueryWrapper<>();
        if (tenantScope != null && !tenantScope.isEmpty()) {
            q.in(AuditLog::getTenantId, tenantScope);
        }
        if (action != null && !action.isBlank()) {
            q.eq(AuditLog::getAction, action);
        }
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            q.and(w -> w.like(AuditLog::getOperatorName, k)
                    .or().like(AuditLog::getTargetId, k)
                    .or().like(AuditLog::getDetail, k));
        }
        if (from != null) {
            q.ge(AuditLog::getCreatedAt, from);
        }
        if (to != null) {
            q.le(AuditLog::getCreatedAt, to);
        }
        return q;
    }

    /**
     * 追加 LIMIT/OFFSET。用 last() 而不是 MyBatis-Plus 的 Page：
     * 本服务在事务内读，分页参数已经在上面做过边界收敛，不接受外部拼接的 SQL。
     */
    private void pageable(LambdaQueryWrapper<AuditLog> q, int size, long offset) {
        q.last("LIMIT " + size + " OFFSET " + Math.max(offset, 0));
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }
}
