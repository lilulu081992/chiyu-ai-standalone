-- v28：门店负责人通过微信公众号接收日报（订阅号可用）。
-- 已有数据库执行一次；全新初始化直接用 schema-mysql.sql 即可。执行前请备份。
SET NAMES utf8mb4;

-- 公众号关注者与门店的绑定关系。一个门店可绑多人，一个微信只能绑一家门店（同一公众号下）。
-- 订阅号没有「带参二维码」和「网页授权」，所以绑定靠「后台生成绑定码 → 负责人在公众号里发一句话」。
CREATE TABLE IF NOT EXISTS `wx_mp_follower` (
  `id`               BIGINT      NOT NULL,
  `tenant_id`        BIGINT      NOT NULL                COMMENT '门店',
  `user_id`          BIGINT      DEFAULT NULL            COMMENT '绑定的后台账号，可为空（只要门店）',
  `openid`           VARCHAR(64) NOT NULL                COMMENT '公众号 openid',
  `nickname`         VARCHAR(64) DEFAULT NULL            COMMENT '微信昵称，仅用于后台展示',
  `subscribed`       TINYINT     NOT NULL DEFAULT 1      COMMENT '1 仍关注 / 0 已取关',
  `bound_at`         DATETIME    DEFAULT NULL,
  `last_interact_at` DATETIME    DEFAULT NULL            COMMENT '最后一次与公众号交互时间，客服消息 48 小时窗口据此判定',
  `created_at`       DATETIME    DEFAULT NULL,
  `updated_at`       DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_wx_mp_follower_tenant_openid` (`tenant_id`, `openid`),
  KEY `idx_wx_mp_follower_openid` (`openid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='公众号关注者与门店绑定';

-- 一次性绑定码。后台生成、负责人手输，10~30 分钟过期，用过即作废。
CREATE TABLE IF NOT EXISTS `wx_mp_bind_code` (
  `id`          BIGINT      NOT NULL,
  `tenant_id`   BIGINT      NOT NULL                COMMENT '门店',
  `user_id`     BIGINT      DEFAULT NULL            COMMENT '生成绑定码的后台账号',
  `code`        VARCHAR(16) NOT NULL                COMMENT '绑定码，形如 BD-7K3F2',
  `status`      VARCHAR(16) NOT NULL DEFAULT 'WAIT' COMMENT 'WAIT 待使用 / USED 已使用 / EXPIRED 已过期',
  `expire_at`   DATETIME    DEFAULT NULL,
  `used_openid` VARCHAR(64) DEFAULT NULL            COMMENT '使用它的 openid',
  `created_at`  DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_wx_mp_bind_code` (`code`),
  KEY `idx_wx_mp_bind_code_tenant` (`tenant_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='公众号绑定码';

-- 日报推送流水。唯一键 (门店, 日期, 通道) 是幂等闸门：定时任务重启、手动重推都不会重复发。
CREATE TABLE IF NOT EXISTS `report_push_log` (
  `id`          BIGINT      NOT NULL,
  `tenant_id`   BIGINT      NOT NULL,
  `report_date` DATE        NOT NULL,
  `channel`     VARCHAR(16) NOT NULL                COMMENT 'WXMP 公众号 / SMS 短信 / CONSOLE 仅日志',
  `status`      VARCHAR(16) NOT NULL                COMMENT 'OK 已送达 / NEED_INTERACT 需负责人先发一句话 / FAIL 失败 / NOBIND 无人绑定',
  `detail`      VARCHAR(255) DEFAULT NULL,
  `created_at`  DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_report_push_log` (`tenant_id`, `report_date`, `channel`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='日报推送流水';
