package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 备份记录（迁移自「智齿云」backup_records）。
 * <p>
 * 一条记录对应磁盘上的一个 JSON 快照文件，含行数与体积，
 * 还原前会再插一条 PRE_RESTORE 记录，出问题能退回原样。
 */
@Data
@TableName("backup_record")
public class BackupRecord {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String backupNo;

    /** MANUAL / AUTO / PRE_RESTORE */
    private String mode;

    private String fileName;

    private String dir;

    private Long sizeBytes;

    private Integer tableCount;

    private Long rowCount;

    /** SUCCESS / FAILED */
    private String status;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;
}
