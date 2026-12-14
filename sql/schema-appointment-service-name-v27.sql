-- =============================================================================
-- v27：预约表增加项目名称冗余列（清单 #38）
-- 手工预约的项目原本传了但后端未存库，列表无法展示。
-- 幂等：通过 information_schema 判断列是否存在。
-- =============================================================================

SET @db := DATABASE();
SET @has_col := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'appointment' AND COLUMN_NAME = 'service_name'
);
SET @ddl := IF(@has_col = 0,
  'ALTER TABLE `appointment` ADD COLUMN `service_name` VARCHAR(100) DEFAULT NULL COMMENT ''项目名称(手工预约自由录入)'' AFTER `service_item_id`',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
