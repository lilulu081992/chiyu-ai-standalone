-- =============================================================================
-- v31：技工加工 / 义齿追踪（由「智齿云口腔管理系统」技加工模块改造迁移）
-- 覆盖：加工厂、义齿产品/色号/阶段预设、加工单全流程
-- 执行：mysql -u<user> -p<pwd> <db> < sql/schema-denture-v31.sql
-- 幂等：CREATE TABLE IF NOT EXISTS + INSERT IGNORE，不含 DROP / UPDATE 历史数据。
-- =============================================================================

CREATE TABLE IF NOT EXISTS `lab_vendor` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL                COMMENT '门店',
  `name`        VARCHAR(64)  NOT NULL                COMMENT '加工厂名称',
  `contact`     VARCHAR(32)  DEFAULT NULL            COMMENT '联系人',
  `phone`       VARCHAR(32)  DEFAULT NULL,
  `address`     VARCHAR(255) DEFAULT NULL,
  `cycle_days`  INT          NOT NULL DEFAULT 7      COMMENT '默认加工周期（天），下单时自动推算交付日',
  `status`      TINYINT      NOT NULL DEFAULT 1      COMMENT '1 合作中 / 0 停用',
  `remark`      VARCHAR(255) DEFAULT NULL,
  `created_by`  VARCHAR(64)  DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `updated_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_lab_vendor_name` (`tenant_id`, `name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='技工加工厂';

CREATE TABLE IF NOT EXISTS `denture_preset` (
  `id`         BIGINT      NOT NULL,
  `tenant_id`  BIGINT      NOT NULL,
  `preset_type`  VARCHAR(16) NOT NULL             COMMENT 'PRODUCT 产品 / SHADE 色号 / STAGE 阶段 / LAB 加工厂',
  `preset_value` VARCHAR(64) NOT NULL,
  `sort_no`    INT         NOT NULL DEFAULT 0,
  `builtin`    TINYINT     NOT NULL DEFAULT 0     COMMENT '1 内置（首次进入自动初始化）/ 0 门店自定义',
  `status`     TINYINT     NOT NULL DEFAULT 1     COMMENT '1 启用 / 0 停用',
  `created_at` DATETIME    DEFAULT NULL,
  `updated_at` DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_denture_preset` (`tenant_id`, `preset_type`, `preset_value`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='义齿加工预设';

CREATE TABLE IF NOT EXISTS `denture_order` (
  `id`                BIGINT        NOT NULL,
  `tenant_id`         BIGINT        NOT NULL,
  `clinic_patient_id` BIGINT        NOT NULL                COMMENT '门诊档案',
  `record_id`         BIGINT        DEFAULT NULL            COMMENT '关联病历，可空',
  `order_no`          VARCHAR(32)   NOT NULL                COMMENT '加工单号',
  `vendor_id`         BIGINT        DEFAULT NULL            COMMENT '加工厂，手填厂名时可为空',
  `vendor_name`       VARCHAR(64)   DEFAULT NULL            COMMENT '厂名快照，加工厂改名不影响历史单',
  `product_type`      VARCHAR(64)   NOT NULL                COMMENT '产品：全瓷冠 / 全口义齿…',
  `tooth_codes`       VARCHAR(255)  DEFAULT NULL            COMMENT '牙位，FDI 逗号分隔，如 36,37',
  `shade`             VARCHAR(32)   DEFAULT NULL            COMMENT '色号 A1/A2…',
  `material`          VARCHAR(64)   DEFAULT NULL            COMMENT '材料 / 品牌',
  `quantity`          INT           NOT NULL DEFAULT 1,
  `unit_price`        DECIMAL(10,2) NOT NULL DEFAULT 0,
  `amount`            DECIMAL(10,2) NOT NULL DEFAULT 0      COMMENT '服务端重算 = 单价 × 数量',
  `order_date`        DATE          NOT NULL                COMMENT '下单日期',
  `expected_date`     DATE          DEFAULT NULL            COMMENT '预计交付',
  `received_date`     DATE          DEFAULT NULL            COMMENT '实际到货',
  `try_in_date`       DATE          DEFAULT NULL            COMMENT '试戴日期',
  `completed_date`    DATE          DEFAULT NULL            COMMENT '完成日期',
  `status`            VARCHAR(16)   NOT NULL DEFAULT 'ORDERED'
                                                           COMMENT 'ORDERED/PROCESSING/QC/SHIPPING/ARRIVED/TRIED/COMPLETED/CANCELLED',
  `deleted`           TINYINT       NOT NULL DEFAULT 0,
  `note`              VARCHAR(500)  DEFAULT NULL,
  `created_by`        VARCHAR(64)   DEFAULT NULL,
  `created_at`        DATETIME      DEFAULT NULL,
  `updated_at`        DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_denture_order_no` (`tenant_id`, `order_no`),
  KEY `idx_denture_order_patient` (`tenant_id`, `clinic_patient_id`, `order_date`),
  KEY `idx_denture_order_status` (`tenant_id`, `status`, `expected_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='义齿/技工加工单';

-- 菜单与权限点（主键按当前最大值递增，避免与老库占用冲突被 INSERT IGNORE 静默跳过）
SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:denture:view',   '技工加工',     'MENU',   NULL, 'denture', 'lab',   96, 1),
(@perm_base + 2, 'clinic:denture:manage', '加工单与厂商', 'ACTION', NULL, NULL, NULL, 219, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:denture:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:denture:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:denture:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:denture:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:denture:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:denture:manage');
