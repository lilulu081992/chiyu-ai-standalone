-- =============================================================================
-- v24 AI 报表助理：大模型意图分类 + 患者/病历检索权限
-- 目标库：MySQL 8（生产）。本脚本幂等，可重复执行。
-- 依赖：v23 schema-ai-assistant-v23.sql 已执行（sys_user_tenant.doctor_id、assistant:view）。
-- 说明：本版本无新增表/字段，仅增加 assistant:search 权限种子。
--       大模型配置通过环境变量注入（DEEPSEEK_API_KEY 等），不入库。
-- =============================================================================

-- 1. AI 助理检索权限（敏感：只授予已登录且通过门店/医生范围校验的角色）
INSERT INTO `sys_permission` (id, code, name, type, parent_code, path, icon, sort, status)
SELECT 9465, 'assistant:search', 'AI 助理-患者病历检索', 'ACTION', NULL, NULL, NULL, 221, 1
WHERE NOT EXISTS (SELECT 1 FROM `sys_permission` WHERE code = 'assistant:search');

INSERT INTO `sys_role_permission` (id, role_code, perm_code)
SELECT 9350, 'PLATFORM_ADMIN', 'assistant:search'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE role_code = 'PLATFORM_ADMIN' AND perm_code = 'assistant:search');

INSERT INTO `sys_role_permission` (id, role_code, perm_code)
SELECT 9351, 'TENANT_ADMIN', 'assistant:search'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE role_code = 'TENANT_ADMIN' AND perm_code = 'assistant:search');

INSERT INTO `sys_role_permission` (id, role_code, perm_code)
SELECT 9352, 'STAFF', 'assistant:search'
WHERE NOT EXISTS (SELECT 1 FROM `sys_role_permission` WHERE role_code = 'STAFF' AND perm_code = 'assistant:search');
