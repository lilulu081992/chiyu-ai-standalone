-- =============================================================================
-- v17：医生编号（门店内可读编号），替代界面上的雪花 ID（幂等，可重复执行）
--
-- 背景：预约排班「新增排班」原本让前台手填医生 ID（默认写死 3001），
--       填错即报 "医生不存在或已停用"，且后台没有任何医生维护入口。
--       本次给 doctor 增加 code（如 D001），界面一律展示编号+姓名。
--
-- 约定：code 在门店内唯一；留空时由后端按门店内最大序号 +1 自动生成。
--
-- 用法：docker exec -i chiyu-mysql mysql -uroot -p"$RP" chiyu_ai < schema-doctor-code-v17.sql
-- =============================================================================

SET NAMES utf8mb4;

-- ---------- 1. 加列（先查 information_schema，MySQL 8 不支持 ADD COLUMN IF NOT EXISTS） ----------
SET @has_code := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'doctor' AND COLUMN_NAME = 'code'
);
SET @ddl := IF(@has_code = 0,
    'ALTER TABLE `doctor` ADD COLUMN `code` VARCHAR(32) DEFAULT NULL COMMENT ''医生编号，门店内唯一，如 D001'' AFTER `tenant_id`',
    'SELECT ''doctor.code 已存在，跳过'' AS msg');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- 2. 回填存量：按门店内 id 顺序编 D001、D002…… ----------
UPDATE `doctor` d
JOIN (
    SELECT `id`, ROW_NUMBER() OVER (PARTITION BY `tenant_id` ORDER BY `id`) AS rn
    FROM `doctor`
    WHERE `code` IS NULL OR `code` = ''
) t ON d.`id` = t.`id`
SET d.`code` = CONCAT('D', LPAD(t.rn, 3, '0'));

-- ---------- 3. 唯一索引（先查是否存在同名索引） ----------
SET @has_idx := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'doctor' AND INDEX_NAME = 'uk_doctor_tenant_code'
);
SET @ddl := IF(@has_idx = 0,
    'ALTER TABLE `doctor` ADD UNIQUE KEY `uk_doctor_tenant_code` (`tenant_id`, `code`)',
    'SELECT ''uk_doctor_tenant_code 已存在，跳过'' AS msg');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- 4. 校验结果 ----------
SELECT `tenant_id`, `code`, `name`, `title`, `status`
FROM `doctor`
ORDER BY `tenant_id`, `code`;
