-- =============================================================================
-- v45 单机版（H2 文件库）增量升级脚本：同意书真实签署
-- -----------------------------------------------------------------------------
-- 对应 MySQL 增量脚本 sql/schema-consent-v45.sql。
-- 签署页改为手写签名图片留档，作废动作记录时间，两列均可空，历史同意书不受影响。
-- =============================================================================

ALTER TABLE consent_document ADD COLUMN IF NOT EXISTS signature_url VARCHAR(500);
ALTER TABLE consent_document ADD COLUMN IF NOT EXISTS void_at DATETIME;
