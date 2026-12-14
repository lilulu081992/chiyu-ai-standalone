-- =============================================================================
-- v32：感控与设备（由「智齿云口腔管理系统」消毒/医废/设备模块改造迁移）
-- 覆盖：设备台账、设备维护、消毒灭菌记录、医疗废物记录
-- 执行：mysql -u<user> -p<pwd> <db> < sql/schema-infection-v32.sql
-- 幂等：CREATE TABLE IF NOT EXISTS + INSERT IGNORE。
-- 说明：源系统 disinfection_records / medical_waste_records / equipment /
--       equipment_maintenance 四张表均为空，本批只建能力，无历史数据搬迁。
-- =============================================================================

CREATE TABLE IF NOT EXISTS `equipment` (
  `id`             BIGINT       NOT NULL,
  `tenant_id`      BIGINT       NOT NULL,
  `name`           VARCHAR(64)  NOT NULL                COMMENT '设备名称',
  `category`       VARCHAR(32)  DEFAULT NULL            COMMENT '影像/消毒/治疗/技工/其他',
  `brand`          VARCHAR(64)  DEFAULT NULL,
  `model`          VARCHAR(64)  DEFAULT NULL,
  `serial_no`      VARCHAR(64)  DEFAULT NULL            COMMENT '机身编号，质保与维修凭此核对',
  `location`       VARCHAR(64)  DEFAULT NULL            COMMENT '存放位置',
  `owner`          VARCHAR(32)  DEFAULT NULL            COMMENT '责任人',
  `purchase_date`  DATE         DEFAULT NULL,
  `warranty_until` DATE         DEFAULT NULL            COMMENT '保修到期，30 天内到期在台账高亮',
  `status`         VARCHAR(16)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL 正常 / REPAIR 维修中 / OFFLINE 停用 / SCRAPPED 报废',
  `remark`         VARCHAR(255) DEFAULT NULL,
  `deleted`        TINYINT      NOT NULL DEFAULT 0,
  `created_by`     VARCHAR(64)  DEFAULT NULL,
  `created_at`     DATETIME     DEFAULT NULL,
  `updated_at`     DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_equipment_status` (`tenant_id`, `status`),
  KEY `idx_equipment_warranty` (`tenant_id`, `warranty_until`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='设备台账';

CREATE TABLE IF NOT EXISTS `equipment_maintenance` (
  `id`            BIGINT       NOT NULL,
  `tenant_id`     BIGINT       NOT NULL,
  `equipment_id`  BIGINT       NOT NULL,
  `maint_type`    VARCHAR(16)  NOT NULL                COMMENT 'MAINTENANCE 保养 / REPAIR 维修 / CALIBRATION 校准',
  `done_date`     DATE         NOT NULL,
  `next_due_date` DATE         DEFAULT NULL            COMMENT '下次到期，用于待保养提醒',
  `cost`          DECIMAL(10,2) NOT NULL DEFAULT 0,
  `vendor`        VARCHAR(64)  DEFAULT NULL            COMMENT '服务商 / 工程师',
  `content`       VARCHAR(500) DEFAULT NULL,
  `result`        VARCHAR(16)  NOT NULL DEFAULT 'OK'   COMMENT 'OK 合格 / NG 不合格',
  `operator`      VARCHAR(32)  DEFAULT NULL,
  `created_at`    DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_maint_equipment` (`tenant_id`, `equipment_id`, `done_date`),
  KEY `idx_maint_due` (`tenant_id`, `next_due_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='设备维护记录';

CREATE TABLE IF NOT EXISTS `disinfection_record` (
  `id`             BIGINT       NOT NULL,
  `tenant_id`      BIGINT       NOT NULL,
  `batch_no`       VARCHAR(32)  NOT NULL                COMMENT '灭菌批次号',
  `method`         VARCHAR(16)  NOT NULL                COMMENT 'STEAM 高压蒸汽 / PLASMA 低温等离子 / CHEMICAL 化学浸泡 / UV 紫外线',
  `equipment_name` VARCHAR(64)  DEFAULT NULL            COMMENT '灭菌设备',
  `started_at`     DATETIME     NOT NULL,
  `ended_at`       DATETIME     DEFAULT NULL,
  `temperature`    DECIMAL(6,2) DEFAULT NULL            COMMENT '℃',
  `duration_min`   INT          DEFAULT NULL,
  `pack_count`     INT          NOT NULL DEFAULT 0      COMMENT '灭菌包数',
  `monitor_result` VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待判读 / PASS 合格 / FAIL 不合格',
  `operator`       VARCHAR(32)  DEFAULT NULL,
  `reviewer`       VARCHAR(32)  DEFAULT NULL,
  `remark`         VARCHAR(255) DEFAULT NULL,
  `created_by`     VARCHAR(64)  DEFAULT NULL,
  `created_at`     DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_disinfection_batch` (`tenant_id`, `batch_no`),
  KEY `idx_disinfection_time` (`tenant_id`, `started_at`),
  KEY `idx_disinfection_monitor` (`tenant_id`, `monitor_result`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='消毒灭菌记录';

CREATE TABLE IF NOT EXISTS `medical_waste_record` (
  `id`              BIGINT        NOT NULL,
  `tenant_id`       BIGINT        NOT NULL,
  `record_date`     DATE          NOT NULL,
  `category`        VARCHAR(16)   NOT NULL                COMMENT 'INFECTIOUS 感染性 / INJURIOUS 损伤性 / PATHOLOGICAL 病理性 / PHARMACEUTICAL 药物性 / CHEMICAL 化学性',
  `weight_kg`       DECIMAL(10,2) NOT NULL DEFAULT 0      COMMENT '重量（kg），医废按重量结算',
  `bag_count`       INT           NOT NULL DEFAULT 0,
  `box_count`       INT           NOT NULL DEFAULT 0      COMMENT '锐器盒数量',
  `handover_person` VARCHAR(32)   DEFAULT NULL            COMMENT '交接人',
  `receiver_org`    VARCHAR(64)   DEFAULT NULL            COMMENT '回收单位',
  `manifest_no`     VARCHAR(64)   DEFAULT NULL            COMMENT '转移联单号，环保核查凭此追溯',
  `disposal_method` VARCHAR(32)   DEFAULT NULL,
  `remark`          VARCHAR(255)  DEFAULT NULL,
  `created_by`      VARCHAR(64)   DEFAULT NULL,
  `created_at`      DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_waste_date` (`tenant_id`, `record_date`),
  KEY `idx_waste_category` (`tenant_id`, `category`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='医疗废物记录';

-- 菜单与权限点（主键按当前最大值递增，避免与老库占用冲突）
SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:infection:view',   '感控与设备',   'MENU',   NULL, 'infection', 'shield', 97, 1),
(@perm_base + 2, 'clinic:infection:manage', '消毒医废与设备', 'ACTION', NULL, NULL, NULL, 220, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:infection:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:infection:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:infection:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:infection:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:infection:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:infection:manage');
