-- v18：小程序患者登录手机号明文记录。
-- 脱敏值仍用于对外展示；明文仅供后台患者档案关联、建档与检索使用。
-- 本脚本可重复执行：加列前先查 information_schema。
SET NAMES utf8mb4;

SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'patient' AND column_name = 'phone'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE patient ADD COLUMN phone VARCHAR(32) DEFAULT NULL COMMENT ''小程序登录手机号（明文，仅后台使用）'' AFTER phone_masked',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 已关联档案的老用户，用门诊档案里的完整手机号回填
UPDATE patient p
JOIN clinic_patient cp ON cp.patient_id = p.id
SET p.phone = cp.phone,
    p.phone_masked = COALESCE(p.phone_masked, cp.phone_masked)
WHERE p.phone IS NULL AND cp.phone IS NOT NULL AND cp.phone <> '';

SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'patient' AND index_name = 'idx_patient_phone'
);
SET @ddl := IF(@idx_exists = 0,
    'ALTER TABLE patient ADD INDEX idx_patient_phone (phone)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
