-- =============================================================================
-- v9 存量库兼容：appointment 表补齐 patient_id 列与索引（幂等，可重复执行）
-- -----------------------------------------------------------------------------
-- 背景：早期生产库的 appointment 表没有 patient_id，v7 预约排班日历查询会报
--       Unknown column 'patient_id' in 'field list'。
-- 用法：docker exec -i chiyu-mysql mysql -uroot -p"$RP" chiyu_ai < data-appointment-v9.sql
-- =============================================================================

SET NAMES utf8mb4;
SET @db := DATABASE();

-- ---------- 1. 补列 ----------
SELECT COUNT(*) INTO @has_col
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'appointment' AND COLUMN_NAME = 'patient_id';

SET @sql := IF(@has_col = 0,
  'ALTER TABLE appointment ADD COLUMN patient_id BIGINT DEFAULT NULL COMMENT ''来源患者（小程序）'' AFTER session_id',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- 2. 补索引 ----------
SELECT COUNT(*) INTO @has_idx
FROM information_schema.STATISTICS
WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'appointment' AND INDEX_NAME = 'idx_appoint_patient';

SET @sql := IF(@has_idx = 0,
  'ALTER TABLE appointment ADD KEY idx_appoint_patient (tenant_id, patient_id, appoint_date)',
  'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SELECT COLUMN_NAME, COLUMN_TYPE FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'appointment' AND COLUMN_NAME = 'patient_id';
