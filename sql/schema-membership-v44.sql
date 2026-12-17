-- =============================================================================
-- v44：会员等级与折扣
-- =============================================================================
-- 覆盖范围（README「v44 新增：会员等级与折扣」）：
--   1. 新增 membership_rule：门店可配的等级门槛、折扣率、积分倍率
--   2. clinic_patient 增 member_level / member_since / total_spent
--   3. 权限点 clinic:member:view（MENU，路径 members）/ clinic:member:manage
--
-- 口径：
--   total_spent = 该患者所有有效账单的「实收 - 已退」累计，由 payment 流水重算，不手工维护。
--   等级 = 门槛 <= total_spent 的最高一档；升级只升不降，降级需人工处理，避免患者余额波动导致权益反复。
--   折扣率是「折后价 / 原价」，0.9000 = 9 折；折扣金额 = 金额 × (1 - 折扣率)，由调用方在报价时固化。
--
-- 执行：mysql -u<user> -p<pwd> <db> < sql/schema-membership-v44.sql
-- 幂等：加列/加索引先查 information_schema；权限点 INSERT IGNORE。
-- 回退：DROP TABLE membership_rule，DROP 三个新增列，再删两个权限点。
-- =============================================================================

SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS `v44_add_column`;
DELIMITER $$
CREATE PROCEDURE `v44_add_column`(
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

-- -----------------------------------------------------------------------------
-- 1. membership_rule：等级规则
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `membership_rule` (
  `id`               BIGINT        NOT NULL,
  `tenant_id`        BIGINT        NOT NULL,
  `level_code`       VARCHAR(32)   NOT NULL              COMMENT '等级编码，门店内唯一，如 SILVER',
  `level_name`       VARCHAR(64)   NOT NULL              COMMENT '展示名，如 银卡会员',
  `threshold_amount` DECIMAL(12,2) NOT NULL DEFAULT 0    COMMENT '累计实收门槛，含本数',
  `discount_rate`    DECIMAL(5,4)  NOT NULL DEFAULT 1.0000 COMMENT '折后价/原价，0.9000 = 9 折',
  `points_rate`      DECIMAL(5,2)  NOT NULL DEFAULT 1.00 COMMENT '积分倍率，1.00 = 1 元 1 分',
  `status`           TINYINT       NOT NULL DEFAULT 1    COMMENT '1 启用 / 0 停用',
  `sort_no`          INT           NOT NULL DEFAULT 0,
  `remark`           VARCHAR(255)  DEFAULT NULL,
  `created_at`       DATETIME      DEFAULT NULL,
  `updated_at`       DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mr_code` (`tenant_id`, `level_code`),
  KEY `idx_mr_threshold` (`tenant_id`, `threshold_amount`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='会员等级规则';

-- -----------------------------------------------------------------------------
-- 2. clinic_patient：会员快照
-- -----------------------------------------------------------------------------
CALL v44_add_column('clinic_patient', 'member_level',
    "VARCHAR(32) DEFAULT NULL COMMENT '当前会员等级编码，空=未评级' AFTER `patient_group`");
CALL v44_add_column('clinic_patient', 'member_since',
    "DATETIME DEFAULT NULL COMMENT '达到当前等级的时间' AFTER `member_level`");
CALL v44_add_column('clinic_patient', 'total_spent',
    "DECIMAL(12,2) NOT NULL DEFAULT 0 COMMENT '累计实收（收-退），由流水重算' AFTER `member_since`");

-- -----------------------------------------------------------------------------
-- 3. 权限点：会员等级是「患者与预约」组里的独立页面
-- -----------------------------------------------------------------------------
SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:member:view',   '会员等级',        'MENU',   NULL, 'members', 'crown', 87, 1),
(@perm_base + 2, 'clinic:member:manage', '会员规则维护',    'ACTION', NULL, NULL, NULL, 237, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:member:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:member:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:member:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:member:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:member:view');

DROP PROCEDURE IF EXISTS `v44_add_column`;

-- =============================================================================
-- 回退（确认没有门店在用会员规则时执行）：
--   DROP TABLE IF EXISTS `membership_rule`;
--   ALTER TABLE `clinic_patient` DROP COLUMN `total_spent`, DROP COLUMN `member_since`,
--     DROP COLUMN `member_level`;
--   DELETE FROM sys_role_permission WHERE perm_code LIKE 'clinic:member:%';
--   DELETE FROM sys_permission WHERE code LIKE 'clinic:member:%';
-- =============================================================================
