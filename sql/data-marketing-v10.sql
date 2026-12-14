-- v10：营销活动菜单与授权（可重复执行）
-- 复用已有 marketing_campaign / marketing_claim 表，仅新增权限点。
-- 商户管理员可维护；员工只读，便于前台查看活动与到店核销。

-- 客户端字符集必须显式声明：默认 latin1 时中文会被双重编码存坏，
-- 表现为页面显示 åD'î'à°ae½'ðèâé 之类乱码（修复见 fix-perm-name-encoding.sql）
SET NAMES utf8mb4;

INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status)
SELECT 9444, 'marketing:view', '营销活动', 'MENU', NULL, 'marketing', 'gift', 44, 1
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE code = 'marketing:view');

INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status)
SELECT 9445, 'marketing:manage', '活动维护', 'ACTION', NULL, NULL, NULL, 290, 1
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE code = 'marketing:manage');

INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9337, 'TENANT_ADMIN', 'marketing:view'
WHERE NOT EXISTS (
    SELECT 1 FROM sys_role_permission
    WHERE role_code = 'TENANT_ADMIN' AND perm_code = 'marketing:view'
);

INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9338, 'TENANT_ADMIN', 'marketing:manage'
WHERE NOT EXISTS (
    SELECT 1 FROM sys_role_permission
    WHERE role_code = 'TENANT_ADMIN' AND perm_code = 'marketing:manage'
);

INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9339, 'STAFF', 'marketing:view'
WHERE NOT EXISTS (
    SELECT 1 FROM sys_role_permission
    WHERE role_code = 'STAFF' AND perm_code = 'marketing:view'
);
