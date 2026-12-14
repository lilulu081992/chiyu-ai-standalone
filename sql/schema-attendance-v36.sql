-- -----------------------------------------------------------------------------
-- v36 考勤排班：员工档案 + 排班 + 考勤记录
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `employee` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL,
  `emp_no`      VARCHAR(32)  NOT NULL,
  `name`        VARCHAR(64)  NOT NULL,
  `role`        VARCHAR(32)  DEFAULT NULL COMMENT '医师/护士/前台/咨询师等',
  `department`  VARCHAR(64)  DEFAULT NULL,
  `phone`       VARCHAR(32)  DEFAULT NULL,
  `status`      VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/LEFT',
  `join_date`   DATE         DEFAULT NULL,
  `remark`      VARCHAR(255) DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `updated_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_employee_no` (`tenant_id`, `emp_no`),
  KEY `idx_employee_status` (`tenant_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='员工档案';

CREATE TABLE IF NOT EXISTS `employee_schedule` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL,
  `employee_id` BIGINT       NOT NULL,
  `work_date`   DATE         NOT NULL,
  `shift`       VARCHAR(16)  NOT NULL COMMENT '早班/中班/晚班/自定义',
  `start_time`  TIME         NOT NULL,
  `end_time`    TIME         NOT NULL,
  `department`  VARCHAR(64)  DEFAULT NULL,
  `remark`      VARCHAR(255) DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `updated_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_schedule_slot` (`tenant_id`, `employee_id`, `work_date`, `shift`),
  KEY `idx_schedule_date` (`tenant_id`, `work_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='员工排班';

CREATE TABLE IF NOT EXISTS `attendance_record` (
  `id`            BIGINT       NOT NULL,
  `tenant_id`     BIGINT       NOT NULL,
  `employee_id`   BIGINT       NOT NULL,
  `work_date`     DATE         NOT NULL,
  `clock_in`      DATETIME     DEFAULT NULL,
  `clock_out`     DATETIME     DEFAULT NULL,
  `status`        VARCHAR(16)  NOT NULL COMMENT 'NORMAL/LATE/EARLY/LATE_EARLY/ABSENT/LEAVE/MANUAL',
  `late_minutes`  INT          NOT NULL DEFAULT 0,
  `early_minutes` INT          NOT NULL DEFAULT 0,
  `work_minutes`  INT          NOT NULL DEFAULT 0,
  `source`        VARCHAR(12)  NOT NULL DEFAULT 'WEB' COMMENT 'WEB/MANUAL/IMPORT',
  `remark`        VARCHAR(255) DEFAULT NULL,
  `created_by`    VARCHAR(64)  DEFAULT NULL,
  `created_at`    DATETIME     DEFAULT NULL,
  `updated_at`    DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_attendance_day` (`tenant_id`, `employee_id`, `work_date`),
  KEY `idx_attendance_date` (`tenant_id`, `work_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='考勤记录';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:attendance:view',   '考勤排班', 'MENU',   NULL, 'attendance', 'calendar', 101, 1),
(@perm_base + 2, 'clinic:attendance:manage', '排班与打卡', 'ACTION', NULL, NULL, NULL, 224, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:attendance:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:attendance:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:attendance:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:attendance:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:attendance:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:attendance:manage');
