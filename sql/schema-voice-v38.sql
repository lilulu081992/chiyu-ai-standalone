-- -----------------------------------------------------------------------------
-- v38 语音助手热词：牙科热词库（用于语音转写联想、命中统计）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `hotword` (
  `id`         BIGINT       NOT NULL,
  `tenant_id`  BIGINT       NOT NULL,
  `word`       VARCHAR(64)  NOT NULL,
  `category`   VARCHAR(32)  DEFAULT NULL,
  `sort_no`    INT          NOT NULL DEFAULT 0,
  `builtin`    TINYINT      NOT NULL DEFAULT 0 COMMENT '内置词不可删除，只能停用',
  `enabled`    TINYINT      NOT NULL DEFAULT 1,
  `hit_count`  INT          NOT NULL DEFAULT 0 COMMENT '语音转写命中次数',
  `created_at` DATETIME     DEFAULT NULL,
  `updated_at` DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_hotword` (`tenant_id`, `word`),
  KEY `idx_hotword_cat` (`tenant_id`, `category`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='牙科热词';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:voice:view',   '语音助手', 'MENU',   NULL, 'voice', 'mic', 103, 1),
(@perm_base + 2, 'clinic:voice:manage', '热词维护', 'ACTION', NULL, NULL, NULL, 226, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:voice:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:voice:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:voice:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:voice:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:voice:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:voice:manage');
