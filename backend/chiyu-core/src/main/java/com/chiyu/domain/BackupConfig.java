package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 备份配置（每门店一条）。
 * <p>
 * 后台守护的三条底线：还原前先自动备份（默认开）、备份文件放哪可以自己定、
 * 过期备份按保留天数清理，避免磁盘被历史快照占满。
 */
@Data
@TableName("backup_config")
public class BackupConfig {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 还原前自动备份，1=开启 */
    private Integer autoBeforeRestore;

    /** 每日定时自动备份，1=开启 */
    private Integer autoBackup;

    /** 保留天数，0 表示永久保留 */
    private Integer keepDays;

    /** 自定义备份目录，空则表示用应用默认目录 */
    private String dir;

    private LocalDateTime lastBackupAt;

    private String lastBackupBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
