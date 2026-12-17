-- =============================================================================
-- v43：分诊叫号（到诊后排队、叫号、过号、重呼）
-- =============================================================================
-- 覆盖范围（README「v43 新增：分诊叫号」）：
--   1. clinic_visit 增 queue_no / priority / called_at / called_by / skip_count
--   2. 唯一键 uk_cv_queue：同店同日不能重号，并发叫号由数据库兜底
--   3. 权限点 clinic:triage:view（MENU，路径 triage）/ clinic:triage:manage
--
-- 为什么不新建 triage_queue 表：
--   clinic_visit 本来就是「到诊 → 候诊 → 接诊 → 完成」的队列行，再加一张队列表会让
--   同一患者出现两个状态、两个号码。分诊真正缺的是优先级、叫号时间与过号次数，
--   三个字段加在既有队列上即可，状态机仍然只有一套。
--
-- 执行：mysql -u<user> -p<pwd> <db> < sql/schema-triage-v43.sql
--
-- 幂等策略：加列/加索引先查 information_schema；权限点用 INSERT IGNORE。
-- 只增不删：新列均可空或带默认值，存量就诊记录的 queue_no 为空，按「未入队」处理，
-- 需要时在分诊页点「补入队」补号，不回溯改历史数据。
-- 回退：DROP INDEX uk_cv_queue，DROP 五个新列，再删两个权限点。
-- =============================================================================

SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS `v43_add_column`;
DELIMITER $$
CREATE PROCEDURE `v43_add_column`(
    IN p_table VARCHAR(64),
    IN p_column VARCHAR(64),
    IN p_definition VARCHAR(255)
)
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = p_table AND COLUMN_NAME = p_column
    ) THEN
        SET @ddl = CONCAT('ALTER TABLE `', p_table, '` ADD COLUMN `', p_column, '` ', p_definition);
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$
DELIMITER ;

DROP PROCEDURE IF EXISTS `v43_add_index`;
DELIMITER $$
CREATE PROCEDURE `v43_add_index`(
    IN p_table VARCHAR(64),
    IN p_index VARCHAR(64),
    IN p_definition VARCHAR(255)
)
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = p_table AND INDEX_NAME = p_index
    ) THEN
        SET @ddl = CONCAT('ALTER TABLE `', p_table, '` ADD ', p_definition);
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$
DELIMITER ;

-- -----------------------------------------------------------------------------
-- 1. 分诊字段
--    queue_no 与预约号票共用一套序列（取两表当日最大号 + 1），
--    候诊屏与分诊页对同一患者显示同一个号码。
-- -----------------------------------------------------------------------------
CALL v43_add_column('clinic_visit', 'queue_no',
    "INT DEFAULT NULL COMMENT '分诊号，同店同日递增，空=未入队' AFTER `room`");
CALL v43_add_column('clinic_visit', 'priority',
    "VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/URGENT/VIP，叫号时优先' AFTER `queue_no`");
CALL v43_add_column('clinic_visit', 'called_at',
    "DATETIME DEFAULT NULL COMMENT '最近一次叫号时间' AFTER `priority`");
CALL v43_add_column('clinic_visit', 'called_by',
    "VARCHAR(64) DEFAULT NULL COMMENT '叫号操作人' AFTER `called_at`");
CALL v43_add_column('clinic_visit', 'skip_count',
    "INT NOT NULL DEFAULT 0 COMMENT '过号次数，重呼成功后不再清零' AFTER `called_by`");

CALL v43_add_index('clinic_visit', 'uk_cv_queue',
    'UNIQUE KEY `uk_cv_queue` (`tenant_id`, `visit_date`, `queue_no`)');

-- -----------------------------------------------------------------------------
-- 2. 权限点：分诊叫号是「诊疗」组里的独立页面，view 用 MENU 驱动导航。
-- -----------------------------------------------------------------------------
SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:triage:view',   '分诊叫号',       'MENU',   NULL, 'triage', 'bell', 82, 1),
(@perm_base + 2, 'clinic:triage:manage', '叫号与接诊操作', 'ACTION', NULL, NULL, NULL, 236, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:triage:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:triage:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:triage:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:triage:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:triage:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:triage:manage');

DROP PROCEDURE IF EXISTS `v43_add_column`;
DROP PROCEDURE IF EXISTS `v43_add_index`;

-- =============================================================================
-- 回退（确认没有门店在用分诊页时执行）：
--   ALTER TABLE `clinic_visit` DROP INDEX `uk_cv_queue`;
--   ALTER TABLE `clinic_visit` DROP COLUMN `skip_count`, DROP COLUMN `called_by`,
--     DROP COLUMN `called_at`, DROP COLUMN `priority`, DROP COLUMN `queue_no`;
--   DELETE FROM sys_role_permission WHERE perm_code LIKE 'clinic:triage:%';
--   DELETE FROM sys_permission WHERE code LIKE 'clinic:triage:%';
-- =============================================================================
