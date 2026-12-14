-- =============================================================================
-- v23 AI 报表助理：医生绑定字段 + 权限种子
-- 目标库：MySQL 8（生产）。本脚本幂等，可重复执行。
-- 依赖：v22 口腔检查与知情同意脚本已执行。
-- =============================================================================

-- 1. 员工→医生绑定必须落在"账号×门店"粒度，不能放全局表 sys_user：
--    一个账号可管多家门店，而医生是门店内的，放全局表会串店。
-- MySQL 不支持 ADD COLUMN IF NOT EXISTS，用 information_schema 判断。
SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user_tenant' AND COLUMN_NAME = 'doctor_id'
);
SET @sql = IF(@col_exists = 0,
  'ALTER TABLE `sys_user_tenant` ADD COLUMN `doctor_id` BIGINT DEFAULT NULL COMMENT ''本门店绑定的医生ID，用于员工岗报表数据范围'' AFTER `role_code`',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2. AI 报表助理入口权限
INSERT INTO `sys_permission` (id, code, name, type, parent_code, path, icon, sort, status)
SELECT 9464, 'assistant:view', 'AI 报表助理', 'ACTION', NULL, NULL, NULL, 220, 1
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE code = 'assistant:view');

INSERT INTO `sys_role_permission` (id, role_code, perm_code)
SELECT 9328, 'PLATFORM_ADMIN', 'assistant:view'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE role_code = 'PLATFORM_ADMIN' AND perm_code = 'assistant:view');

INSERT INTO `sys_role_permission` (id, role_code, perm_code)
SELECT 9329, 'TENANT_ADMIN', 'assistant:view'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE role_code = 'TENANT_ADMIN' AND perm_code = 'assistant:view');

INSERT INTO `sys_role_permission` (id, role_code, perm_code)
SELECT 9189, 'STAFF', 'assistant:view'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE role_code = 'STAFF' AND perm_code = 'assistant:view');
