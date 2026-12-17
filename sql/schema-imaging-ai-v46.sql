-- =============================================================================
-- v46：影像 AI 推理与纠错闭环
-- =============================================================================
-- 覆盖范围（README「v46 新增：影像 AI 推理与纠错闭环」）：
--   1. imaging_model          模型登记（编码/版本/模态/边车路径/阈值配置）
--   2. imaging_ai_inference   每次推理的索引与结论（不存原始影像）
--   3. imaging_correction     医生对 AI 结论的纠正，append-only
--   4. imaging_train_sample   训练集快照导出记录，append-only
--   5. 权限点 clinic:imaging:ai:export（导出训练集）
--
-- 三条边界：
--   1. 原始影像仍在 record_attachment，推理表只存业务索引与结论，避免大对象重复落库；
--   2. 边车（Python/ONNX）不可用时写 status=UNAVAILABLE 并返回明确原因，医生可手工阅片，
--      **绝不伪造 AI 结论**；
--   3. 模型文件与密钥不入库、不进 Git；config_json 只允许阈值、语言等非敏感参数。
--
-- 执行：mysql -u<user> -p<pwd> <db> < sql/schema-imaging-ai-v46.sql
-- 幂等：建表 IF NOT EXISTS；权限点 INSERT IGNORE。
-- 回退：DROP TABLE imaging_train_sample / imaging_correction / imaging_ai_inference /
--       imaging_model；删除权限点。
-- =============================================================================

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `imaging_model` (
  `id`            BIGINT       NOT NULL,
  `tenant_id`     BIGINT       NOT NULL,
  `model_code`    VARCHAR(64)  NOT NULL COMMENT '模型编码，如 PANO_CARIES_V1',
  `model_name`    VARCHAR(128) NOT NULL,
  `version`       VARCHAR(32)  NOT NULL,
  `modality`      VARCHAR(32)  NOT NULL DEFAULT 'PANORAMIC' COMMENT 'PANORAMIC/CEPH/INTRAORAL/PERIAPICAL/CBCT/OTHER',
  `endpoint_path` VARCHAR(255) DEFAULT NULL COMMENT '边车相对路径，空则用 /v1/infer',
  `config_json`   TEXT         DEFAULT NULL COMMENT '阈值等非敏感参数，禁止放密钥/模型文件',
  `status`        TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
  `remark`        VARCHAR(255) DEFAULT NULL,
  `created_at`    DATETIME     DEFAULT NULL,
  `updated_at`    DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_im_code` (`tenant_id`, `model_code`, `version`),
  KEY `idx_im_modality` (`tenant_id`, `modality`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='影像 AI 模型';

CREATE TABLE IF NOT EXISTS `imaging_ai_inference` (
  `id`            BIGINT       NOT NULL,
  `tenant_id`     BIGINT       NOT NULL,
  `study_id`      BIGINT       NOT NULL COMMENT '检查单，原始影像在 record_attachment',
  `model_id`      BIGINT       DEFAULT NULL COMMENT '模型登记 ID，边车未配置时可为空',
  `model_code`    VARCHAR(64)  DEFAULT NULL,
  `model_version` VARCHAR(32)  DEFAULT NULL COMMENT '模型版本，回放当时是哪个版本给的结论',
  `status`        VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SUCCESS/FAILED/UNAVAILABLE',
  `findings_json` TEXT         DEFAULT NULL COMMENT 'AI 结论（JSON 原文），UNAVAILABLE 时为空',
  `confidence`    DECIMAL(5,4) DEFAULT NULL COMMENT '整体置信度 0-1',
  `latency_ms`    INT          DEFAULT NULL,
  `error_code`    VARCHAR(64)  DEFAULT NULL COMMENT 'SIDECAR_DISABLED/SIDECAR_ERROR/TIMEOUT/NO_MODEL/IMAGE_TOO_LARGE/BAD_RESPONSE',
  `error_message` VARCHAR(255) DEFAULT NULL,
  `operator`      VARCHAR(64)  DEFAULT NULL COMMENT '发起人',
  `created_at`    DATETIME     DEFAULT NULL,
  `finished_at`   DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_iai_study` (`tenant_id`, `study_id`, `created_at`),
  KEY `idx_iai_status` (`tenant_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='影像 AI 推理记录';

CREATE TABLE IF NOT EXISTS `imaging_correction` (
  `id`           BIGINT       NOT NULL,
  `tenant_id`    BIGINT       NOT NULL,
  `inference_id` BIGINT       NOT NULL,
  `study_id`     BIGINT       NOT NULL,
  `before_json`  TEXT         DEFAULT NULL COMMENT '纠正前的 AI 结论快照',
  `after_json`   TEXT         NOT NULL COMMENT '医生纠正后的结论',
  `reason`       VARCHAR(255) DEFAULT NULL,
  `operator`     VARCHAR(64)  DEFAULT NULL,
  `created_at`   DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_ic_inference` (`tenant_id`, `inference_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='影像 AI 纠错（append-only）';

CREATE TABLE IF NOT EXISTS `imaging_train_sample` (
  `id`            BIGINT       NOT NULL,
  `tenant_id`     BIGINT       NOT NULL,
  `study_id`      BIGINT       NOT NULL,
  `inference_id`  BIGINT       NOT NULL,
  `correction_id` BIGINT       DEFAULT NULL,
  `snapshot_json` TEXT         NOT NULL COMMENT '导出时的影像属性 + AI 结论 + 医生纠正',
  `note`          VARCHAR(255) DEFAULT NULL,
  `exported_by`   VARCHAR(64)  DEFAULT NULL,
  `exported_at`   DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_its_study` (`tenant_id`, `study_id`),
  KEY `idx_its_inference` (`tenant_id`, `inference_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='训练集快照';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:imaging:ai:export', '影像 AI 训练集导出', 'ACTION', NULL, NULL, NULL, 238, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:imaging:ai:export'),
(@role_perm_base + 2, 'TENANT_ADMIN',   'clinic:imaging:ai:export');

-- =============================================================================
-- 回退（确认没有门店在用影像 AI 时执行）：
--   DROP TABLE IF EXISTS `imaging_train_sample`;
--   DROP TABLE IF EXISTS `imaging_correction`;
--   DROP TABLE IF EXISTS `imaging_ai_inference`;
--   DROP TABLE IF EXISTS `imaging_model`;
--   DELETE FROM sys_role_permission WHERE perm_code = 'clinic:imaging:ai:export';
--   DELETE FROM sys_permission WHERE code = 'clinic:imaging:ai:export';
-- =============================================================================
