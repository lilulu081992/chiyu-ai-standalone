-- =============================================================================
-- v30：影像中心（由「智齿云口腔管理系统」影像模块改造迁移）
-- 覆盖：影像归档（检查单）、阅片标注、影像诊断报告
-- 执行：mysql -u<user> -p<pwd> <db> < sql/schema-imaging-v30.sql
-- 幂等：CREATE TABLE IF NOT EXISTS + INSERT IGNORE，不含 DROP / UPDATE。
-- 说明：片子文件本身仍存 record_attachment（走对象存储 + 鉴权取流），
--       本模块只多一层「检查单 / 标注 / 报告」的业务索引。
-- =============================================================================

CREATE TABLE IF NOT EXISTS `imaging_study` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL                COMMENT '门店',
  `clinic_patient_id` BIGINT       NOT NULL                COMMENT '门诊档案',
  `record_id`         BIGINT       DEFAULT NULL            COMMENT '关联电子病历，可空',
  `attachment_id`     BIGINT       NOT NULL                COMMENT '片子文件（record_attachment）',
  `image_type`        VARCHAR(20)  NOT NULL DEFAULT 'OTHER' COMMENT 'PANORAMIC全景/CEPH头颅侧位/INTRAORAL口内/PERIAPICAL根尖/CBCT/OTHER',
  `shot_date`         DATE         NOT NULL                COMMENT '拍摄日期',
  `body_part`         VARCHAR(64)  DEFAULT NULL            COMMENT '拍摄部位',
  `device`            VARCHAR(64)  DEFAULT NULL            COMMENT '拍摄设备',
  `remark`            VARCHAR(255) DEFAULT NULL,
  `status`            VARCHAR(16)  NOT NULL DEFAULT 'WAITING' COMMENT 'WAITING 待出报告 / REPORTED 已出报告',
  `deleted`           TINYINT      NOT NULL DEFAULT 0      COMMENT '软删，医疗影像留痕不物理删',
  `created_by`        VARCHAR(64)  DEFAULT NULL,
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_imaging_study_attachment` (`attachment_id`),
  KEY `idx_imaging_study_patient` (`tenant_id`, `clinic_patient_id`, `shot_date`),
  KEY `idx_imaging_study_status` (`tenant_id`, `status`, `shot_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='影像检查单';

CREATE TABLE IF NOT EXISTS `imaging_annotation` (
  `id`         BIGINT       NOT NULL,
  `tenant_id`  BIGINT       NOT NULL,
  `study_id`   BIGINT       NOT NULL                COMMENT '检查单',
  `anno_type`  VARCHAR(16)  NOT NULL                COMMENT 'TEXT 文字 / DISTANCE 测距 / RECT 矩形',
  `label`      VARCHAR(200) DEFAULT NULL            COMMENT '标注文字或测距读数',
  `data_json`  TEXT         NOT NULL                COMMENT '归一化坐标 JSON，0~1 相对位置，换分辨率不串',
  `color`      VARCHAR(16)  DEFAULT NULL,
  `created_by` VARCHAR(64)  DEFAULT NULL,
  `created_at` DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_imaging_anno_study` (`tenant_id`, `study_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='影像阅片标注';

CREATE TABLE IF NOT EXISTS `imaging_report` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL,
  `study_id`          BIGINT       NOT NULL                COMMENT '检查单，一份影像一份报告',
  `clinic_patient_id` BIGINT       NOT NULL,
  `findings`          TEXT         DEFAULT NULL            COMMENT '检查所见',
  `conclusion`        TEXT         DEFAULT NULL            COMMENT '诊断意见',
  `suggestion`        TEXT         DEFAULT NULL            COMMENT '处理建议',
  `report_doctor`     VARCHAR(64)  DEFAULT NULL            COMMENT '报告医生',
  `status`            VARCHAR(16)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT 草稿 / FINAL 已定稿',
  `reported_at`       DATETIME     DEFAULT NULL            COMMENT '定稿时间',
  `created_by`        VARCHAR(64)  DEFAULT NULL,
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_imaging_report_study` (`study_id`),
  KEY `idx_imaging_report_patient` (`tenant_id`, `clinic_patient_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='影像诊断报告';

-- 菜单与权限点
-- ★ 主键不写死：老库里固定的 9470/94xx 可能已被别的菜单或授权占用，
--   INSERT IGNORE 遇到主键冲突会静默跳过，表现为「脚本执行成功但菜单不出现」。
--   这里按当前最大 ID 递增，重复执行时靠 code / (role,perm) 唯一键幂等。
SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'imaging:view',   '影像中心',       'MENU',   NULL, 'imaging', 'xray', 95, 1),
(@perm_base + 2, 'imaging:manage', '影像归档与报告', 'ACTION', NULL, NULL, NULL, 218, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'imaging:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'imaging:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'imaging:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'imaging:manage'),
(@role_perm_base + 5, 'STAFF',          'imaging:view');
