package com.chiyu.backup;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 每日定时备份。默认 02:30 执行，可用 chiyu.backup.cron 调整。
 * 每个门店是否参与由 backup_config.auto_backup 控制；当天已有成功 AUTO 备份会跳过。
 */
@Component
public class BackupScheduler {

    private static final Logger log = LoggerFactory.getLogger(BackupScheduler.class);

    private final BackupService backupService;

    private final boolean enabled;

    public BackupScheduler(BackupService backupService,
                           @Value("${chiyu.backup.auto-enabled:true}") boolean enabled) {
        this.backupService = backupService;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${chiyu.backup.cron:0 30 2 * * ?}")
    public void dailyBackup() {
        if (!enabled) {
            return;
        }
        try {
            int count = backupService.runAutoBackups();
            if (count > 0) {
                log.info("每日自动备份完成，门店数：{}", count);
            }
        } catch (RuntimeException e) {
            log.error("每日自动备份异常：{}", e.getMessage(), e);
        }
    }
}
