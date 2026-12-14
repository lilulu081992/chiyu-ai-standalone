-- =============================================================================
-- v25：门店自带大模型 Key（BYOK）+ AI 助理用量统计
-- 执行前必须设置环境变量 CHIYU_LLM_KEY_SECRET（任意长度字符串，用于派生 AES-256 主密钥）。
-- 未设置时保存 Key 的接口会拒绝入库，绝不允许明文落库。
-- 本脚本幂等，可重复执行。
-- =============================================================================

-- 1. 门店大模型凭证：只存 AES-256-GCM 密文与脱敏掩码
CREATE TABLE IF NOT EXISTS `tenant_llm_config` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL            COMMENT '门店，受租户插件隔离',
  `provider`    VARCHAR(32)  NOT NULL DEFAULT 'DEEPSEEK',
  `key_cipher`  VARCHAR(512) NOT NULL            COMMENT 'AES-256-GCM 密文(Base64)，明文永不入库',
  `key_mask`    VARCHAR(64)  NOT NULL            COMMENT '仅用于界面回显的脱敏掩码',
  `status`      TINYINT      NOT NULL DEFAULT 1  COMMENT '1 启用 / 0 停用',
  `created_by`  BIGINT       DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `updated_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_llm_config` (`tenant_id`, `provider`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='门店自带大模型凭证(BYOK)';

-- 2. AI 助理大模型调用流水：只记次数/成败/token/错误码，不记 Key、问句原文与错误详情
CREATE TABLE IF NOT EXISTS `ai_assistant_usage` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL      COMMENT '门店，受租户插件隔离',
  `user_id`           BIGINT       DEFAULT NULL,
  `call_type`         VARCHAR(32)  NOT NULL DEFAULT 'CLASSIFY',
  `status`            VARCHAR(16)  NOT NULL      COMMENT 'SUCCESS/FAIL',
  `error_code`        VARCHAR(32)  DEFAULT NULL  COMMENT '固定错误码，禁止存错误详情',
  `prompt_tokens`     INT          NOT NULL DEFAULT 0,
  `completion_tokens` INT          NOT NULL DEFAULT 0,
  `latency_ms`        INT          NOT NULL DEFAULT 0,
  `created_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_ai_assistant_usage_tenant_time` (`tenant_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='AI报表助理大模型调用流水';

-- 3. 配置权限：只授予平台与门店管理员，普通员工不可配置
INSERT INTO `sys_permission` (id, code, name, type, parent_code, path, icon, sort, status)
SELECT 9466, 'assistant:config', 'AI 助理-门店Key配置', 'ACTION', NULL, NULL, NULL, 222, 1
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE code = 'assistant:config');

INSERT INTO `sys_role_permission` (id, role_code, perm_code)
SELECT 9353, 'PLATFORM_ADMIN', 'assistant:config'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE role_code = 'PLATFORM_ADMIN' AND perm_code = 'assistant:config');

INSERT INTO `sys_role_permission` (id, role_code, perm_code)
SELECT 9354, 'TENANT_ADMIN', 'assistant:config'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE role_code = 'TENANT_ADMIN' AND perm_code = 'assistant:config');
