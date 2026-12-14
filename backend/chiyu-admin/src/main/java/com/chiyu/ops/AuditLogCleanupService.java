package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.repository.AuditLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 审计日志定时清理（清单 #33）。
 * <p>
 * 每周日凌晨 3 点执行一次，删除超过保留期的审计日志。默认保留 90 天，
 * 可通过 {@code chiyu.audit.retention-days} 调整；设为 0 表示禁用清理。
 * 清理范围只有审计日志，业务数据与操作流水一律不动。
 */
@Service
public class AuditLogCleanupService {

    private static final Logger log = LoggerFactory.getLogger(AuditLogCleanupService.class);

    private final AuditLogMapper auditLogMapper;
    private final int retentionDays;

    public AuditLogCleanupService(AuditLogMapper auditLogMapper,
                                  @Value("${chiyu.audit.retention-days:90}") int retentionDays) {
        this.auditLogMapper = auditLogMapper;
        this.retentionDays = retentionDays;
    }

    /** 每周日 03:00 执行；返回清理条数，供测试与手动核对 */
    @Scheduled(cron = "${chiyu.audit.cleanup-cron:0 0 3 * * SUN}")
    public int cleanup() {
        if (retentionDays <= 0) {
            return 0;
        }
        LocalDateTime before = LocalDateTime.now().minusDays(retentionDays);
        int deleted = auditLogMapper.delete(new LambdaQueryWrapper<com.chiyu.domain.AuditLog>()
                .lt(com.chiyu.domain.AuditLog::getCreatedAt, before));
        if (deleted > 0) {
            log.info("审计日志清理完成：删除 {} 天前记录 {} 条", retentionDays, deleted);
        }
        return deleted;
    }
}
