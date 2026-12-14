-- =============================================================================
-- v22：口腔专科检查 + 知情同意书（借鉴 GD·DentOS 单店版门诊细化设计）
-- 执行方式：mysql -u<user> -p<pwd> <db> < sql/schema-oral-exam-consent-v22.sql
-- 幂等：全部 CREATE TABLE IF NOT EXISTS + INSERT IGNORE；不含 DROP/UPDATE 历史数据。
-- 注意：内置同意书文案只是结构骨架，上线前请各机构法务审阅。
-- =============================================================================

CREATE TABLE IF NOT EXISTS `oral_exam` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL                COMMENT '门店',
  `clinic_patient_id` BIGINT       NOT NULL                COMMENT '门诊档案',
  `exam_date`         DATE         NOT NULL                COMMENT '检查日期',
  `doctor_id`         BIGINT       DEFAULT NULL,
  `doctor_name`       VARCHAR(64)  DEFAULT NULL,
  `health_level`      VARCHAR(16)  NOT NULL                COMMENT '健康/良好/一般/不佳',
  `next_followup`     DATE         DEFAULT NULL,
  `note`              VARCHAR(500) DEFAULT NULL,
  `created_by`        VARCHAR(64)  DEFAULT NULL,
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_oral_exam_patient` (`tenant_id`, `clinic_patient_id`, `exam_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='口腔专科检查主表';

CREATE TABLE IF NOT EXISTS `oral_exam_finding` (
  `id`           BIGINT       NOT NULL,
  `tenant_id`    BIGINT       NOT NULL,
  `exam_id`      BIGINT       NOT NULL,
  `tooth_code`   VARCHAR(4)   NOT NULL                COMMENT 'FDI 牙位，如 36',
  `symptom`      VARCHAR(200) NOT NULL                COMMENT '检查所见',
  `severity`     VARCHAR(16)  DEFAULT NULL            COMMENT '较轻/中等/严重',
  `suggest_time` VARCHAR(64)  DEFAULT NULL,
  `note`         VARCHAR(200) DEFAULT NULL,
  `created_at`   DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_oral_finding_tooth` (`exam_id`, `tooth_code`),
  KEY `idx_oral_finding_tooth` (`tenant_id`, `tooth_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='口腔检查逐牙发现';

CREATE TABLE IF NOT EXISTS `consent_template` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL,
  `code`        VARCHAR(64)  NOT NULL                COMMENT 'BUILTIN_ / CUSTOM_ 前缀',
  `name`        VARCHAR(100) NOT NULL,
  `category`    VARCHAR(32)  NOT NULL,
  `content`     TEXT         NOT NULL,
  `builtin`     INT          NOT NULL DEFAULT 0,
  `sort_no`     INT          NOT NULL DEFAULT 0,
  `status`      INT          NOT NULL DEFAULT 1,
  `created_by`  VARCHAR(64)  DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `updated_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_consent_template_code` (`tenant_id`, `code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='知情同意书模板';

CREATE TABLE IF NOT EXISTS `consent_document` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL,
  `clinic_patient_id` BIGINT       NOT NULL,
  `visit_id`          BIGINT       DEFAULT NULL,
  `template_id`       BIGINT       NOT NULL,
  `template_name`     VARCHAR(100) NOT NULL,
  `content`           TEXT         NOT NULL            COMMENT '签署时模板正文快照',
  `signer`            VARCHAR(64)  NOT NULL,
  `sign_method`       VARCHAR(16)  NOT NULL            COMMENT 'ELECTRONIC/PAPER',
  `signed_at`         DATETIME     NOT NULL,
  `status`            VARCHAR(16)  NOT NULL DEFAULT 'SIGNED',
  `void_reason`       VARCHAR(200) DEFAULT NULL,
  `remark`            VARCHAR(255) DEFAULT NULL,
  `created_by`        VARCHAR(64)  DEFAULT NULL,
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_consent_doc_patient` (`tenant_id`, `clinic_patient_id`, `signed_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='已签署知情同意书';

-- 菜单与权限点：一套编码同时驱动前端菜单与后端 @RequiresPerm
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9460, 'clinic:oralexam:view',   '口腔检查',   'MENU',   NULL, 'oralexams', 'tooth', 93, 1),
(9461, 'clinic:consent:view',    '知情同意书', 'MENU',   NULL, 'consents',  'file',  94, 1),
(9462, 'clinic:oralexam:manage', '口腔检查记录', 'ACTION', NULL, NULL, NULL, 216, 1),
(9463, 'clinic:consent:manage',  '同意书签署', 'ACTION', NULL, NULL, NULL, 217, 1);

INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(9185, 'PLATFORM_ADMIN', 'clinic:oralexam:view'),
(9186, 'PLATFORM_ADMIN', 'clinic:oralexam:manage'),
(9187, 'PLATFORM_ADMIN', 'clinic:consent:view'),
(9188, 'PLATFORM_ADMIN', 'clinic:consent:manage'),
(9237, 'TENANT_ADMIN',   'clinic:oralexam:view'),
(9238, 'TENANT_ADMIN',   'clinic:oralexam:manage'),
(9239, 'TENANT_ADMIN',   'clinic:consent:view'),
(9240, 'TENANT_ADMIN',   'clinic:consent:manage'),
(9326, 'STAFF',          'clinic:oralexam:view'),
(9327, 'STAFF',          'clinic:consent:view');
