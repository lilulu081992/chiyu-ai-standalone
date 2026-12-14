-- v19 治疗计划：菜单 / 权限点 / 角色授权（幂等，可重复执行）
-- 前提：已执行 schema-treatment-plan-v19.sql
-- 用法：docker exec -i chiyu-mysql mysql -uroot -p"$RP" chiyu_ai < data-treatment-plan-v19.sql
SET NAMES utf8mb4;

INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9450, 'clinic:plan:view',   '治疗计划',   'MENU',   NULL, 'plans', 'clipboard', 92, 1),
(9451, 'clinic:plan:manage', '方案与收款维护', 'ACTION', NULL, NULL, NULL, 215, 1);

-- 平台与门店管理员可写；员工只读方案，不能改结构、不能核销收款
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(9180, 'PLATFORM_ADMIN', 'clinic:plan:view'),
(9181, 'PLATFORM_ADMIN', 'clinic:plan:manage'),
(9235, 'TENANT_ADMIN',   'clinic:plan:view'),
(9236, 'TENANT_ADMIN',   'clinic:plan:manage'),
(9325, 'STAFF',          'clinic:plan:view');
