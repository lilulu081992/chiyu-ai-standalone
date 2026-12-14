-- v9：平台门店管理菜单与授权（可重复执行）
-- 仅新增权限点与平台授权，不改表结构。

-- 客户端字符集必须显式声明：默认 latin1 时中文会被双重编码存坏，
-- 表现为页面显示 åD'î'à°ae½'ðèâé 之类乱码（修复见 fix-perm-name-encoding.sql）
SET NAMES utf8mb4;

INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status)
SELECT 9443, 'store:admin', '门店管理', 'MENU', NULL, 'stores', 'grid', 12, 1
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE code = 'store:admin');

INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9336, 'PLATFORM_ADMIN', 'store:admin'
WHERE NOT EXISTS (
    SELECT 1 FROM sys_role_permission
    WHERE role_code = 'PLATFORM_ADMIN' AND perm_code = 'store:admin'
);
