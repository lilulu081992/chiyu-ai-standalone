-- -----------------------------------------------------------------------------
-- v35 咨询与转介：在线咨询会话 + 会话消息 + 患者转介
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `consult_session` (
  `id`                  BIGINT        NOT NULL,
  `tenant_id`           BIGINT        NOT NULL,
  `session_no`          VARCHAR(32)   NOT NULL,
  `patient_id`          BIGINT        DEFAULT NULL COMMENT '已建档患者，可空',
  `patient_name`        VARCHAR(64)   DEFAULT NULL,
  `phone`               VARCHAR(32)   DEFAULT NULL,
  `channel`             VARCHAR(16)   NOT NULL COMMENT 'WECHAT/WEB/PHONE/INAPP',
  `source`              VARCHAR(24)   DEFAULT NULL COMMENT '小程序/公众号/朋友圈/电话/到店',
  `intent_item`         VARCHAR(128)  DEFAULT NULL COMMENT '意向项目',
  `content`             VARCHAR(1000) NOT NULL COMMENT '首条咨询内容',
  `status`              VARCHAR(16)   NOT NULL DEFAULT 'NEW' COMMENT 'NEW/CLAIMED/CONVERTED/CLOSED/INVALID',
  `assigned_to`         VARCHAR(64)   DEFAULT NULL COMMENT '接待人',
  `first_reply_at`      DATETIME      DEFAULT NULL,
  `converted_patient_id` BIGINT       DEFAULT NULL COMMENT '转化后的到店档案',
  `converted_at`        DATETIME      DEFAULT NULL,
  `remark`              VARCHAR(255)  DEFAULT NULL,
  `created_by`          VARCHAR(64)   DEFAULT NULL,
  `created_at`          DATETIME      DEFAULT NULL,
  `updated_at`          DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_consult_no` (`tenant_id`, `session_no`),
  KEY `idx_consult_status` (`tenant_id`, `status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='在线咨询会话';

CREATE TABLE IF NOT EXISTS `consult_message` (
  `id`          BIGINT        NOT NULL,
  `tenant_id`   BIGINT        NOT NULL,
  `session_id`  BIGINT        NOT NULL,
  `sender_role` VARCHAR(12)   NOT NULL COMMENT 'PATIENT/STAFF/SYSTEM',
  `content`     VARCHAR(1000) NOT NULL,
  `created_by`  VARCHAR(64)   DEFAULT NULL,
  `created_at`  DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_consult_msg` (`session_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='咨询会话消息';

CREATE TABLE IF NOT EXISTS `patient_referral` (
  `id`                  BIGINT        NOT NULL,
  `tenant_id`           BIGINT        NOT NULL,
  `referral_no`         VARCHAR(32)   NOT NULL,
  `referral_type`       VARCHAR(12)   NOT NULL DEFAULT 'NEW' COMMENT 'NEW=老带新 / BRANCH=门店转诊',
  `referrer_patient_id` BIGINT        DEFAULT NULL COMMENT '介绍人档案',
  `referrer_name`       VARCHAR(64)   DEFAULT NULL,
  `referrer_phone`      VARCHAR(32)   DEFAULT NULL,
  `referred_name`       VARCHAR(64)   NOT NULL,
  `referred_phone`      VARCHAR(32)   DEFAULT NULL,
  `referred_patient_id` BIGINT        DEFAULT NULL COMMENT '被介绍人建档后关联',
  `status`              VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ARRIVED/CONVERTED/EXPIRED/CANCELLED',
  `reward_points`       INT           NOT NULL DEFAULT 0,
  `reward_status`       VARCHAR(12)   NOT NULL DEFAULT 'NONE' COMMENT 'NONE/PENDING/GRANTED',
  `reward_granted_at`   DATETIME      DEFAULT NULL,
  `reward_remark`       VARCHAR(255)  DEFAULT NULL,
  `remark`              VARCHAR(255)  DEFAULT NULL,
  `created_by`          VARCHAR(64)   DEFAULT NULL,
  `created_at`          DATETIME      DEFAULT NULL,
  `updated_at`          DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_referral_no` (`tenant_id`, `referral_no`),
  KEY `idx_referral_status` (`tenant_id`, `status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='患者转介';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:consult:view',   '咨询与转介', 'MENU',   NULL, 'consult', 'chat', 100, 1),
(@perm_base + 2, 'clinic:consult:manage', '接待与转介', 'ACTION', NULL, NULL, NULL, 223, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:consult:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:consult:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:consult:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:consult:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:consult:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:consult:manage');
