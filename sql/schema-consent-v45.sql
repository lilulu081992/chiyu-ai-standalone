-- =============================================================================
-- v45：知情同意书签名与作废留痕
-- =============================================================================
-- 覆盖范围（README「v45 新增：同意书签名与作废留痕」）：
--   1. consent_document 增 signature_url：电子签名图片地址（http(s) 或站内路径）
--   2. consent_document 增 void_at：作废时间，配合 void_reason 形成完整留痕
--
-- 已有能力保持不动：签署时正文已快照到 content（模板后续修改不影响历史单），
-- 已签署不可编辑正文、作废只改状态不物理删除。
--
-- 执行：mysql -u<user> -p<pwd> <db> < sql/schema-consent-v45.sql
-- 幂等：加列前先查 information_schema。
-- 回退：ALTER TABLE consent_document DROP COLUMN void_at, DROP COLUMN signature_url;
-- =============================================================================

SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS `v45_add_column`;
DELIMITER $$
CREATE PROCEDURE `v45_add_column`(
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

CALL v45_add_column('consent_document', 'signature_url',
    "VARCHAR(500) DEFAULT NULL COMMENT '签名图片地址，http(s) 或站内路径' AFTER `sign_method`");
CALL v45_add_column('consent_document', 'void_at',
    "DATETIME DEFAULT NULL COMMENT '作废时间' AFTER `void_reason`");

DROP PROCEDURE IF EXISTS `v45_add_column`;
