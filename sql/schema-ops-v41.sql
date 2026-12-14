-- =============================================================================
-- v41：椅位、排班模板、预约提醒、牙周指标、技工单 SLA
-- =============================================================================
-- 覆盖范围（对应 docs/椅位与排班增强-v41改动说明.md）：
--   P0-A 椅位字典 chair + doctor_shift/appointment 增可空列
--   P0-B 预约提醒流水 appointment_notice
--   P1-A 排班模板 shift_template
--   P1-B 牙周指标 oral_exam_finding 增可空列
--   P1-C 技工单 SLA 与成本 denture_order 增可空列
--
-- 执行：mysql -u<user> -p<pwd> <db> < sql/schema-ops-v41.sql
--
-- 幂等策略：
--   1. 建表一律 CREATE TABLE IF NOT EXISTS；
--   2. 加列一律先查 information_schema 再执行（MySQL 8 不支持 ADD COLUMN IF NOT EXISTS），
--      因此本脚本可重复执行，不需要手工判断「这一列加过没有」。
--
-- 只增不删：所有新列均可空或带默认值，不修改既有列语义、不动存量数据，
-- 回退只需 DROP COLUMN / DROP TABLE（见改动说明第「回退」节）。
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 0. 幂等加列过程：存在则跳过，不存在才 ADD COLUMN
-- -----------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS `v41_add_column`;
DELIMITER $$
CREATE PROCEDURE `v41_add_column`(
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

DROP PROCEDURE IF EXISTS `v41_add_index`;
DELIMITER $$
CREATE PROCEDURE `v41_add_index`(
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
-- 1. 椅位字典（P0-A）
--    一个诊室可放多把牙椅，room 只是文字描述，排序与启停由 status/sort_no 控制。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `chair` (
  `id`         BIGINT      NOT NULL                COMMENT '雪花 ID',
  `tenant_id`  BIGINT      NOT NULL                COMMENT '门店',
  `code`       VARCHAR(16) NOT NULL                COMMENT '椅位编号，如 C1',
  `name`       VARCHAR(32) DEFAULT NULL            COMMENT '显示名，如 一诊室 1 号椅',
  `room`       VARCHAR(32) DEFAULT NULL            COMMENT '所属诊室（文字）',
  `status`     TINYINT     NOT NULL DEFAULT 1      COMMENT '1 启用 / 0 停用',
  `sort_no`    INT         NOT NULL DEFAULT 0      COMMENT '排班表列顺序',
  `created_at` DATETIME    DEFAULT NULL,
  `updated_at` DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_chair_code` (`tenant_id`, `code`),
  KEY `idx_chair_status` (`tenant_id`, `status`, `sort_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='椅位（牙椅）字典';

-- -----------------------------------------------------------------------------
-- 2. 排班模板（P1-A）
--    只做「批量生成器」，生成的 doctor_shift 才是号源唯一真相源。
--    uk 保证同医同星期同时段只有一条模板，重复保存走更新而不是堆数据。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `shift_template` (
  `id`             BIGINT       NOT NULL,
  `tenant_id`      BIGINT       NOT NULL,
  `doctor_id`      BIGINT       NOT NULL             COMMENT '医生',
  `doctor_name`    VARCHAR(64)  DEFAULT NULL         COMMENT '姓名快照，改名不影响历史',
  `weekday`        TINYINT      NOT NULL             COMMENT '1=周一 … 7=周日',
  `start_time`     VARCHAR(8)   NOT NULL             COMMENT 'HH:mm',
  `end_time`       VARCHAR(8)   DEFAULT NULL         COMMENT 'HH:mm',
  `slot_minutes`   INT          NOT NULL DEFAULT 30  COMMENT '号源粒度 15/20/30/60',
  `chair_id`       BIGINT       DEFAULT NULL         COMMENT '默认椅位，可空',
  `status`         VARCHAR(16)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL 出诊 / OFF 停诊',
  `effective_from` DATE         DEFAULT NULL         COMMENT '生效起（含）',
  `effective_to`   DATE         DEFAULT NULL         COMMENT '生效止（含）',
  `remark`         VARCHAR(255) DEFAULT NULL,
  `created_by`     VARCHAR(64)  DEFAULT NULL,
  `created_at`     DATETIME     DEFAULT NULL,
  `updated_at`     DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_shift_template` (`tenant_id`, `doctor_id`, `weekday`, `start_time`),
  KEY `idx_shift_template_doctor` (`tenant_id`, `doctor_id`, `weekday`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='周期性排班模板';

-- -----------------------------------------------------------------------------
-- 3. 预约提醒流水（P0-B）
--    (appointment_id, notice_type) 唯一 —— 定时任务重复执行不会重复骚扰患者。
--    与 appointment.notified 职责不同：notified 是「是否成功推送过」的交付凭据，
--    本表是「哪类提醒哪天推过」的幂等流水。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `appointment_notice` (
  `id`             BIGINT       NOT NULL,
  `tenant_id`      BIGINT       NOT NULL,
  `appointment_id` BIGINT       NOT NULL,
  `notice_type`    VARCHAR(16)  NOT NULL             COMMENT 'DAY_BEFORE 前一天 / SAME_DAY 当日',
  `notice_date`    DATE         NOT NULL             COMMENT '推送日期',
  `channel`        VARCHAR(16)  DEFAULT NULL         COMMENT '通知通道快照',
  `status`         VARCHAR(16)  NOT NULL             COMMENT 'OK / FAIL / SKIP',
  `detail`         VARCHAR(255) DEFAULT NULL,
  `created_at`     DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_appointment_notice` (`appointment_id`, `notice_type`),
  KEY `idx_appointment_notice_date` (`tenant_id`, `notice_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='预约提醒幂等流水';

-- -----------------------------------------------------------------------------
-- 4. 既有表增列（全部可空 / 有默认值，存量行行为与 v40 一致）
-- -----------------------------------------------------------------------------
-- 4.1 班次：椅位与生成来源模板。刻意不纳入 uk_shift_slot：
--     现有唯一键已保证「同医同时段唯一」，纳入椅位会放宽约束引发双订。
CALL v41_add_column('doctor_shift', 'chair_id', 'BIGINT DEFAULT NULL COMMENT ''椅位，可空'' AFTER `reason`');
CALL v41_add_column('doctor_shift', 'template_id', 'BIGINT DEFAULT NULL COMMENT ''生成来源模板，可空'' AFTER `chair_id`');

-- 4.2 预约：初诊/复诊、预计时长、椅位、排队号
CALL v41_add_column('appointment', 'visit_type', 'VARCHAR(16) DEFAULT ''FIRST'' COMMENT ''FIRST 初诊 / REVISIT 复诊'' AFTER `notified`');
CALL v41_add_column('appointment', 'est_minutes', 'INT DEFAULT NULL COMMENT ''预计诊疗时长（分钟）'' AFTER `visit_type`');
CALL v41_add_column('appointment', 'chair_id', 'BIGINT DEFAULT NULL COMMENT ''椅位，可空'' AFTER `est_minutes`');
CALL v41_add_column('appointment', 'queue_no', 'INT DEFAULT NULL COMMENT ''当日排队号，叫号时分配'' AFTER `chair_id`');

-- queue_no 为 NULL 不参与唯一性（MySQL 唯一索引允许多个 NULL），
-- 只有真正叫过号的单据才受约束，并发重号由数据库兜底。
CALL v41_add_index('appointment', 'uk_appointment_queue',
    'UNIQUE INDEX `uk_appointment_queue` (`tenant_id`, `appoint_date`, `queue_no`)');

-- 4.3 牙周指标（P1-B）：风险指数读时计算，不落冗余列
CALL v41_add_column('oral_exam_finding', 'pocket_depth', 'INT DEFAULT NULL COMMENT ''牙周袋深度 mm，0-15'' AFTER `note`');
CALL v41_add_column('oral_exam_finding', 'mobility', 'TINYINT DEFAULT NULL COMMENT ''松动度 0-3'' AFTER `pocket_depth`');
CALL v41_add_column('oral_exam_finding', 'bleeding', 'TINYINT DEFAULT NULL COMMENT ''探诊出血 0/1'' AFTER `mobility`');
CALL v41_add_column('oral_exam_finding', 'attachment_loss', 'INT DEFAULT NULL COMMENT ''附着丧失 mm，0-15'' AFTER `bleeding`');
CALL v41_add_column('oral_exam_finding', 'furcation', 'TINYINT DEFAULT NULL COMMENT ''根分叉病变 0-3'' AFTER `attachment_loss`');

-- 4.4 技工单 SLA 与成本（P1-C）
CALL v41_add_column('denture_order', 'sla_due', 'DATE DEFAULT NULL COMMENT ''SLA 交期，超期即预警'' AFTER `completed_date`');
CALL v41_add_column('denture_order', 'stage', 'VARCHAR(16) DEFAULT NULL COMMENT ''ORDER_SENT/RETURNED/TRY_IN/REWORK/DONE'' AFTER `sla_due`');
CALL v41_add_column('denture_order', 'cost_material', 'DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT ''材料成本'' AFTER `stage`');
CALL v41_add_column('denture_order', 'cost_labor', 'DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT ''人工成本'' AFTER `cost_material`');

-- -----------------------------------------------------------------------------
-- 5. 清理临时过程，避免留在库里
-- -----------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS `v41_add_column`;
DROP PROCEDURE IF EXISTS `v41_add_index`;
