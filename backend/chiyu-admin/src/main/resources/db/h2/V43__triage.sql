-- =============================================================================
-- v43 单机版（H2 文件库）增量升级脚本：分诊叫号
-- -----------------------------------------------------------------------------
-- 对应 MySQL 增量脚本 sql/schema-triage-v43.sql。
-- 号票直接落在 clinic_visit 上，与候诊屏共用同一个号，因此只加列 + 唯一号票索引。
-- 幂等写法同 V41/V42：ADD COLUMN IF NOT EXISTS / CREATE INDEX IF NOT EXISTS。
-- =============================================================================

-- ---------- 就诊：号票、优先级、叫号留痕 ----------
ALTER TABLE clinic_visit ADD COLUMN IF NOT EXISTS queue_no INT DEFAULT NULL;
ALTER TABLE clinic_visit ADD COLUMN IF NOT EXISTS priority VARCHAR(16) DEFAULT 'NORMAL';
ALTER TABLE clinic_visit ADD COLUMN IF NOT EXISTS called_at DATETIME;
ALTER TABLE clinic_visit ADD COLUMN IF NOT EXISTS called_by VARCHAR(64);
ALTER TABLE clinic_visit ADD COLUMN IF NOT EXISTS skip_count INT DEFAULT 0;

-- 同店同日号票唯一；queue_no 为 NULL 时不参与约束，因此存量就诊不受影响。
-- 用唯一索引而不是表约束，是为了让「已建过」判断保持幂等。
CREATE UNIQUE INDEX IF NOT EXISTS uk_cv_queue ON clinic_visit (tenant_id, visit_date, queue_no);

-- ---------- 权限种子 ----------
MERGE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) KEY(id) VALUES
(9490, 'clinic:triage:view',   '分诊叫号',       'MENU',   NULL, 'triage', 'bell', 82, 1),
(9491, 'clinic:triage:manage', '叫号与接诊操作', 'ACTION', NULL, NULL, NULL, 236, 1);

MERGE INTO sys_role_permission (id, role_code, perm_code) KEY(id) VALUES
(9423, 'PLATFORM_ADMIN', 'clinic:triage:view'),
(9424, 'PLATFORM_ADMIN', 'clinic:triage:manage'),
(9425, 'TENANT_ADMIN',   'clinic:triage:view'),
(9426, 'TENANT_ADMIN',   'clinic:triage:manage'),
(9427, 'STAFF',          'clinic:triage:view'),
(9428, 'STAFF',          'clinic:triage:manage');
