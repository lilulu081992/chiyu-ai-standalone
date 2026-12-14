-- v16：病历牙位（FDI）与影像资料。执行前请备份。
-- 本脚本可重复执行：建表用 IF NOT EXISTS，加列前先查 information_schema。
SET NAMES utf8mb4;

-- 病历加牙位冗余展示串（明细在 medical_record_tooth）
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'medical_record' AND column_name = 'tooth_positions'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE medical_record ADD COLUMN tooth_positions VARCHAR(200) DEFAULT NULL COMMENT ''涉及牙位（FDI）'' AFTER advice',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS `medical_record_tooth` (
  `id`              BIGINT      NOT NULL,
  `tenant_id`       BIGINT      NOT NULL                COMMENT '门店',
  `record_id`       BIGINT      NOT NULL                COMMENT '病历',
  `tooth_code`      VARCHAR(4)  NOT NULL                COMMENT 'FDI 牙位编码，如 36',
  `tooth_condition` VARCHAR(32) DEFAULT NULL            COMMENT '状况：龋齿/已充填/缺失/冠修复…',
  `note`            VARCHAR(200) DEFAULT NULL           COMMENT '牙位备注',
  `created_at`      DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mrt_record_tooth` (`record_id`, `tooth_code`),
  KEY `idx_mrt_tenant_tooth` (`tenant_id`, `tooth_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='病历牙位（FDI）';

CREATE TABLE IF NOT EXISTS `record_attachment` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL              COMMENT '门店',
  `clinic_patient_id` BIGINT       NOT NULL              COMMENT '患者档案',
  `record_id`         BIGINT       DEFAULT NULL          COMMENT '关联病历，空=仅挂患者档案',
  `category`          VARCHAR(20)  NOT NULL DEFAULT 'OTHER' COMMENT 'XRAY/PANORAMIC/CBCT/PHOTO/OTHER',
  `file_name`         VARCHAR(200) NOT NULL              COMMENT '原始文件名',
  `content_type`      VARCHAR(100) NOT NULL              COMMENT '服务端判定，不采信客户端',
  `size_bytes`        BIGINT       NOT NULL DEFAULT 0,
  `storage_key`       VARCHAR(255) NOT NULL              COMMENT '相对存储根的路径',
  `sha256`            CHAR(64)     DEFAULT NULL          COMMENT '内容摘要，用于完整性校验与去重',
  `uploaded_by`       VARCHAR(64)  DEFAULT NULL,
  `uploaded_at`       DATETIME     DEFAULT NULL,
  `deleted`           TINYINT      NOT NULL DEFAULT 0    COMMENT '软删，医疗留痕不物理删',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ra_storage` (`storage_key`),
  KEY `idx_ra_tenant_patient` (`tenant_id`, `clinic_patient_id`, `deleted`),
  KEY `idx_ra_record` (`record_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='病历影像资料';
