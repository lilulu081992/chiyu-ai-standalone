-- v19：治疗计划（种植 / 正畸 / 多阶段疗程）。执行前请备份。
-- 新增四张表，全部带 tenant_id，由 MyBatis-Plus 租户插件自动隔离。
-- 本脚本可重复执行（CREATE TABLE IF NOT EXISTS）。
-- 用法：docker exec -i chiyu-mysql mysql -uroot -p"$RP" chiyu_ai < schema-treatment-plan-v19.sql
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `treatment_plan` (
  `id`                BIGINT        NOT NULL,
  `tenant_id`         BIGINT        NOT NULL              COMMENT '门店',
  `clinic_patient_id` BIGINT        NOT NULL              COMMENT '患者档案',
  `plan_no`           VARCHAR(32)   NOT NULL              COMMENT '方案编号，门店内唯一',
  `title`             VARCHAR(128)  NOT NULL              COMMENT '方案名称',
  `diagnosis`         VARCHAR(500)  DEFAULT NULL          COMMENT '诊断 / 方案概述',
  `doctor_id`         BIGINT        DEFAULT NULL,
  `doctor_name`       VARCHAR(64)   DEFAULT NULL,
  `start_date`        DATE          DEFAULT NULL,
  `end_date`          DATE          DEFAULT NULL          COMMENT '预计完成日期',
  `tooth_positions`   VARCHAR(200)  DEFAULT NULL          COMMENT '涉及牙位（FDI），由项目明细派生',
  `status`            VARCHAR(20)   NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/ACTIVE/COMPLETED/CANCELLED',
  `total_amount`      DECIMAL(12,2) NOT NULL DEFAULT 0     COMMENT '项目明细合计，服务端计算',
  `paid_amount`       DECIMAL(12,2) NOT NULL DEFAULT 0     COMMENT '已核销分期合计',
  `remark`            VARCHAR(500)  DEFAULT NULL,
  `created_by`        VARCHAR(64)   DEFAULT NULL,
  `created_at`        DATETIME      DEFAULT NULL,
  `updated_at`        DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tp_no` (`tenant_id`, `plan_no`),
  KEY `idx_tp_tenant_patient` (`tenant_id`, `clinic_patient_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='治疗计划';

CREATE TABLE IF NOT EXISTS `treatment_plan_stage` (
  `id`           BIGINT       NOT NULL,
  `tenant_id`    BIGINT       NOT NULL,
  `plan_id`      BIGINT       NOT NULL,
  `seq`          INT          NOT NULL                 COMMENT '服务端按提交顺序编号',
  `name`         VARCHAR(128) NOT NULL,
  `planned_date` DATE         DEFAULT NULL,
  `status`       VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/IN_PROGRESS/DONE/SKIPPED',
  `remark`       VARCHAR(255) DEFAULT NULL,
  `completed_at` DATETIME     DEFAULT NULL,
  `created_at`   DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tps_plan_seq` (`plan_id`, `seq`),
  KEY `idx_tps_plan` (`plan_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='治疗计划阶段';

CREATE TABLE IF NOT EXISTS `treatment_plan_item` (
  `id`         BIGINT        NOT NULL,
  `tenant_id`  BIGINT        NOT NULL,
  `plan_id`    BIGINT        NOT NULL,
  `stage_id`   BIGINT        NOT NULL,
  `item_name`  VARCHAR(128)  NOT NULL,
  `tooth_code` VARCHAR(4)    DEFAULT NULL              COMMENT 'FDI 牙位，可为空表示不针对具体牙',
  `quantity`   DECIMAL(10,2) NOT NULL DEFAULT 1,
  `unit_price` DECIMAL(10,2) NOT NULL DEFAULT 0,
  `amount`     DECIMAL(12,2) NOT NULL DEFAULT 0        COMMENT 'quantity × unit_price，服务端计算',
  `remark`     VARCHAR(255)  DEFAULT NULL,
  `created_at` DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_tpi_plan` (`plan_id`),
  KEY `idx_tpi_tooth` (`tenant_id`, `tooth_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='治疗计划项目';

CREATE TABLE IF NOT EXISTS `treatment_plan_payment` (
  `id`          BIGINT        NOT NULL,
  `tenant_id`   BIGINT        NOT NULL,
  `plan_id`     BIGINT        NOT NULL,
  `seq`         INT           NOT NULL,
  `name`        VARCHAR(128)  NOT NULL,
  `due_date`    DATE          DEFAULT NULL,
  `amount`      DECIMAL(12,2) NOT NULL DEFAULT 0,
  `status`      VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PAID/WAIVED',
  `paid_amount` DECIMAL(12,2) NOT NULL DEFAULT 0,
  `paid_at`     DATETIME      DEFAULT NULL,
  `bill_id`     BIGINT        DEFAULT NULL              COMMENT '核销到的收费单；退款后解绑重核',
  `remark`      VARCHAR(255)  DEFAULT NULL,
  `created_at`  DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tpp_plan_seq` (`plan_id`, `seq`),
  KEY `idx_tpp_plan` (`plan_id`),
  KEY `idx_tpp_bill` (`tenant_id`, `bill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='治疗计划分期收款';
