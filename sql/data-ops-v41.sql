-- =============================================================================
-- v41 权限种子：椅位管理 / 排班模板 / 牙周指标
-- =============================================================================
-- 三个权限点都是「既有菜单内的动作」，不新增 MENU 项：
--   · 椅位、排班模板在「预约排班」页内
--   · 牙周指标在「口腔检查」页内
-- 这样无需改动前端路由，也不会多出空菜单入口。
--
-- 执行：mysql -u<user> -p<pwd> <db> < sql/data-ops-v41.sql
-- 幂等：INSERT ... ON DUPLICATE KEY UPDATE name=VALUES(name)，可重复执行。
-- 授权口径与 v40 保持一致：STAFF 本来就有 ops:schedule:manage 与
-- clinic:oralexam:manage，因此这三个动作同样授予 STAFF（小门店前台兼排班）。
-- =============================================================================

SET NAMES utf8mb4;

INSERT INTO `sys_permission` (`id`, `code`, `name`, `type`, `parent_code`, `path`, `icon`, `sort`, `status`) VALUES
  (9485, 'ops:schedule:chair',    '椅位管理',     'ACTION', NULL, NULL, NULL, 231, 1),
  (9486, 'ops:schedule:template', '排班模板',     'ACTION', NULL, NULL, NULL, 232, 1),
  (9487, 'clinic:oralexam:perio', '牙周指标录入', 'ACTION', NULL, NULL, NULL, 233, 1)
ON DUPLICATE KEY UPDATE `name` = VALUES(`name`), `type` = VALUES(`type`), `status` = VALUES(`status`);

INSERT INTO `sys_role_permission` (`id`, `role_code`, `perm_code`) VALUES
  (9408, 'PLATFORM_ADMIN', 'ops:schedule:chair'),
  (9409, 'PLATFORM_ADMIN', 'ops:schedule:template'),
  (9410, 'PLATFORM_ADMIN', 'clinic:oralexam:perio'),
  (9411, 'TENANT_ADMIN',   'ops:schedule:chair'),
  (9412, 'TENANT_ADMIN',   'ops:schedule:template'),
  (9413, 'TENANT_ADMIN',   'clinic:oralexam:perio'),
  (9414, 'STAFF',          'ops:schedule:chair'),
  (9415, 'STAFF',          'ops:schedule:template'),
  (9416, 'STAFF',          'clinic:oralexam:perio')
ON DUPLICATE KEY UPDATE `role_code` = VALUES(`role_code`), `perm_code` = VALUES(`perm_code`);
