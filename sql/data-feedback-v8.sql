-- =============================================================================
-- v8 使用反馈：生产库增量脚本（幂等，可重复执行）
-- 内容：feedback 建表（schema-mysql.sql 已同步）+ 菜单权限点 + 角色授权
-- 用法：docker exec -i chiyu-mysql mysql -uroot -p"$RP" chiyu_ai < data-feedback-v8.sql
-- =============================================================================

-- mysql CLI 默认 latin1，不显式声明中文会双重编码乱码
SET NAMES utf8mb4;

-- ---------- 1. 反馈表 ----------
CREATE TABLE IF NOT EXISTS `feedback` (
  `id`         BIGINT        NOT NULL                 COMMENT '主键',
  `tenant_id`  BIGINT        NOT NULL                 COMMENT '门店',
  `user_id`    BIGINT        DEFAULT NULL             COMMENT '提交人账号',
  `user_name`  VARCHAR(64)   DEFAULT NULL             COMMENT '提交人展示名（冗余）',
  `category`   VARCHAR(32)   DEFAULT '其他'           COMMENT '功能建议/使用问题/数据错误/其他',
  `content`    VARCHAR(2000) NOT NULL                 COMMENT '反馈内容',
  `contact`    VARCHAR(64)   DEFAULT NULL             COMMENT '可选联系方式',
  `status`     VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待处理 / REPLIED 已回复',
  `reply`      VARCHAR(2000) DEFAULT NULL             COMMENT '运营回复',
  `replied_by` VARCHAR(64)   DEFAULT NULL             COMMENT '回复人',
  `replied_at` DATETIME      DEFAULT NULL             COMMENT '回复时间',
  `created_at` DATETIME      DEFAULT NULL             COMMENT '提交时间',
  `updated_at` DATETIME      DEFAULT NULL             COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_feedback_tenant` (`tenant_id`, `created_at`),
  KEY `idx_feedback_status` (`status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='商户使用反馈';

-- ---------- 2. 菜单与权限点 ----------
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9440, 'feedback:view',   '使用反馈', 'MENU',   NULL, 'feedback', 'message', 65, 1),
(9441, 'feedback:submit', '提交反馈', 'ACTION', NULL, NULL, NULL, 270, 1),
(9442, 'feedback:manage', '回复反馈', 'ACTION', NULL, NULL, NULL, 280, 1);

-- ---------- 3. 角色授权 ----------
-- 平台：查看全部并回复；商户与员工：查看本店并提交
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(9330, 'PLATFORM_ADMIN', 'feedback:view'),
(9331, 'PLATFORM_ADMIN', 'feedback:manage'),
(9332, 'TENANT_ADMIN',   'feedback:view'),
(9333, 'TENANT_ADMIN',   'feedback:submit'),
(9334, 'STAFF',          'feedback:view'),
(9335, 'STAFF',          'feedback:submit');
