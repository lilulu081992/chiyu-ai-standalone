-- =============================================================================
-- v33：消息触达（由「智齿云口腔管理系统」短信/微信/站内信模块改造迁移）
-- 覆盖：消息模板、发送记录（短信 / 微信 / 站内信）
-- 执行：mysql -u<user> -p<pwd> <db> < sql/schema-message-v33.sql
-- 幂等：CREATE TABLE IF NOT EXISTS + INSERT IGNORE。
-- 说明：源系统 sms_history / wechat_notifications / patient_messages 均为空，
--       本批只建能力与模板；实际投递按 chiyu.message.dispatch 走 mock 或网关。
-- =============================================================================

CREATE TABLE IF NOT EXISTS `message_template` (
  `id`         BIGINT        NOT NULL,
  `tenant_id`  BIGINT        NOT NULL,
  `scene`      VARCHAR(24)   NOT NULL              COMMENT 'APPOINT_REMIND 预约提醒 / RECALL 复查 / PAYMENT 收费 / BIRTHDAY 生日 / FOLLOWUP 随访 / CUSTOM 自定义',
  `channel`    VARCHAR(12)   NOT NULL              COMMENT 'SMS / WECHAT / INAPP',
  `title`      VARCHAR(100)  NOT NULL,
  `content`    VARCHAR(1000) NOT NULL              COMMENT '支持变量 {patient} {date} {time}',
  `builtin`    TINYINT       NOT NULL DEFAULT 0,
  `status`     TINYINT       NOT NULL DEFAULT 1,
  `created_at` DATETIME      DEFAULT NULL,
  `updated_at` DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_message_template` (`tenant_id`, `scene`, `channel`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='消息模板';

CREATE TABLE IF NOT EXISTS `message_record` (
  `id`                BIGINT        NOT NULL,
  `tenant_id`         BIGINT        NOT NULL,
  `clinic_patient_id` BIGINT        DEFAULT NULL,
  `patient_name`      VARCHAR(64)   DEFAULT NULL   COMMENT '患者姓名快照',
  `phone`             VARCHAR(32)   DEFAULT NULL   COMMENT '脱敏手机号',
  `channel`           VARCHAR(12)   NOT NULL,
  `scene`             VARCHAR(24)   DEFAULT NULL,
  `template_id`       BIGINT        DEFAULT NULL,
  `title`             VARCHAR(100)  DEFAULT NULL,
  `content`           VARCHAR(1000) NOT NULL,
  `status`            VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SENT/FAILED/READ',
  `remark`            VARCHAR(255)  DEFAULT NULL   COMMENT '投递结果说明，失败原因写这里',
  `batch_no`          VARCHAR(32)   DEFAULT NULL   COMMENT '同一次群发共用',
  `sent_at`           DATETIME      DEFAULT NULL,
  `read_at`           DATETIME      DEFAULT NULL,
  `created_by`        VARCHAR(64)   DEFAULT NULL,
  `created_at`        DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_message_created` (`tenant_id`, `created_at`),
  KEY `idx_message_status` (`tenant_id`, `status`),
  KEY `idx_message_patient` (`tenant_id`, `clinic_patient_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='消息发送记录';

-- 菜单与权限点
SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:message:view',   '消息触达',   'MENU',   NULL, 'message', 'message', 98, 1),
(@perm_base + 2, 'clinic:message:manage', '模板与发送', 'ACTION', NULL, NULL, NULL, 221, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:message:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:message:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:message:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:message:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:message:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:message:manage');
