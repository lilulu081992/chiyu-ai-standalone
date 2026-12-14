-- =============================================================================
-- v11 权限拆分：把"平台级运维"从 ops:control 里摘出来（幂等，可重复执行）
--
-- 问题：recover / simulate-trip / transfer/reconcile / health 内部是
--       tenantMapper.selectList(null) 遍历全部门店，但过去和"本门店转移开关"
--       共用一个权限点 ops:control，而这个权限点授予了 TENANT_ADMIN。
--       结果：任意门店的店长点一下，就能关掉全平台诊所的呼叫转移（业务中断）。
--
-- 处理：新增 ops:platform，只授予 PLATFORM_ADMIN；
--       ops:control 保留给商户管理员，继续管自己门店的 enable/disable。
--
-- 用法：docker exec -i chiyu-mysql mysql -uroot -p"$RP" chiyu_ai < data-ops-perm-v11.sql
-- =============================================================================

-- mysql CLI 默认 latin1，不显式声明中文会双重编码乱码
SET NAMES utf8mb4;

-- ---------- 1. 权限点 ----------
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status)
SELECT 9446, 'ops:platform', '平台级运维', 'ACTION', NULL, NULL, NULL, 200, 1
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE code = 'ops:platform');

-- ---------- 2. 只授权给平台管理员 ----------
INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9340, 'PLATFORM_ADMIN', 'ops:platform'
WHERE NOT EXISTS (
    SELECT 1 FROM sys_role_permission
    WHERE role_code = 'PLATFORM_ADMIN' AND perm_code = 'ops:platform'
);

-- ---------- 3. 兜底：清掉任何非平台角色上的该权限 ----------
-- 防止历史数据或人工误授权把全平台操作又放给商户
DELETE FROM sys_role_permission
WHERE perm_code = 'ops:platform' AND role_code <> 'PLATFORM_ADMIN';

-- ---------- 4. 校验 ----------
SELECT rp.role_code, rp.perm_code
FROM sys_role_permission rp
WHERE rp.perm_code IN ('ops:control', 'ops:platform')
ORDER BY rp.perm_code, rp.role_code;
