-- =============================================================================
-- v15：让门店员工能看到「门店概览」（幂等，可重复执行）
--
-- 问题：STAFF 角色有 report:view（日报）但没有 store:view，
--       前端导航按 store:view 判断可见性，结果店员完全进不了门店概览，
--       更看不到/推送今日日报。
--
-- 处理：给 STAFF 补 store:view 与只读的 usage:view。
--
-- 用法：docker exec -i chiyu-mysql mysql -uroot -p"$RP" chiyu_ai < data-perm-staff-overview-v15.sql
-- =============================================================================

SET NAMES utf8mb4;

INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9347, 'STAFF', 'store:view'
WHERE NOT EXISTS (
    SELECT 1 FROM sys_role_permission WHERE role_code = 'STAFF' AND perm_code = 'store:view'
);

INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9348, 'STAFF', 'usage:view'
WHERE NOT EXISTS (
    SELECT 1 FROM sys_role_permission WHERE role_code = 'STAFF' AND perm_code = 'usage:view'
);

SELECT role_code, perm_code
FROM sys_role_permission
WHERE role_code = 'STAFF'
ORDER BY perm_code;
