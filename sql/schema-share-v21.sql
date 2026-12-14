-- v21：患者分享短链、邀请奖励与积分类型扩展。执行前请备份。
-- 已有数据库执行一次；全新初始化直接用 schema-mysql.sql 即可。
SET NAMES utf8mb4;

-- 门店可自定义「分享有礼」奖励积分数，默认 100
ALTER TABLE `tenant`
    ADD COLUMN `share_reward_points` INT NOT NULL DEFAULT 100
    COMMENT '好友通过分享首次进入时给推荐人的积分' AFTER `points_per_yuan`;

-- 积分流水类型扩展：SHARE 分享奖励、CAMPAIGN 活动奖励
ALTER TABLE `points_txn`
    MODIFY COLUMN `type` VARCHAR(16) NOT NULL
    COMMENT 'GRANT/SHARE/CAMPAIGN/RELEASE 增加，DEDUCT/REDEEM 减少';

-- 一条短链 = 一位推荐人 + 一家门店。短码同时用于短链 URL 与小程序码 scene
CREATE TABLE IF NOT EXISTS `share_link` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL                COMMENT '门店',
  `patient_id`  BIGINT       NOT NULL                COMMENT '推荐人（小程序患者全局身份）',
  `code`        VARCHAR(16)  NOT NULL                COMMENT '短码，用于 /s/{code} 与小程序码 scene=r={code}',
  `status`      VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
  `visit_count` INT          NOT NULL DEFAULT 0,
  `expire_at`   DATETIME     DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `updated_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_share_link_code` (`code`),
  KEY `idx_share_link_owner` (`tenant_id`, `patient_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='患者分享短链';

-- 同一好友在同一门店只能给一位推荐人发一次奖励，唯一键即防刷闸门
CREATE TABLE IF NOT EXISTS `share_reward` (
  `id`          BIGINT      NOT NULL,
  `tenant_id`   BIGINT      NOT NULL                COMMENT '门店',
  `referrer_id` BIGINT      NOT NULL                COMMENT '获得积分的推荐人',
  `invitee_id`  BIGINT      NOT NULL                COMMENT '通过分享进入的好友',
  `link_code`   VARCHAR(16) DEFAULT NULL,
  `points`      INT         NOT NULL,
  `created_at`  DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_share_reward_invitee` (`tenant_id`, `invitee_id`),
  KEY `idx_share_reward_referrer` (`tenant_id`, `referrer_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='分享邀请奖励记录';
