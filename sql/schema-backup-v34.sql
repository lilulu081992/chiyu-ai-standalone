-- -----------------------------------------------------------------------------
-- v34 备份中心：备份配置 + 备份记录
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `backup_config` (
  `id`                  BIGINT       NOT NULL,
  `tenant_id`           BIGINT       NOT NULL,
  `auto_before_restore` TINYINT      NOT NULL DEFAULT 1 COMMENT '还原前自动备份，默认开启',
  `keep_days`           INT          NOT NULL DEFAULT 30 COMMENT '备份保留天数，0=永久',
  `dir`                 VARCHAR(255) DEFAULT NULL COMMENT '自定义备份目录，空=应用默认目录',
  `last_backup_at`      DATETIME     DEFAULT NULL,
  `last_backup_by`      VARCHAR(64)  DEFAULT NULL,
  `created_at`          DATETIME     DEFAULT NULL,
  `updated_at`          DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_backup_config` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='备份配置';

CREATE TABLE IF NOT EXISTS `backup_record` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL,
  `backup_no`   VARCHAR(32)  NOT NULL,
  `mode`        VARCHAR(16)  NOT NULL COMMENT 'MANUAL/AUTO/PRE_RESTORE',
  `file_name`   VARCHAR(160) DEFAULT NULL,
  `dir`         VARCHAR(255) DEFAULT NULL,
  `size_bytes`  BIGINT       NOT NULL DEFAULT 0,
  `table_count` INT          NOT NULL DEFAULT 0,
  `row_count`   BIGINT       NOT NULL DEFAULT 0,
  `status`      VARCHAR(16)  NOT NULL COMMENT 'SUCCESS/FAILED',
  `remark`      VARCHAR(255) DEFAULT NULL,
  `created_by`  VARCHAR(64)  DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_backup_created` (`tenant_id`, `created_at`),
  UNIQUE KEY `uk_backup_no` (`tenant_id`, `backup_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='备份记录';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:backup:view',   '备份中心',   'MENU',   NULL, 'backup', 'database', 99, 1),
(@perm_base + 2, 'clinic:backup:manage', '备份与还原', 'ACTION', NULL, NULL, NULL, 222, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:backup:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:backup:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:backup:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:backup:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:backup:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:backup:manage');
