-- =============================================================================
-- v26：门店级多模型配置（模型名 + Base URL），多场景（报表助理 / AI 电话）共用
-- 前置：v25 的 tenant_llm_config / ai_assistant_usage 已存在。
-- 幂等：通过 information_schema 判断列是否存在，重复执行安全。
-- 兼容：旧记录缺列时由默认值 deepseek-chat / 官方地址补齐，Key 密文不受影响。
-- =============================================================================

SET @db := DATABASE();

-- 1. 模型名
SET @has_model := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'tenant_llm_config' AND COLUMN_NAME = 'model'
);
SET @ddl := IF(@has_model = 0,
  'ALTER TABLE `tenant_llm_config` ADD COLUMN `model` VARCHAR(128) NOT NULL DEFAULT ''deepseek-chat'' COMMENT ''模型名，门店可选'' AFTER `provider`',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. OpenAI 兼容网关地址
SET @has_url := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'tenant_llm_config' AND COLUMN_NAME = 'base_url'
);
SET @ddl := IF(@has_url = 0,
  'ALTER TABLE `tenant_llm_config` ADD COLUMN `base_url` VARCHAR(512) NOT NULL DEFAULT ''https://api.deepseek.com'' COMMENT ''OpenAI兼容网关地址'' AFTER `model`',
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
