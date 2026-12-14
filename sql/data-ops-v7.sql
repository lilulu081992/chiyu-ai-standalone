-- =============================================================================
-- v7 门诊运营增强：生产库增量数据（幂等，可重复执行）
-- 前提：先执行 schema-mysql.sql 中 v7 建表段（doctor_shift / appointment_log /
--       follow_up_rule / follow_up_task / patient_account / account_txn /
--       inventory_item / inventory_batch / inventory_txn）。
-- 用法：docker exec -i chiyu-mysql mysql -uroot -p"$RP" chiyu_ai < data-ops-v7.sql
-- =============================================================================

-- mysql CLI 默认 latin1，不显式声明中文会双重编码乱码
SET NAMES utf8mb4;

-- ---------- 1. 菜单与权限点 ----------
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9430, 'ops:schedule:view',    '预约排班',   'MENU',   NULL, 'schedule',  'calendar', 96, 1),
(9431, 'ops:followup:view',    '回访随访',   'MENU',   NULL, 'followups', 'phone',    97, 1),
(9432, 'ops:finance:view',     '对账报表',   'MENU',   NULL, 'finance',   'chart',    98, 1),
(9433, 'ops:inventory:view',   '库房耗材',   'MENU',   NULL, 'inventory', 'box',      99, 1),
(9434, 'ops:schedule:manage',  '排班与改约', 'ACTION', NULL, NULL, NULL, 230, 1),
(9435, 'ops:followup:manage',  '回访维护',   'ACTION', NULL, NULL, NULL, 240, 1),
(9436, 'ops:finance:manage',   '预交款操作', 'ACTION', NULL, NULL, NULL, 250, 1),
(9437, 'ops:inventory:manage', '库房操作',   'ACTION', NULL, NULL, NULL, 260, 1);

-- ---------- 2. 角色授权 ----------
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(9170, 'PLATFORM_ADMIN', 'ops:schedule:view'),
(9171, 'PLATFORM_ADMIN', 'ops:schedule:manage'),
(9172, 'PLATFORM_ADMIN', 'ops:followup:view'),
(9173, 'PLATFORM_ADMIN', 'ops:followup:manage'),
(9174, 'PLATFORM_ADMIN', 'ops:finance:view'),
(9175, 'PLATFORM_ADMIN', 'ops:finance:manage'),
(9176, 'PLATFORM_ADMIN', 'ops:inventory:view'),
(9177, 'PLATFORM_ADMIN', 'ops:inventory:manage'),
(9223, 'TENANT_ADMIN',   'ops:schedule:view'),
(9224, 'TENANT_ADMIN',   'ops:schedule:manage'),
(9225, 'TENANT_ADMIN',   'ops:followup:view'),
(9226, 'TENANT_ADMIN',   'ops:followup:manage'),
(9227, 'TENANT_ADMIN',   'ops:finance:view'),
(9228, 'TENANT_ADMIN',   'ops:finance:manage'),
(9229, 'TENANT_ADMIN',   'ops:inventory:view'),
(9230, 'TENANT_ADMIN',   'ops:inventory:manage'),
(9318, 'STAFF',          'ops:schedule:view'),
(9319, 'STAFF',          'ops:followup:view'),
(9320, 'STAFF',          'ops:finance:view'),
(9321, 'STAFF',          'ops:inventory:view');

-- ---------- 3. 演示数据（固定 ID + INSERT IGNORE，重刷不会碰真实数据） ----------
-- 医生 3001/3002/3003 来自 data-demo.sql；日期用相对日期，永不过期。
INSERT IGNORE INTO doctor_shift (id, tenant_id, doctor_id, doctor_name, shift_date,
  start_time, end_time, slot_minutes, status, reason, created_by, created_at, updated_at) VALUES
(9701, 1001, 3001, '李主任', CURDATE() + INTERVAL 1 DAY, '09:00', '12:00', 30, 'NORMAL', NULL, 'admin', NOW(), NOW()),
(9702, 1001, 3001, '李主任', CURDATE() + INTERVAL 1 DAY, '14:00', '17:00', 30, 'NORMAL', NULL, 'admin', NOW(), NOW()),
(9703, 1001, 3002, '陈医生', CURDATE() + INTERVAL 1 DAY, '09:30', '12:00', 30, 'NORMAL', NULL, 'admin', NOW(), NOW()),
(9704, 1001, 3002, '陈医生', CURDATE() + INTERVAL 1 DAY, '14:00', '16:30', 30, 'NORMAL', NULL, 'admin', NOW(), NOW());

INSERT IGNORE INTO follow_up_rule (id, tenant_id, project_keyword, offset_days, channel, template, status, created_at) VALUES
(9711, 1001, '种植', 7, 'AI_CALL', '种植术后一周回访：确认创口愈合与疼痛情况，提醒复诊时间。', 1, NOW()),
(9712, 1001, '树脂充填', 3, 'PHONE', '充填后三天回访：确认无冷热敏感，提醒避免咬硬物。', 1, NOW());

INSERT IGNORE INTO inventory_item (id, tenant_id, sku, name, category, spec, unit, safety_stock, status, created_at, updated_at) VALUES
(9721, 1001, 'MAT-COMP-001', '进口树脂充填材料', '充填', 'A2 色/支', '支', 5.00, 1, NOW(), NOW()),
(9722, 1001, 'MAT-GLOVE-M', '一次性手套', '耗材', 'M 号/盒', '盒', 10.00, 1, NOW(), NOW());

INSERT IGNORE INTO inventory_batch (id, tenant_id, item_id, batch_no, quantity, unit_cost, expiry_date, created_at) VALUES
(9731, 1001, 9721, 'RES-20261101', 12.00, 180.00, CURDATE() + INTERVAL 180 DAY, NOW()),
(9732, 1001, 9722, 'GLV-20261015', 8.00, 35.00, CURDATE() + INTERVAL 20 DAY, NOW());

-- 手套 8 盒 < 安全库存 10，且 20 天内到期：首页预警会亮，方便演示。
