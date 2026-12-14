-- -----------------------------------------------------------------------------
-- v37 价目与模板：医保价目 + 收费组合 + 打印/票据模板
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `charge_item` (
  `id`                BIGINT        NOT NULL,
  `tenant_id`         BIGINT        NOT NULL,
  `code`              VARCHAR(32)   NOT NULL COMMENT '价目编码',
  `name`              VARCHAR(128)  NOT NULL,
  `category`          VARCHAR(64)   DEFAULT NULL,
  `tech_flag`         VARCHAR(16)   DEFAULT NULL COMMENT '技术/耗材',
  `fee_group`         VARCHAR(32)   DEFAULT NULL,
  `medical_insurance` VARCHAR(16)   DEFAULT NULL COMMENT '甲类/乙类/自费',
  `billing_unit`      VARCHAR(16)   DEFAULT NULL COMMENT '牙/次/疗程',
  `outpatient_price`  DECIMAL(12,2) NOT NULL DEFAULT 0,
  `insurance_price_1` DECIMAL(12,2) NOT NULL DEFAULT 0,
  `insurance_price_2` DECIMAL(12,2) NOT NULL DEFAULT 0,
  `insurance_price_3` DECIMAL(12,2) NOT NULL DEFAULT 0,
  `limit_price`       DECIMAL(12,2) NOT NULL DEFAULT 0,
  `pricing_method`    VARCHAR(32)   DEFAULT NULL,
  `calc_method`       VARCHAR(32)   DEFAULT NULL,
  `pricing_note`      VARCHAR(1000) DEFAULT NULL,
  `service_content`   VARCHAR(1000) DEFAULT NULL,
  `charge_item_type`  VARCHAR(32)   DEFAULT NULL,
  `charge_level`      VARCHAR(16)   DEFAULT NULL,
  `approval_flag`     VARCHAR(32)   DEFAULT NULL,
  `enabled`           TINYINT       NOT NULL DEFAULT 1,
  `created_at`        DATETIME      DEFAULT NULL,
  `updated_at`        DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_charge_code` (`tenant_id`, `code`),
  KEY `idx_charge_category` (`tenant_id`, `category`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='医保价目';

CREATE TABLE IF NOT EXISTS `charge_combo` (
  `id`                   BIGINT        NOT NULL,
  `tenant_id`            BIGINT        NOT NULL,
  `code`                 VARCHAR(32)   DEFAULT NULL,
  `name`                 VARCHAR(128)  NOT NULL,
  `category`             VARCHAR(64)   DEFAULT NULL,
  `remark`               VARCHAR(255)  DEFAULT NULL,
  `items_json`           LONGTEXT      COMMENT '组合明细：name/code/unit/price/quantity',
  `total_tech_fee`       DECIMAL(12,2) NOT NULL DEFAULT 0,
  `total_consumable_fee` DECIMAL(12,2) NOT NULL DEFAULT 0,
  `total_fee`            DECIMAL(12,2) NOT NULL DEFAULT 0,
  `enabled`              TINYINT       NOT NULL DEFAULT 1,
  `created_at`           DATETIME      DEFAULT NULL,
  `updated_at`           DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_combo_category` (`tenant_id`, `category`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='收费组合';

CREATE TABLE IF NOT EXISTS `print_template` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL,
  `name`              VARCHAR(64)  NOT NULL,
  `template_type`     VARCHAR(24)  NOT NULL COMMENT 'receipt/medical_record/treatment/prescription/consent/appointment/imaging_report',
  `clinic_name`       VARCHAR(128) DEFAULT NULL,
  `tax_no`            VARCHAR(32)  DEFAULT NULL,
  `address`           VARCHAR(255) DEFAULT NULL,
  `phone`             VARCHAR(32)  DEFAULT NULL,
  `logo_url`          VARCHAR(500) DEFAULT NULL,
  `seal_text`         VARCHAR(64)  DEFAULT NULL,
  `header_note`       VARCHAR(255) DEFAULT NULL,
  `footer_text`       VARCHAR(255) DEFAULT NULL,
  `paper_size`        VARCHAR(16)  DEFAULT NULL COMMENT '80mm/A5/A4',
  `font_size`         VARCHAR(16)  DEFAULT NULL,
  `accent_color`      VARCHAR(16)  DEFAULT NULL,
  `show_qr`           TINYINT      NOT NULL DEFAULT 0,
  `show_clinic_info`  TINYINT      NOT NULL DEFAULT 1,
  `show_patient_info` TINYINT      NOT NULL DEFAULT 1,
  `is_default`        TINYINT      NOT NULL DEFAULT 0,
  `enabled`           TINYINT      NOT NULL DEFAULT 1,
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_template_type` (`tenant_id`, `template_type`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='打印与票据模板';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:template:view',   '价目与模板', 'MENU',   NULL, 'template', 'file-text', 102, 1),
(@perm_base + 2, 'clinic:template:manage', '价目与模板维护', 'ACTION', NULL, NULL, NULL, 225, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:template:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:template:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:template:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:template:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:template:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:template:manage');
