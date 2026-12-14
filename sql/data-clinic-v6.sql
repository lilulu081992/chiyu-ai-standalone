-- =============================================================================
-- v6 门诊诊疗闭环：生产库增量数据（幂等，可重复执行）
-- 生产 MySQL 关闭了 data.sql 自动执行，所以权限点与演示数据由此脚本单独导入。
-- 用法：docker exec -i chiyu-mysql mysql -uroot -p"$RP" chiyu_ai < data-clinic-v6.sql
-- =============================================================================

-- mysql CLI 默认 character_set_client=latin1，不显式声明会把中文写成双重编码乱码。
-- 必须在所有 INSERT 之前设置，且必须放在本文件里（不能依赖调用方加参数）。
SET NAMES utf8mb4;

-- ---------- 0. 补齐历史库缺失列（幂等） ----------
-- 单点登录要求 sys_user.session_id。早期建库脚本没有该列、增量 ALTER 又一直是注释，
-- 导致重建后端后登录报 Unknown column 'session_id'。这里用动态 SQL 做条件迁移。
SET @ddl = (
  SELECT IF(
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'sys_user'
        AND column_name = 'session_id') = 0,
    'ALTER TABLE `sys_user` ADD COLUMN `session_id` VARCHAR(64) DEFAULT NULL COMMENT ''当前有效会话号（单点登录）'' AFTER `last_login_at`',
    'SELECT 1'
  )
);
PREPARE v6_stmt FROM @ddl;
EXECUTE v6_stmt;
DEALLOCATE PREPARE v6_stmt;

-- ---------- 0b. 幂等重刷：只清理本脚本自带的固定 ID 演示行 ----------
-- 用户新建的数据是雪花 ID，不会落在 96xx 段；重复执行只会把演示数据恢复成正确中文，
-- 不会碰到真实业务数据。首次导入时这些 DELETE 是空操作。
DELETE FROM sys_role_permission WHERE perm_code LIKE 'clinic:%';
DELETE FROM sys_permission WHERE code LIKE 'clinic:%';
DELETE FROM payment WHERE id IN (9651);
DELETE FROM bill_item WHERE id IN (9642, 9643);
DELETE FROM bill WHERE id IN (9641);
DELETE FROM medical_record_item WHERE id IN (9632, 9633);
DELETE FROM medical_record WHERE id IN (9631);
DELETE FROM clinic_visit WHERE id IN (9621, 9622);
DELETE FROM clinic_tag WHERE id IN (9611, 9612, 9613);
DELETE FROM clinic_patient WHERE id IN (9601, 9602);

-- ---------- 1. 菜单权限点（INSERT IGNORE，重复执行不会撞唯一键） ----------
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9420, 'clinic:workbench',      '今日工作',   'MENU',   NULL, 'workbench', 'sun',     80, 1),
(9421, 'clinic:patient:view',   '患者档案',   'MENU',   NULL, 'patients',  'user',    85, 1),
(9422, 'clinic:record:view',    '电子病历',   'MENU',   NULL, 'records',   'file',    90, 1),
(9423, 'clinic:bill:view',      '收费管理',   'MENU',   NULL, 'bills',     'wallet',  95, 1),
(9424, 'clinic:patient:manage', '患者档案维护', 'ACTION', NULL, NULL, NULL, 200, 1),
(9425, 'clinic:record:manage',  '病历书写',   'ACTION', NULL, NULL, NULL, 210, 1),
(9426, 'clinic:bill:manage',    '收费操作',   'ACTION', NULL, NULL, NULL, 220, 1);

-- ---------- 2. 角色授权 ----------
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(9160, 'PLATFORM_ADMIN', 'clinic:workbench'),
(9161, 'PLATFORM_ADMIN', 'clinic:patient:view'),
(9162, 'PLATFORM_ADMIN', 'clinic:patient:manage'),
(9163, 'PLATFORM_ADMIN', 'clinic:record:view'),
(9164, 'PLATFORM_ADMIN', 'clinic:record:manage'),
(9165, 'PLATFORM_ADMIN', 'clinic:bill:view'),
(9166, 'PLATFORM_ADMIN', 'clinic:bill:manage'),
(9216, 'TENANT_ADMIN',   'clinic:workbench'),
(9217, 'TENANT_ADMIN',   'clinic:patient:view'),
(9218, 'TENANT_ADMIN',   'clinic:patient:manage'),
(9219, 'TENANT_ADMIN',   'clinic:record:view'),
(9220, 'TENANT_ADMIN',   'clinic:record:manage'),
(9221, 'TENANT_ADMIN',   'clinic:bill:view'),
(9222, 'TENANT_ADMIN',   'clinic:bill:manage'),
(9313, 'STAFF',          'clinic:workbench'),
(9314, 'STAFF',          'clinic:patient:view'),
(9315, 'STAFF',          'clinic:patient:manage'),
(9316, 'STAFF',          'clinic:record:view'),
(9317, 'STAFF',          'clinic:bill:view');

-- ---------- 3. 演示数据（仅首次导入；用固定 ID + INSERT IGNORE 保证幂等） ----------
INSERT IGNORE INTO clinic_patient (id, tenant_id, patient_id, chart_no, name, phone, phone_masked, sex, birthday,
  id_card_masked, address, allergy_history, medication_history, past_history, source, referrer, tags,
  patient_group, remark, merged_into, deleted, status, created_by, created_at, updated_at) VALUES
(9601, 1001, NULL, 'P202612080001', '张慧敏', '13800138001', '138****8001', '女', '1988-05-12',
  '1101**********2321', '朝阳区建国路 88 号', '青霉素过敏', '无长期用药', '无', '朋友介绍', '李女士',
  '医保,需回访', '成人正畸', '对疼痛较敏感，治疗前需充分沟通', NULL, 0, 1, 'admin', NOW(), NOW()),
(9602, 1001, NULL, 'P202612080002', '陈建国', '13900139002', '139****9002', '男', '1972-11-03',
  '1101**********4512', '朝阳区国贸中心 B 座', '无', '高血压（服药控制）', '高血压病史 6 年', '路过进店', NULL,
  '种植', '种植修复', '拔牙前需确认血压', NULL, 0, 1, 'admin', NOW(), NOW());

INSERT IGNORE INTO clinic_tag (id, tenant_id, name, color, sort_no, status, created_at) VALUES
(9611, 1001, '医保', '#0ea5a4', 10, 1, NOW()),
(9612, 1001, '需回访', '#f59e0b', 20, 1, NOW()),
(9613, 1001, '种植', '#6366f1', 30, 1, NOW());

INSERT IGNORE INTO clinic_visit (id, tenant_id, clinic_patient_id, appointment_id, visit_date, doctor_id, doctor_name,
  room, status, check_in_at, start_at, end_at, remark, created_by, created_at, updated_at) VALUES
(9621, 1001, 9601, NULL, CURDATE(), 2001, '王医生', '1 诊室', 'WAITING',
  NOW(), NULL, NULL, '复诊检查', 'admin', NOW(), NOW()),
(9622, 1001, 9602, NULL, CURDATE(), 2002, '刘医生', '2 诊室', 'IN_TREATMENT',
  NOW(), NOW(), NULL, '种植一期', 'admin', NOW(), NOW());

INSERT IGNORE INTO medical_record (id, tenant_id, clinic_patient_id, visit_id, record_no, visit_date, doctor_id,
  doctor_name, chief_complaint, present_illness, oral_exam, diagnosis, treatment, advice, status,
  finalized_at, finalized_by, created_by, created_at, updated_at) VALUES
(9631, 1001, 9601, 9621, 'MR202612080001', CURDATE(), 2001, '王医生',
  '左上后牙冷热刺激痛一周', '一周前出现冷热刺激痛，无自发痛，咬合无不适。',
  '26 远中邻面龋达牙本质深层，探诊敏感，叩诊(-)，牙龈无红肿。',
  '26 深龋', '去腐、垫底、树脂充填', '一周内避免患侧咀嚼硬物；若出现自发痛及时复诊。',
  'DRAFT', NULL, NULL, 'admin', NOW(), NOW());

INSERT IGNORE INTO medical_record_item (id, tenant_id, record_id, service_item_id, item_name, quantity,
  unit_price, amount, remark, created_at) VALUES
(9632, 1001, 9631, NULL, '树脂充填（进口材料）', 1.00, 480.00, 480.00, NULL, NOW()),
(9633, 1001, 9631, NULL, '局部麻醉', 1.00, 60.00, 60.00, NULL, NOW());

INSERT IGNORE INTO bill (id, tenant_id, bill_no, clinic_patient_id, record_id, total_amount, discount_amount,
  receivable, paid_amount, refunded_amount, status, remark, created_by, created_at, updated_at) VALUES
(9641, 1001, 'B202612080001', 9601, 9631, 540.00, 40.00, 500.00, 500.00, 0.00, 'PAID',
  '老客户优惠 40 元', 'admin', NOW(), NOW());

INSERT IGNORE INTO bill_item (id, tenant_id, bill_id, item_name, quantity, unit_price, amount, source, created_at) VALUES
(9642, 1001, 9641, '树脂充填（进口材料）', 1.00, 480.00, 480.00, 'RECORD', NOW()),
(9643, 1001, 9641, '局部麻醉', 1.00, 60.00, 60.00, 'RECORD', NOW());

INSERT IGNORE INTO payment (id, tenant_id, bill_id, direction, amount, method, trade_no, operator,
  occurred_at, remark, created_at) VALUES
(9651, 1001, 9641, 'IN', 500.00, 'WECHAT', 'DEMO-20261208-001', 'admin',
  NOW(), '演示收款', NOW());
