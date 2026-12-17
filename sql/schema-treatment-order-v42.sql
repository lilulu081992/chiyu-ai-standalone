-- =============================================================================
-- v42：处置单 / 处置记录 + 技耗分离
-- =============================================================================
-- 覆盖范围（对应 README「v42 新增：处置单与技耗分离」）：
--   1. 新增 treatment_order：一次就诊内「医生实际做了什么、该收多少钱」的单据头
--   2. 新增 treatment_record：处置明细，按牙位、项目记录，技术费/材料费分列
--   3. bill 增 order_id：收费单可回溯到处置单，重复收费与对账有据可查
--   4. bill_item 增 item_kind / tech_fee / material_fee：日报可拆出技耗结构
--   5. charge_item 增 item_kind / tech_fee / material_fee：价目自带技耗拆分口径
--   6. 权限点 clinic:treatment:view / clinic:treatment:manage
--
-- 执行：mysql -u<user> -p<pwd> <db> < sql/schema-treatment-order-v42.sql
--
-- 幂等策略：
--   1. 建表一律 CREATE TABLE IF NOT EXISTS；
--   2. 加列/加索引先查 information_schema 再执行（MySQL 8 不支持 ADD COLUMN IF NOT EXISTS）；
--   3. 权限点用 INSERT IGNORE，重复执行不会重复插入。
--
-- 只增不删：新列均可空或带默认值，不修改既有列语义、不动存量数据。
-- 存量账单 order_id 为空即表示「v42 之前的历史单」，报表按 order_id 是否为空区分口径。
-- 回退：DROP TABLE treatment_record / treatment_order，DROP 新列（见文件末尾注释）。
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 0. 幂等加列 / 加索引过程
-- -----------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS `v42_add_column`;
DELIMITER $$
CREATE PROCEDURE `v42_add_column`(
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

DROP PROCEDURE IF EXISTS `v42_add_index`;
DELIMITER $$
CREATE PROCEDURE `v42_add_index`(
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
-- 1. treatment_order：处置单头
--    total_amount / tech_amount / material_amount / receivable 全部由明细在服务端重算，
--    discount_amount 在报价时计算、收费时固化，后续改价目不影响历史单。
--    状态机：DRAFT → CONFIRMED → IN_PROGRESS → COMPLETED → CHARGED，未收费前可 VOID。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `treatment_order` (
  `id`                BIGINT        NOT NULL,
  `tenant_id`         BIGINT        NOT NULL                  COMMENT '门店',
  `clinic_patient_id` BIGINT        NOT NULL                  COMMENT '患者档案',
  `visit_id`          BIGINT        DEFAULT NULL              COMMENT '来源就诊',
  `order_no`          VARCHAR(32)   NOT NULL                  COMMENT '处置单号，门店内唯一',
  `title`             VARCHAR(128)  DEFAULT NULL              COMMENT '处置摘要，为空时由明细名称派生',
  `doctor_id`         BIGINT        DEFAULT NULL              COMMENT '执行医生',
  `doctor_name`       VARCHAR(64)   DEFAULT NULL,
  `status`            VARCHAR(20)   NOT NULL DEFAULT 'DRAFT'  COMMENT 'DRAFT/CONFIRMED/IN_PROGRESS/COMPLETED/CHARGED/VOID',
  `total_amount`      DECIMAL(12,2) NOT NULL DEFAULT 0        COMMENT '明细金额合计，服务端计算',
  `tech_amount`       DECIMAL(12,2) NOT NULL DEFAULT 0        COMMENT '其中技术费合计',
  `material_amount`   DECIMAL(12,2) NOT NULL DEFAULT 0        COMMENT '其中材料费合计',
  `discount_amount`   DECIMAL(12,2) NOT NULL DEFAULT 0        COMMENT '优惠金额，收费时固化',
  `receivable`        DECIMAL(12,2) NOT NULL DEFAULT 0        COMMENT '应收 = 合计 - 优惠',
  `bill_id`           BIGINT        DEFAULT NULL              COMMENT '收费单；账单作废后允许重收并替换',
  `source`            VARCHAR(20)   NOT NULL DEFAULT 'MANUAL' COMMENT 'MANUAL 手工 / RECORD 病历带出 / PLAN 治疗计划',
  `remark`            VARCHAR(500)  DEFAULT NULL,
  `created_by`        VARCHAR(64)   DEFAULT NULL,
  `created_at`        DATETIME      DEFAULT NULL,
  `updated_at`        DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_to_no` (`tenant_id`, `order_no`),
  KEY `idx_to_tenant_patient` (`tenant_id`, `clinic_patient_id`, `status`),
  KEY `idx_to_bill` (`tenant_id`, `bill_id`),
  KEY `idx_to_created` (`tenant_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='处置单';

-- -----------------------------------------------------------------------------
-- 2. treatment_record：处置明细
--    一行 = 一颗牙上做的一个项目。tech_fee + material_fee = amount，
--    约束由服务层保证（DB 不做跨列校验，避免插入顺序与批量更新被卡）。
--    价目快照字段（item_code/category/billing_unit/insurance_type/standard_price）
--    落库，是为了价目停用或调价后处置单仍能独立出账。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `treatment_record` (
  `id`              BIGINT        NOT NULL,
  `tenant_id`       BIGINT        NOT NULL                  COMMENT '门店',
  `order_id`        BIGINT        NOT NULL                  COMMENT '处置单',
  `seq`             INT           NOT NULL                  COMMENT '服务端按提交顺序编号',
  `tooth_code`      VARCHAR(4)    DEFAULT NULL              COMMENT 'FDI 牙位，空=不针对具体牙',
  `charge_item_id`  BIGINT        DEFAULT NULL              COMMENT '价目 ID，价格快照来源',
  `item_code`       VARCHAR(32)   DEFAULT NULL              COMMENT '价目编码快照',
  `item_name`       VARCHAR(128)  NOT NULL                  COMMENT '项目名称',
  `item_kind`       VARCHAR(16)   NOT NULL DEFAULT 'SERVICE' COMMENT 'SERVICE 诊疗 / TECH 技工 / MATERIAL 耗材',
  `category`        VARCHAR(64)   DEFAULT NULL              COMMENT '项目分类快照',
  `billing_unit`    VARCHAR(16)   DEFAULT NULL              COMMENT '计价单位快照',
  `insurance_type`  VARCHAR(16)   DEFAULT NULL              COMMENT '医保类别快照',
  `standard_price`  DECIMAL(12,2) NOT NULL DEFAULT 0        COMMENT '价目标准价快照',
  `quantity`        DECIMAL(10,2) NOT NULL DEFAULT 1,
  `unit_price`      DECIMAL(12,2) NOT NULL DEFAULT 0        COMMENT '单价快照',
  `tech_fee`        DECIMAL(12,2) NOT NULL DEFAULT 0        COMMENT '本行技术费 = 单位技术费 × 数量',
  `material_fee`    DECIMAL(12,2) NOT NULL DEFAULT 0        COMMENT '本行材料费 = 单位材料费 × 数量',
  `amount`          DECIMAL(12,2) NOT NULL DEFAULT 0        COMMENT '本行合计，等于 tech_fee + material_fee',
  `executor_id`     BIGINT        DEFAULT NULL              COMMENT '执行人（默认取单头医生）',
  `executor_name`   VARCHAR(64)   DEFAULT NULL,
  `executed_at`     DATETIME      DEFAULT NULL              COMMENT '执行时间，处置单完成时回填',
  `remark`          VARCHAR(255)  DEFAULT NULL,
  `created_at`      DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tr_order_seq` (`order_id`, `seq`),
  KEY `idx_tr_order` (`order_id`),
  KEY `idx_tr_tooth` (`tenant_id`, `tooth_code`),
  KEY `idx_tr_charge` (`tenant_id`, `charge_item_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='处置明细';

-- -----------------------------------------------------------------------------
-- 3. bill / bill_item / charge_item 扩展
-- -----------------------------------------------------------------------------
CALL v42_add_column('bill', 'order_id',
    "BIGINT DEFAULT NULL COMMENT '来源处置单，v42 之前的历史单为空' AFTER `record_id`");
CALL v42_add_index('bill', 'idx_bill_order', 'KEY `idx_bill_order` (`tenant_id`, `order_id`)');

CALL v42_add_column('bill_item', 'item_kind',
    "VARCHAR(16) DEFAULT NULL COMMENT 'SERVICE/TECH/MATERIAL，报告按此拆技耗' AFTER `amount`");
CALL v42_add_column('bill_item', 'tech_fee',
    "DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '技术费（本行）' AFTER `item_kind`");
CALL v42_add_column('bill_item', 'material_fee',
    "DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '材料费（本行）' AFTER `tech_fee`");

CALL v42_add_column('charge_item', 'item_kind',
    "VARCHAR(16) DEFAULT NULL COMMENT 'SERVICE/TECH/MATERIAL，为空按 SERVICE 处理' AFTER `outpatient_price`");
CALL v42_add_column('charge_item', 'tech_fee',
    "DECIMAL(12,2) NOT NULL DEFAULT 0 COMMENT '单位技术费；与 material_fee 之和须等于门诊价' AFTER `item_kind`");
CALL v42_add_column('charge_item', 'material_fee',
    "DECIMAL(12,2) NOT NULL DEFAULT 0 COMMENT '单位材料费' AFTER `tech_fee`");

-- -----------------------------------------------------------------------------
-- 4. 权限点：处置单在侧边栏「诊疗」组里是一个独立页面，所以 view 是 MENU（带 path），
--    维护动作仍是 ACTION，避免多出第二个空菜单入口。
-- -----------------------------------------------------------------------------
SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:treatment:view',   '处置单',            'MENU',   NULL, 'treatments', 'clipboard', 93, 1),
(@perm_base + 2, 'clinic:treatment:manage', '处置单（开单/收费）', 'ACTION', NULL, NULL, NULL, 234, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:treatment:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:treatment:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:treatment:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:treatment:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:treatment:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:treatment:manage');

DROP PROCEDURE IF EXISTS `v42_add_column`;
DROP PROCEDURE IF EXISTS `v42_add_index`;

-- =============================================================================
-- 回退（仅在确认无人使用处置单时执行）：
--   DROP TABLE IF EXISTS `treatment_record`;
--   DROP TABLE IF EXISTS `treatment_order`;
--   ALTER TABLE `bill` DROP INDEX `idx_bill_order`, DROP COLUMN `order_id`;
--   ALTER TABLE `bill_item` DROP COLUMN `material_fee`, DROP COLUMN `tech_fee`, DROP COLUMN `item_kind`;
--   ALTER TABLE `charge_item` DROP COLUMN `material_fee`, DROP COLUMN `tech_fee`, DROP COLUMN `item_kind`;
--   DELETE FROM sys_role_permission WHERE perm_code LIKE 'clinic:treatment:%';
--   DELETE FROM sys_permission WHERE code LIKE 'clinic:treatment:%';
-- =============================================================================
