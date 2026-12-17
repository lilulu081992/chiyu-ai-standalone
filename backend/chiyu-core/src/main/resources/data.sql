-- 演示数据。仅用于本地 H2 与首次 MySQL 初始化。
-- 内容为虚构，不代表任何真实机构。
--
-- 演示账号（密码仅用于本地演示，上线前必须改）：
--   admin        / Admin@123   平台管理员，可管理全部商户
--   13900001111  / Store@123   商户管理员，管国贸店 + 望京店
--   staff01      / Staff@123   门店员工，只能看国贸店的来电与预约
-- 密码为 PBKDF2-HMAC-SHA256（120000 轮），格式 pbkdf2$sha256$轮数$盐$摘要

-- 初始化前先清空：保证脚本可重复执行。
-- 多个测试上下文会共用同一个 H2 内存库，若不清空，第二次执行必然撞主键。
-- 生产 MySQL 通过 application-mysql.yml 的 spring.sql.init.mode=never 关闭本脚本，
-- 数据由 DBA 或迁移工具维护，不会跑到这里。
-- v19 治疗计划：先清子表再清主表，避免多个测试上下文共用 H2 时撞固定 ID
DELETE FROM share_reward;
DELETE FROM share_link;
DELETE FROM treatment_plan_item;
DELETE FROM treatment_plan_payment;
DELETE FROM treatment_plan_stage;
DELETE FROM treatment_plan;
DELETE FROM kb_article;
DELETE FROM audit_log;
DELETE FROM feedback;
DELETE FROM sys_permission;
DELETE FROM fallback_event;
DELETE FROM usage_record;
DELETE FROM appointment;
DELETE FROM patient;
DELETE FROM points_txn;
DELETE FROM patient_points;
DELETE FROM marketing_claim;
DELETE FROM marketing_campaign;
-- v6 门诊诊疗闭环（无外键，顺序无要求）
DELETE FROM payment;
DELETE FROM bill_item;
DELETE FROM bill;
DELETE FROM medical_record_item;
DELETE FROM medical_record;
DELETE FROM clinic_visit;
DELETE FROM clinic_tag;
DELETE FROM clinic_patient;
DELETE FROM call_slot;
DELETE FROM call_turn;
DELETE FROM call_session;
DELETE FROM sys_user_tenant;
DELETE FROM sys_user;
DELETE FROM sys_role_permission;
DELETE FROM sys_role;
DELETE FROM doctor;
DELETE FROM service_item;
DELETE FROM merchant_module;
DELETE FROM ai_usage_ledger;
DELETE FROM ai_usage_monthly;
DELETE FROM subscription_invoice;
DELETE FROM tenant_module;
DELETE FROM tenant_subscription;
DELETE FROM tenant;
DELETE FROM merchant;

-- 商户：一个合同主体，底下挂多家门店
INSERT INTO merchant (id, code, name, contact_name, contact_phone, status, service_start, service_end,
                      store_quota, plan_code, remark, created_at) VALUES
(7001, 'MY-0001', '齿语口腔连锁', '王总', '13900001111', 1, '2026-01-01', '2027-06-30', 8, 'PRO',
 '演示商户：含国贸店、望京店两家门店，服务期至 2027-06-30', '2026-01-01 10:00:00'),
(7002, 'MY-0002', '康乐齿科', '张院长', '13900005555', 1, '2026-03-01', '2026-12-31', 2, 'PRO',
 '演示商户：单店客户，服务期即将到期，用于演示续费提醒', '2026-03-01 09:00:00');

INSERT INTO tenant (id, merchant_id, name, status, contact_name, contact_phone, public_phone, transfer_number,
                    transfer_enabled, business_hours, address, parking, monthly_fee) VALUES
(1001, 7001, '齿语口腔（国贸店）', 1, '王店长', '13900001111', '010-88880001', '400-100-0001',
 1, '每天 09:00–18:00，节假日 10:00–16:00', '建国门外大街一号 A 座 2 层，地铁 1 号线国贸站 C 口步行 3 分钟',
 '楼下地库 B2，就诊可领 2 小时免费停车券', 3000.00),
(1002, 7001, '齿语口腔（望京店）', 1, '李店长', '13900002222', '010-88880002', '400-100-0002',
 1, '每天 09:30–19:00，周日休息', '望京街 10 号院 3 号楼 1 层，地铁 14 号线望京站 A 口',
 '商场地下停车场，消费满 200 免 3 小时', 2000.00),
(1003, 7002, '康乐齿科（三里屯店）', 1, '孙店长', '13900003333', '010-88880003', '400-100-0003',
 0, '每天 09:00–17:30', '三里屯路 19 号院 5 号楼底商', '路边停车位，工作日较紧张', 1800.00);

-- 门店订阅：计费单位是门店。演示门店统一开通「增长 + AI 电话」600 元/店/月
INSERT INTO tenant_subscription (id, tenant_id, sku_code, monthly_fee, ai_minutes_included,
                                 ai_overage_price, ai_minutes_cap, outbound_minutes_cap,
                                 service_start, service_end, status, auto_renew, created_at, updated_at) VALUES
(13001, 1001, 'GROWTH_AI', 600.00, 500, 0.35, 1000, 300, '2026-01-01', '2027-06-30', 1, 1, '2026-01-01 10:00:00', '2026-01-01 10:00:00'),
(13002, 1002, 'GROWTH_AI', 600.00, 500, 0.35, 1000, 300, '2026-01-01', '2027-06-30', 1, 1, '2026-01-01 10:00:00', '2026-01-01 10:00:00'),
(13003, 1003, 'GROWTH_AI', 600.00, 500, 0.35, 1000, 300, '2026-03-01', '2026-12-31', 1, 1, '2026-03-01 09:00:00', '2026-03-01 09:00:00');

-- 门店模块：GROWTH_AI 含全部模块
INSERT INTO tenant_module (id, tenant_id, module_code, status, updated_at) VALUES
(14001, 1001, 'base', 1, '2026-01-01 10:00:00'),
(14002, 1001, 'kb', 1, '2026-01-01 10:00:00'),
(14003, 1001, 'clinic', 1, '2026-01-01 10:00:00'),
(14004, 1001, 'miniapp', 1, '2026-01-01 10:00:00'),
(14005, 1001, 'marketing', 1, '2026-01-01 10:00:00'),
(14006, 1001, 'ai_inbound', 1, '2026-01-01 10:00:00'),
(14007, 1001, 'ai_outbound', 1, '2026-01-01 10:00:00'),
(14008, 1002, 'base', 1, '2026-01-01 10:00:00'),
(14009, 1002, 'kb', 1, '2026-01-01 10:00:00'),
(14010, 1002, 'clinic', 1, '2026-01-01 10:00:00'),
(14011, 1002, 'miniapp', 1, '2026-01-01 10:00:00'),
(14012, 1002, 'marketing', 1, '2026-01-01 10:00:00'),
(14013, 1002, 'ai_inbound', 1, '2026-01-01 10:00:00'),
(14014, 1002, 'ai_outbound', 1, '2026-01-01 10:00:00'),
(14015, 1003, 'base', 1, '2026-03-01 09:00:00'),
(14016, 1003, 'kb', 1, '2026-03-01 09:00:00'),
(14017, 1003, 'clinic', 1, '2026-03-01 09:00:00'),
(14018, 1003, 'miniapp', 1, '2026-03-01 09:00:00'),
(14019, 1003, 'marketing', 1, '2026-03-01 09:00:00'),
(14020, 1003, 'ai_inbound', 1, '2026-03-01 09:00:00'),
(14021, 1003, 'ai_outbound', 1, '2026-03-01 09:00:00');

-- 营销活动：到店礼（代金券）与分享有礼（积分），两端都支持
INSERT INTO marketing_campaign (id, tenant_id, code, title, subtitle, description,
                                reward_type, reward_name, reward_value, reward_threshold,
                                min_spend, valid_days, total_stock, claimed_count, start_at, end_at, status, created_at) VALUES
(6001, 1001, 'NEW-STORE-2026', '新客到店礼', '到店即领 50 元代金券',
 '完成资料登记即可领取 50 元通用代金券，到店消费满 200 元直接抵扣。',
 'COUPON', '50 元代金券', 50, '满 200 元可用，领取后 30 天内有效',
 200.00, 30, 500, 128, '2020-01-01 00:00:00', '2099-12-31 23:59:59', 1, '2026-01-01 10:00:00'),
(6002, 1001, 'SHARE-POINTS-2026', '分享有礼', '邀请好友，双方各得 100 积分',
 '把活动分享给好友，好友领取后你也能获得积分，积分可兑换洁牙券。',
 'POINTS', '100 积分', 100, '积分可在门店兑换洁牙券或抵扣项目',
 0.00, 30, 1000, 356, '2020-01-01 00:00:00', '2099-12-31 23:59:59', 1, '2026-01-02 10:00:00');

INSERT INTO service_item (id, tenant_id, code, name, category, alias, price_min, price_max, price_unit, status) VALUES
(2001, 1001, 'IMP-KR', '韩国进口种植牙', '种植', '种牙,种植,种植牙,缺牙', 6800.00, 9800.00, '颗', 1),
(2002, 1001, 'IMP-SE', '瑞典诺贝尔种植牙', '种植', '诺贝尔,高端种植,瑞典种植', 12800.00, 16800.00, '颗', 1),
(2003, 1001, 'ORT-INV', '隐形正畸初诊', '正畸', '正畸,整牙,矫正,牙套,隐形牙套', 1200.00, 1500.00, '次', 1),
(2004, 1001, 'CLE-US', '超声波洁牙', '牙周', '洗牙,洁牙,超声波', 298.00, 398.00, '次', 1),
(2005, 1001, 'PED-FL', '儿童涂氟', '儿童', '涂氟,小孩,儿童', 180.00, 260.00, '次', 1),
(2101, 1002, 'IMP-KR', '韩国进口种植牙', '种植', '种牙,种植,种植牙', 7200.00, 10200.00, '颗', 1),
(2102, 1002, 'CLE-US', '超声波洁牙', '牙周', '洗牙,洁牙', 318.00, 428.00, '次', 1),
(2201, 1003, 'IMP-KR', '韩国进口种植牙', '种植', '种牙,种植,种植牙', 6500.00, 9000.00, '颗', 1),
(2202, 1003, 'CLE-US', '超声波洁牙', '牙周', '洗牙,洁牙', 268.00, 368.00, '次', 1);

INSERT INTO doctor (id, tenant_id, code, name, title, specialty, schedule_days, schedule_slots, his_doctor_id, status) VALUES
(3001, 1001, 'D001', '李主任', '主任医师', '种植修复', '1,2,3,4,5',
 '09:00,10:00,11:00,14:00,15:00,16:00', 'HIS-DOC-LI', 1),
(3002, 1001, 'D002', '陈医生', '主治医师', '牙周治疗', '1,3,5,6',
 '09:00,10:00,14:00,15:00,16:00', 'HIS-DOC-CHEN', 1),
(3003, 1001, 'D003', '周医生', '副主任医师', '隐形正畸', '2,4,6',
 '10:00,11:00,14:00,15:00', 'HIS-DOC-ZHOU', 1),
(3004, 1001, 'D004', '吴医生', '主治医师', '儿童口腔', '1,2,3,4,5,6',
 '09:00,10:00,11:00,14:00,15:00', 'HIS-DOC-WU', 1),
(3101, 1002, 'D001', '赵医生', '主治医师', '综合治疗', '1,2,3,4,5,6',
 '09:30,10:30,14:00,15:00,16:00', 'HIS-DOC-ZHAO', 1),
(3201, 1003, 'D001', '钱医生', '主治医师', '综合治疗', '1,2,3,4,5',
 '09:00,10:00,14:00,15:00,16:00', 'HIS-DOC-QIAN', 1);

-- ==================== 账号与权限 ====================
INSERT INTO sys_role (id, code, name, scope) VALUES
(9001, 'PLATFORM_ADMIN', '平台管理员', 'PLATFORM'),
(9002, 'TENANT_ADMIN', '商户管理员', 'TENANT'),
(9003, 'STAFF', '门店员工', 'TENANT');

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9101, 'PLATFORM_ADMIN', 'merchant:view'),
(9102, 'PLATFORM_ADMIN', 'merchant:manage'),
(9103, 'PLATFORM_ADMIN', 'store:view'),
(9104, 'PLATFORM_ADMIN', 'store:manage'),
(9105, 'PLATFORM_ADMIN', 'account:view'),
(9106, 'PLATFORM_ADMIN', 'account:manage'),
(9107, 'PLATFORM_ADMIN', 'call:view'),
(9108, 'PLATFORM_ADMIN', 'report:view'),
(9109, 'PLATFORM_ADMIN', 'usage:view'),
(9110, 'PLATFORM_ADMIN', 'ops:control'),
(9201, 'TENANT_ADMIN', 'store:view'),
(9202, 'TENANT_ADMIN', 'account:view'),
(9203, 'TENANT_ADMIN', 'account:manage'),
(9204, 'TENANT_ADMIN', 'call:view'),
(9205, 'TENANT_ADMIN', 'report:view'),
(9206, 'TENANT_ADMIN', 'usage:view'),
(9207, 'TENANT_ADMIN', 'ops:control'),
(9301, 'STAFF', 'call:view'),
(9302, 'STAFF', 'report:view');

INSERT INTO sys_user (id, username, password_hash, display_name, phone, user_type, status,
                      must_change_password, fail_count, created_at) VALUES
(8001, 'admin', 'pbkdf2$sha256$120000$rgYPJhkeGVO9TsiI4o+ftg==$brAmCtziskIos+gW/sTlWWzLAWDWb+bURFCZVlTVyJY=',
 '平台运营', '13900000000', 'PLATFORM', 1, 0, 0, '2026-01-01 10:00:00'),
(8002, '13900001111', 'pbkdf2$sha256$120000$qRR1y+Er2AG7MIfHZg09Dw==$JZFpoQHtg4BJKpxrqsRGJ6ut4dZB8xE5tSlusFrgLBg=',
 '王店长（商户管理员）', '13900001111', 'MERCHANT', 1, 0, 0, '2026-01-01 10:00:00'),
(8003, 'staff01', 'pbkdf2$sha256$120000$SEUcfEzkvfpPs0Nnh+MuMg==$V74hQIUt8XHe6LYRbGmnBbkUJCYEWPTHWPDI4WgJbtM=',
 '前台小张', '13900001234', 'MERCHANT', 1, 0, 0, '2026-01-02 09:00:00');

INSERT INTO sys_user_tenant (id, user_id, tenant_id, role_code, status, created_at) VALUES
(8101, 8002, 1001, 'TENANT_ADMIN', 1, '2026-01-01 10:00:00'),
(8102, 8002, 1002, 'TENANT_ADMIN', 1, '2026-01-01 10:00:00'),
(8103, 8003, 1001, 'STAFF', 1, '2026-01-02 09:00:00');

-- ==================== v4：菜单权限点 ====================
-- code 同时用于前端菜单渲染与后端 @RequiresPerm 鉴权，一套编码两处用
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9401, 'merchant:view',      '商户管理',   'MENU',   NULL, 'merchants', 'building',  10, 1),
(9402, 'store:view',         '门店概览',   'MENU',   NULL, 'overview',  'grid',      20, 1),
(9403, 'call:view',          '通话记录',   'MENU',   NULL, 'calls',     'phone',     25, 1),
(9409, 'tutorial:view',      '上手教程',   'MENU',   NULL, 'tutorial',  'help',      15, 1),
(9404, 'account:view',       '账号管理',   'MENU',   NULL, 'accounts',  'users',     30, 1),
(9405, 'kb:view',            '知识库',     'MENU',   NULL, 'kb',        'book',      40, 1),
(9406, 'role:view',          '角色权限',   'MENU',   NULL, 'roles',     'shield',    50, 1),
(9407, 'menu:view',          '菜单管理',   'MENU',   NULL, 'menus',     'list',      60, 1),
(9408, 'audit:view',         '操作日志',   'MENU',   NULL, 'audit',     'file',      70, 1),
(9411, 'merchant:manage',    '开通/续费商户', 'ACTION', NULL, NULL, NULL, 110, 1),
(9412, 'store:manage',       '加开门店',   'ACTION', NULL, NULL, NULL, 120, 1),
(9413, 'account:manage',     '账号维护',   'ACTION', NULL, NULL, NULL, 130, 1),
(9414, 'kb:manage',          '知识库编辑', 'ACTION', NULL, NULL, NULL, 140, 1),
(9415, 'role:manage',        '角色授权',   'ACTION', NULL, NULL, NULL, 150, 1),
(9416, 'menu:manage',        '菜单维护',   'ACTION', NULL, NULL, NULL, 160, 1),
(9417, 'report:view',        '日报',       'ACTION', NULL, NULL, NULL, 170, 1),
(9418, 'usage:view',         '用量账单',   'ACTION', NULL, NULL, NULL, 180, 1),
(9419, 'ops:control',        '呼叫转移控制', 'ACTION', NULL, NULL, NULL, 190, 1),
-- v6 门诊诊疗闭环：4 个菜单 + 3 类维护动作
(9420, 'clinic:workbench',      '今日工作',   'MENU',   NULL, 'workbench', 'sun',     80, 1),
(9421, 'clinic:patient:view',   '患者档案',   'MENU',   NULL, 'patients',  'user',    85, 1),
(9422, 'clinic:record:view',    '电子病历',   'MENU',   NULL, 'records',   'file',    90, 1),
(9423, 'clinic:bill:view',      '收费管理',   'MENU',   NULL, 'bills',     'wallet',  95, 1),
(9424, 'clinic:patient:manage', '患者档案维护', 'ACTION', NULL, NULL, NULL, 200, 1),
(9425, 'clinic:record:manage',  '病历书写',   'ACTION', NULL, NULL, NULL, 210, 1),
(9426, 'clinic:bill:manage',    '收费操作',   'ACTION', NULL, NULL, NULL, 220, 1);

-- v7 门诊运营增强：4 个菜单 + 4 个维护动作
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9430, 'ops:schedule:view',   '预约排班', 'MENU',   NULL, 'schedule',  'calendar', 96, 1),
(9431, 'ops:followup:view',   '回访随访', 'MENU',   NULL, 'followups', 'phone',    97, 1),
(9432, 'ops:finance:view',    '对账报表', 'MENU',   NULL, 'finance',   'chart',    98, 1),
(9433, 'ops:inventory:view',  '库房耗材', 'MENU',   NULL, 'inventory', 'box',      99, 1),
(9434, 'ops:schedule:manage', '排班与改约', 'ACTION', NULL, NULL, NULL, 230, 1),
(9435, 'ops:followup:manage', '回访维护', 'ACTION', NULL, NULL, NULL, 240, 1),
(9436, 'ops:finance:manage',  '预交款操作', 'ACTION', NULL, NULL, NULL, 250, 1),
(9437, 'ops:inventory:manage', '库房操作', 'ACTION', NULL, NULL, NULL, 260, 1);

-- 新权限点授予角色：平台管理员全量；商户管理员可管知识库与看日志；员工只读知识库
INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9151, 'PLATFORM_ADMIN', 'kb:view'),
(9152, 'PLATFORM_ADMIN', 'kb:manage'),
(9153, 'PLATFORM_ADMIN', 'role:view'),
(9154, 'PLATFORM_ADMIN', 'role:manage'),
(9155, 'PLATFORM_ADMIN', 'menu:view'),
(9156, 'PLATFORM_ADMIN', 'menu:manage'),
(9157, 'PLATFORM_ADMIN', 'audit:view'),
(9211, 'TENANT_ADMIN',   'kb:view'),
(9212, 'TENANT_ADMIN',   'kb:manage'),
(9213, 'TENANT_ADMIN',   'role:view'),
(9214, 'TENANT_ADMIN',   'audit:view'),
(9158, 'PLATFORM_ADMIN', 'tutorial:view'),
(9215, 'TENANT_ADMIN',   'tutorial:view'),
(9311, 'STAFF',          'kb:view'),
(9312, 'STAFF',          'tutorial:view');

-- v6 门诊模块授权：平台/商户管理员可写；员工只读，但可登记到诊与推进候诊状态
INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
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

-- v7 授权：平台与门店管理员全量；员工只读四个菜单，不能动排班/资金/库存
INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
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

-- ==================== v8：使用反馈 ====================
-- 商户提交并查看本店反馈；平台运营跨门店查看并回复
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9440, 'feedback:view',    '使用反馈',   'MENU',   NULL, 'feedback', 'message', 65, 1),
(9441, 'feedback:submit',  '提交反馈',   'ACTION', NULL, NULL, NULL, 270, 1),
(9442, 'feedback:manage',  '回复反馈',   'ACTION', NULL, NULL, NULL, 280, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9330, 'PLATFORM_ADMIN', 'feedback:view'),
(9331, 'PLATFORM_ADMIN', 'feedback:manage'),
(9332, 'TENANT_ADMIN',   'feedback:view'),
(9333, 'TENANT_ADMIN',   'feedback:submit'),
(9334, 'STAFF',          'feedback:view'),
(9335, 'STAFF',          'feedback:submit');

-- ==================== v9：门店管理（平台跨商户维护） ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9443, 'store:admin', '门店管理', 'MENU', NULL, 'stores', 'grid', 12, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9336, 'PLATFORM_ADMIN', 'store:admin');

-- ==================== v10：营销活动（租户给患者小程序发代金券/积分） ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9444, 'marketing:view',   '营销活动', 'MENU',   NULL, 'marketing', 'gift', 44, 1),
(9445, 'marketing:manage', '活动维护', 'ACTION', NULL, NULL, NULL, 290, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9337, 'TENANT_ADMIN', 'marketing:view'),
(9338, 'TENANT_ADMIN', 'marketing:manage'),
(9339, 'STAFF',        'marketing:view');

-- ==================== v11：平台级运维权限点 ====================
-- recover / simulate-trip / transfer/reconcile / health 遍历全部门店，
-- 与"本门店转移开关"的 ops:control 必须分开授权，否则店长能关掉全平台电话
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9446, 'ops:platform', '平台级运维', 'ACTION', NULL, NULL, NULL, 200, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9340, 'PLATFORM_ADMIN', 'ops:platform');

-- ==================== v12：患者小程序设置 ====================
-- 增长包才下发；关闭后患者端入口展示未开通与门店电话
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9447, 'miniapp:view',   '小程序设置', 'MENU',   NULL, 'miniapp',  'mobile', 45, 1),
(9448, 'miniapp:manage', '小程序配置', 'ACTION', NULL, NULL, NULL, 295, 1),
-- AI 用量：平台专属菜单。path 必须与前端 data-page 一致，否则菜单永远不显示
(9449, 'aiusage:view',   'AI 用量',   'MENU',   NULL, 'aiUsage',  'chart',  13, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9341, 'PLATFORM_ADMIN', 'miniapp:view'),
(9342, 'PLATFORM_ADMIN', 'miniapp:manage'),
(9343, 'TENANT_ADMIN',   'miniapp:view'),
(9344, 'TENANT_ADMIN',   'miniapp:manage'),
(9345, 'STAFF',          'miniapp:view'),
-- AI 用量是跨门店的平台视角，只给平台管理员
(9346, 'PLATFORM_ADMIN', 'aiusage:view');

-- v15：门店员工也要能看「门店概览」（今日日报 + 只读用量），否则日报入口不可达
INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9347, 'STAFF', 'store:view'),
(9348, 'STAFF', 'usage:view');

-- ==================== v4：本地知识库示例 ====================
-- 演示数据。真实交付时由运营在后台按门店实际话术录入。
INSERT INTO kb_article (id, tenant_id, category, question, answer, keywords, priority, status, hit_count, source, created_by, created_at, updated_at) VALUES
(9501, 1001, '医保', '可以用医保卡吗',
 '我们支持北京市医保，种植牙、正畸属于自费项目，补牙、拔牙、根管治疗可以使用医保。到院请携带医保卡和身份证，前台可以帮您查询个人账户余额。',
 '医保,医保卡,社保,能不能刷医保,报销,医保能报吗', 50, 1, 0, 'CONSOLE', 'admin', '2026-12-08 09:00:00', '2026-12-08 09:00:00'),
(9502, 1001, '就诊须知', '拔牙后多久可以吃东西',
 '拔牙后两小时内不要进食。当天建议吃温凉的软食，比如粥、面条、蒸蛋，避免用拔牙那一侧咀嚼，也不要用力漱口或吸管喝水，以免影响血凝块。如果出现持续大量出血或发烧，请及时联系我们。',
 '拔牙,拔完牙,多久能吃东西,能不能吃饭,拔牙后', 40, 1, 0, 'CONSOLE', 'admin', '2026-12-08 09:00:00', '2026-12-08 09:00:00'),
(9503, 1001, '儿童', '小孩几岁开始矫正牙齿',
 '一般建议 7 岁左右做第一次正畸检查，此时恒牙开始萌出，能看出咬合发育趋势。但真正戴牙套通常在 10–14 岁换牙完成后。早期检查的意义是判断需不需要干预，避免错过颌骨发育的窗口期。',
 '小孩矫正,儿童正畸,几岁矫正,孩子牙不齐,早期矫正', 40, 1, 0, 'CONSOLE', 'admin', '2026-12-08 09:00:00', '2026-12-08 09:00:00'),
(9504, 1001, '术后护理', '洗牙后牙齿敏感正常吗',
 '洗牙后一到两周内有轻微酸软是正常的，尤其是原本牙结石较多的情况。建议这段时间用抗敏感牙膏，避免过冷过热的食物。如果敏感持续超过两周或伴随明显疼痛，请回来复查。',
 '洗牙,洁牙,牙齿敏感,洗完牙酸,洗牙后', 30, 1, 0, 'CONSOLE', 'admin', '2026-12-08 09:00:00', '2026-12-08 09:00:00'),
(9505, 1001, '就诊须知', '第一次来需要带什么',
 '首次到院请带身份证，有医保卡的也带上。如果有既往的牙片、CT 或在外院的治疗记录，一并带来可以避免重复检查。建议提前 10 分钟到前台登记。',
 '第一次来,要带什么,需要带什么,初诊,首次就诊', 30, 1, 0, 'CONSOLE', 'admin', '2026-12-08 09:00:00', '2026-12-08 09:00:00'),
(9506, 1002, '医保', '可以用医保卡吗',
 '望京店支持北京市医保，补牙、拔牙、根管治疗可用医保，种植和正畸为自费项目。',
 '医保,医保卡,社保,报销', 50, 1, 0, 'CONSOLE', 'admin', '2026-12-08 09:00:00', '2026-12-08 09:00:00');

-- ==================== v6：门诊诊疗演示数据（虚构） ====================
-- 演示小程序患者与门店积分，便于在患者档案里直接体验关联、积分抵扣与发券
INSERT INTO patient (id, open_id, phone_masked, phone, nickname, avatar_url, status, last_login_at, created_at, updated_at) VALUES
(8801, 'wx-demo-zhang', '138****8001', '13800138001', '张小敏', NULL, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO patient_points (id, tenant_id, patient_id, balance, updated_at) VALUES
(8901, 1001, 8801, 1200, CURRENT_TIMESTAMP);

INSERT INTO points_txn (id, tenant_id, patient_id, type, amount, balance_after, bill_id, operator, idempotency_key, remark, created_at) VALUES
(8902, 1001, 8801, 'GRANT', 1200, 1200, NULL, 'admin', 'DEMO:POINTS:8801', '演示初始积分', CURRENT_TIMESTAMP);

INSERT INTO clinic_patient (id, tenant_id, patient_id, chart_no, name, phone, phone_masked, sex, birthday,
  id_card_masked, address, allergy_history, medication_history, past_history, source, referrer, tags,
  patient_group, remark, merged_into, deleted, status, created_by, created_at, updated_at) VALUES
(9601, 1001, 8801, 'P202612080001', '张慧敏', '13800138001', '138****8001', '女', '1988-05-12',
  '1101**********2321', '朝阳区建国路 88 号', '青霉素过敏', '无长期用药', '无', '朋友介绍', '李女士',
  '医保,需回访', '成人正畸', '对疼痛较敏感，治疗前需充分沟通', NULL, 0, 1, 'admin', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
(9602, 1001, NULL, 'P202612080002', '陈建国', '13900139002', '139****9002', '男', '1972-11-03',
  '1101**********4512', '朝阳区国贸中心 B 座', '无', '高血压（服药控制）', '高血压病史 6 年', '路过进店', NULL,
  '种植', '种植修复', '拔牙前需确认血压', NULL, 0, 1, 'admin', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO clinic_tag (id, tenant_id, name, color, sort_no, status, created_at) VALUES
(9611, 1001, '医保', '#0ea5a4', 10, 1, CURRENT_TIMESTAMP),
(9612, 1001, '需回访', '#f59e0b', 20, 1, CURRENT_TIMESTAMP),
(9613, 1001, '种植', '#6366f1', 30, 1, CURRENT_TIMESTAMP);

INSERT INTO clinic_visit (id, tenant_id, clinic_patient_id, appointment_id, visit_date, doctor_id, doctor_name,
  room, status, check_in_at, start_at, end_at, remark, created_by, created_at, updated_at) VALUES
(9621, 1001, 9601, NULL, CURRENT_DATE, 2001, '王医生', '1 诊室', 'WAITING',
  CURRENT_TIMESTAMP, NULL, NULL, '复诊检查', 'admin', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
(9622, 1001, 9602, NULL, CURRENT_DATE, 2002, '刘医生', '2 诊室', 'IN_TREATMENT',
  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, NULL, '种植一期', 'admin', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO medical_record (id, tenant_id, clinic_patient_id, visit_id, record_no, visit_date, doctor_id,
  doctor_name, chief_complaint, present_illness, oral_exam, diagnosis, treatment, advice, status,
  finalized_at, finalized_by, created_by, created_at, updated_at) VALUES
(9631, 1001, 9601, 9621, 'MR202612080001', CURRENT_DATE, 2001, '王医生',
  '左上后牙冷热刺激痛一周', '一周前出现冷热刺激痛，无自发痛，咬合无不适。',
  '26 远中邻面龋达牙本质深层，探诊敏感，叩诊(-)，牙龈无红肿。',
  '26 深龋', '去腐、垫底、树脂充填', '一周内避免患侧咀嚼硬物；若出现自发痛及时复诊。',
  'DRAFT', NULL, NULL, 'admin', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO medical_record_item (id, tenant_id, record_id, service_item_id, item_name, quantity,
  unit_price, amount, remark, created_at) VALUES
(9632, 1001, 9631, NULL, '树脂充填（进口材料）', 1.00, 480.00, 480.00, NULL, CURRENT_TIMESTAMP),
(9633, 1001, 9631, NULL, '局部麻醉', 1.00, 60.00, 60.00, NULL, CURRENT_TIMESTAMP);

INSERT INTO bill (id, tenant_id, bill_no, clinic_patient_id, record_id, total_amount, discount_amount,
  receivable, paid_amount, refunded_amount, status, remark, created_by, created_at, updated_at) VALUES
(9641, 1001, 'B202612080001', 9601, 9631, 540.00, 40.00, 500.00, 500.00, 0.00, 'PAID',
  '老客户优惠 40 元', 'admin', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO bill_item (id, tenant_id, bill_id, item_name, quantity, unit_price, amount, source, created_at) VALUES
(9642, 1001, 9641, '树脂充填（进口材料）', 1.00, 480.00, 480.00, 'RECORD', CURRENT_TIMESTAMP),
(9643, 1001, 9641, '局部麻醉', 1.00, 60.00, 60.00, 'RECORD', CURRENT_TIMESTAMP);

INSERT INTO payment (id, tenant_id, bill_id, direction, amount, method, trade_no, operator,
  occurred_at, remark, created_at) VALUES
(9651, 1001, 9641, 'IN', 500.00, 'WECHAT', 'DEMO-20261208-001', 'admin',
  CURRENT_TIMESTAMP, '演示收款', CURRENT_TIMESTAMP);

-- ==================== v19 治疗计划 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9450, 'clinic:plan:view',   '治疗计划', 'MENU', NULL, 'plans', 'clipboard', 92, 1),
(9451, 'clinic:plan:manage', '方案与收款维护', 'ACTION', NULL, NULL, NULL, 215, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9180, 'PLATFORM_ADMIN', 'clinic:plan:view'),
(9181, 'PLATFORM_ADMIN', 'clinic:plan:manage'),
(9235, 'TENANT_ADMIN',   'clinic:plan:view'),
(9236, 'TENANT_ADMIN',   'clinic:plan:manage'),
(9325, 'STAFF',          'clinic:plan:view');

-- 演示方案：36 种植，两期治疗 + 三期收款，定金已核销到演示账单 9641
INSERT INTO treatment_plan (id, tenant_id, clinic_patient_id, plan_no, title, diagnosis,
  doctor_id, doctor_name, start_date, end_date, tooth_positions, status, total_amount, paid_amount,
  remark, created_by, created_at, updated_at) VALUES
(9901, 1001, 9601, 'TP202612080001', '36 种植修复', '36 缺失三个月，骨量可，邻牙无松动',
  2001, '王医生', CURRENT_DATE, CURRENT_DATE + 120, '36', 'ACTIVE', 12800.00, 500.00,
  '演示方案：术前已拍 CBCT', 'admin', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO treatment_plan_stage (id, tenant_id, plan_id, seq, name, planned_date, status,
  remark, completed_at, created_at) VALUES
(9911, 1001, 9901, 1, '一期：植入种植体', CURRENT_DATE + 7, 'PENDING', NULL, NULL, CURRENT_TIMESTAMP),
(9912, 1001, 9901, 2, '二期：取模戴冠', CURRENT_DATE + 90, 'PENDING', NULL, NULL, CURRENT_TIMESTAMP);

INSERT INTO treatment_plan_item (id, tenant_id, plan_id, stage_id, item_name, tooth_code,
  quantity, unit_price, amount, remark, created_at) VALUES
(9921, 1001, 9901, 9911, '种植体植入', '36', 1.00, 9800.00, 9800.00, NULL, CURRENT_TIMESTAMP),
(9922, 1001, 9901, 9911, '骨粉骨膜', '36', 1.00, 1200.00, 1200.00, NULL, CURRENT_TIMESTAMP),
(9923, 1001, 9901, 9912, '全瓷冠修复', '36', 1.00, 1800.00, 1800.00, NULL, CURRENT_TIMESTAMP);

INSERT INTO treatment_plan_payment (id, tenant_id, plan_id, seq, name, due_date, amount, status,
  paid_amount, paid_at, bill_id, remark, created_at) VALUES
(9931, 1001, 9901, 1, '定金', CURRENT_DATE, 500.00, 'PAID', 500.00, CURRENT_TIMESTAMP, 9641, NULL, CURRENT_TIMESTAMP),
(9932, 1001, 9901, 2, '二期手术前', CURRENT_DATE + 80, 7300.00, 'PENDING', 0.00, NULL, NULL, NULL, CURRENT_TIMESTAMP),
(9933, 1001, 9901, 3, '戴冠尾款', CURRENT_DATE + 120, 5000.00, 'PENDING', 0.00, NULL, NULL, NULL, CURRENT_TIMESTAMP);

-- ==================== v22 口腔专科检查与知情同意 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9460, 'clinic:oralexam:view',      '口腔检查',   'MENU',   NULL, 'oralexams', 'tooth',    93, 1),
(9461, 'clinic:consent:view',       '知情同意书', 'MENU',   NULL, 'consents',  'file',     94, 1),
(9462, 'clinic:oralexam:manage',    '口腔检查记录', 'ACTION', NULL, NULL, NULL, 216, 1),
(9463, 'clinic:consent:manage',     '同意书签署', 'ACTION', NULL, NULL, NULL, 217, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9185, 'PLATFORM_ADMIN', 'clinic:oralexam:view'),
(9186, 'PLATFORM_ADMIN', 'clinic:oralexam:manage'),
(9187, 'PLATFORM_ADMIN', 'clinic:consent:view'),
(9188, 'PLATFORM_ADMIN', 'clinic:consent:manage'),
(9237, 'TENANT_ADMIN',   'clinic:oralexam:view'),
(9238, 'TENANT_ADMIN',   'clinic:oralexam:manage'),
(9239, 'TENANT_ADMIN',   'clinic:consent:view'),
(9240, 'TENANT_ADMIN',   'clinic:consent:manage'),
(9326, 'STAFF',          'clinic:oralexam:view'),
(9327, 'STAFF',          'clinic:consent:view');


-- ==================== v23 AI 报表助理 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9464, 'assistant:view', 'AI 报表助理', 'ACTION', NULL, NULL, NULL, 220, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9328, 'PLATFORM_ADMIN', 'assistant:view'),
(9329, 'TENANT_ADMIN',   'assistant:view'),
(9189, 'STAFF',          'assistant:view');

-- ==================== v24 AI 助理扩展：大模型分类 + 检索权限 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9465, 'assistant:search', 'AI 助理-患者病历检索', 'ACTION', NULL, NULL, NULL, 221, 1);

-- 检索同样受门店限制（DataScopeResolver）：STAFF 仅本人接诊，管理员本店全量
INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9350, 'PLATFORM_ADMIN', 'assistant:search'),
(9351, 'TENANT_ADMIN',   'assistant:search'),
(9352, 'STAFF',          'assistant:search');

-- ==================== v25 AI 助理门店 Key 配置权限（仅管理员） ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9466, 'assistant:config', 'AI 助理-门店Key配置', 'ACTION', NULL, NULL, NULL, 222, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9353, 'PLATFORM_ADMIN', 'assistant:config'),
(9354, 'TENANT_ADMIN',   'assistant:config');

-- ==================== v30 影像中心 / v31 技工加工 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9467, 'imaging:view',           '影像中心',       'MENU',   NULL, 'imaging', 'xray', 95,  1),
(9468, 'imaging:manage',         '影像归档与报告', 'ACTION', NULL, NULL, NULL, 218, 1),
(9469, 'clinic:denture:view',    '技工加工',       'MENU',   NULL, 'denture', 'lab',  96,  1),
(9470, 'clinic:denture:manage',  '加工单与厂商',   'ACTION', NULL, NULL, NULL, 219, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9355, 'PLATFORM_ADMIN', 'imaging:view'),
(9356, 'PLATFORM_ADMIN', 'imaging:manage'),
(9357, 'TENANT_ADMIN',   'imaging:view'),
(9358, 'TENANT_ADMIN',   'imaging:manage'),
(9359, 'STAFF',          'imaging:view'),
(9360, 'PLATFORM_ADMIN', 'clinic:denture:view'),
(9361, 'PLATFORM_ADMIN', 'clinic:denture:manage'),
(9362, 'TENANT_ADMIN',   'clinic:denture:view'),
(9363, 'TENANT_ADMIN',   'clinic:denture:manage'),
(9364, 'STAFF',          'clinic:denture:view'),
(9365, 'STAFF',          'clinic:denture:manage');

-- ==================== v32 感控与设备 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9471, 'clinic:infection:view',   '感控与设备',     'MENU',   NULL, 'infection', 'shield', 97,  1),
(9472, 'clinic:infection:manage', '消毒医废与设备', 'ACTION', NULL, NULL, NULL, 220, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9366, 'PLATFORM_ADMIN', 'clinic:infection:view'),
(9367, 'PLATFORM_ADMIN', 'clinic:infection:manage'),
(9368, 'TENANT_ADMIN',   'clinic:infection:view'),
(9369, 'TENANT_ADMIN',   'clinic:infection:manage'),
(9370, 'STAFF',          'clinic:infection:view'),
(9371, 'STAFF',          'clinic:infection:manage');

-- ==================== v33 消息触达 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9473, 'clinic:message:view',   '消息触达',   'MENU',   NULL, 'message', 'message', 98,  1),
(9474, 'clinic:message:manage', '模板与发送', 'ACTION', NULL, NULL, NULL, 221, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9372, 'PLATFORM_ADMIN', 'clinic:message:view'),
(9373, 'PLATFORM_ADMIN', 'clinic:message:manage'),
(9374, 'TENANT_ADMIN',   'clinic:message:view'),
(9375, 'TENANT_ADMIN',   'clinic:message:manage'),
(9376, 'STAFF',          'clinic:message:view'),
(9377, 'STAFF',          'clinic:message:manage');

-- ==================== v34 备份中心 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9475, 'clinic:backup:view',   '备份中心',   'MENU',   NULL, 'backup', 'database', 99,  1),
(9476, 'clinic:backup:manage', '备份与还原', 'ACTION', NULL, NULL, NULL, 222, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9378, 'PLATFORM_ADMIN', 'clinic:backup:view'),
(9379, 'PLATFORM_ADMIN', 'clinic:backup:manage'),
(9380, 'TENANT_ADMIN',   'clinic:backup:view'),
(9381, 'TENANT_ADMIN',   'clinic:backup:manage'),
(9382, 'STAFF',          'clinic:backup:view'),
(9383, 'STAFF',          'clinic:backup:manage');

-- ==================== v35 咨询与转介 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9477, 'clinic:consult:view',   '咨询与转介', 'MENU',   NULL, 'consult', 'chat', 100, 1),
(9478, 'clinic:consult:manage', '接待与转介', 'ACTION', NULL, NULL, NULL, 223, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9384, 'PLATFORM_ADMIN', 'clinic:consult:view'),
(9385, 'PLATFORM_ADMIN', 'clinic:consult:manage'),
(9386, 'TENANT_ADMIN',   'clinic:consult:view'),
(9387, 'TENANT_ADMIN',   'clinic:consult:manage'),
(9388, 'STAFF',          'clinic:consult:view'),
(9389, 'STAFF',          'clinic:consult:manage');

-- ==================== v36 考勤排班 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9479, 'clinic:attendance:view',   '考勤排班',   'MENU',   NULL, 'attendance', 'calendar', 101, 1),
(9480, 'clinic:attendance:manage', '排班与打卡', 'ACTION', NULL, NULL, NULL, 224, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9390, 'PLATFORM_ADMIN', 'clinic:attendance:view'),
(9391, 'PLATFORM_ADMIN', 'clinic:attendance:manage'),
(9392, 'TENANT_ADMIN',   'clinic:attendance:view'),
(9393, 'TENANT_ADMIN',   'clinic:attendance:manage'),
(9394, 'STAFF',          'clinic:attendance:view'),
(9395, 'STAFF',          'clinic:attendance:manage');

-- ==================== v37 价目与模板 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9481, 'clinic:template:view',   '价目与模板',   'MENU',   NULL, 'template', 'file-text', 102, 1),
(9482, 'clinic:template:manage', '价目与模板维护', 'ACTION', NULL, NULL, NULL, 225, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9396, 'PLATFORM_ADMIN', 'clinic:template:view'),
(9397, 'PLATFORM_ADMIN', 'clinic:template:manage'),
(9398, 'TENANT_ADMIN',   'clinic:template:view'),
(9399, 'TENANT_ADMIN',   'clinic:template:manage'),
(9400, 'STAFF',          'clinic:template:view'),
(9401, 'STAFF',          'clinic:template:manage');

-- ==================== v38 语音助手热词 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9483, 'clinic:voice:view',   '语音助手', 'MENU',   NULL, 'voice', 'mic', 103, 1),
(9484, 'clinic:voice:manage', '热词维护', 'ACTION', NULL, NULL, NULL, 226, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9402, 'PLATFORM_ADMIN', 'clinic:voice:view'),
(9403, 'PLATFORM_ADMIN', 'clinic:voice:manage'),
(9404, 'TENANT_ADMIN',   'clinic:voice:view'),
(9405, 'TENANT_ADMIN',   'clinic:voice:manage'),
(9406, 'STAFF',          'clinic:voice:view'),
(9407, 'STAFF',          'clinic:voice:manage');

-- ==================== v41 椅位 / 排班模板 / 牙周指标 ====================
-- 三个权限点都是「既有菜单内的动作」，不新增 MENU 项：椅位与模板在「预约排班」页，
-- 牙周字段在「口腔检查」页，避免多出空菜单入口。
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9485, 'ops:schedule:chair',      '椅位管理',   'ACTION', NULL, NULL, NULL, 231, 1),
(9486, 'ops:schedule:template',   '排班模板',   'ACTION', NULL, NULL, NULL, 232, 1),
(9487, 'clinic:oralexam:perio',   '牙周指标录入', 'ACTION', NULL, NULL, NULL, 233, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9408, 'PLATFORM_ADMIN', 'ops:schedule:chair'),
(9409, 'PLATFORM_ADMIN', 'ops:schedule:template'),
(9410, 'PLATFORM_ADMIN', 'clinic:oralexam:perio'),
(9411, 'TENANT_ADMIN',   'ops:schedule:chair'),
(9412, 'TENANT_ADMIN',   'ops:schedule:template'),
(9413, 'TENANT_ADMIN',   'clinic:oralexam:perio'),
(9414, 'STAFF',          'ops:schedule:chair'),
(9415, 'STAFF',          'ops:schedule:template'),
(9416, 'STAFF',          'clinic:oralexam:perio');

-- ==================== v42 处置单 / 技耗分离 ====================
-- 处置单是侧边栏「诊疗」组里的独立页面，所以 view 用 MENU（带 path）驱动导航；
-- 维护动作是 ACTION，避免多出第二个空菜单入口。
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9488, 'clinic:treatment:view',   '处置单',            'MENU',   NULL, 'treatments', 'clipboard', 93, 1),
(9489, 'clinic:treatment:manage', '处置单（开单/收费）', 'ACTION', NULL, NULL, NULL, 234, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9417, 'PLATFORM_ADMIN', 'clinic:treatment:view'),
(9418, 'PLATFORM_ADMIN', 'clinic:treatment:manage'),
(9419, 'TENANT_ADMIN',   'clinic:treatment:view'),
(9420, 'TENANT_ADMIN',   'clinic:treatment:manage'),
(9421, 'STAFF',          'clinic:treatment:view'),
(9422, 'STAFF',          'clinic:treatment:manage');

-- ==================== v43 分诊叫号 ====================
-- 分诊叫号是「诊疗」组里的独立页面（MENU 驱动导航），操作为 ACTION。
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9490, 'clinic:triage:view',   '分诊叫号',       'MENU',   NULL, 'triage', 'bell', 82, 1),
(9491, 'clinic:triage:manage', '叫号与接诊操作', 'ACTION', NULL, NULL, NULL, 236, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9423, 'PLATFORM_ADMIN', 'clinic:triage:view'),
(9424, 'PLATFORM_ADMIN', 'clinic:triage:manage'),
(9425, 'TENANT_ADMIN',   'clinic:triage:view'),
(9426, 'TENANT_ADMIN',   'clinic:triage:manage'),
(9427, 'STAFF',          'clinic:triage:view'),
(9428, 'STAFF',          'clinic:triage:manage');

-- ==================== v44 会员等级 ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9492, 'clinic:member:view',   '会员等级',     'MENU',   NULL, 'members', 'crown', 87, 1),
(9493, 'clinic:member:manage', '会员规则维护', 'ACTION', NULL, NULL, NULL, 237, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9429, 'PLATFORM_ADMIN', 'clinic:member:view'),
(9430, 'PLATFORM_ADMIN', 'clinic:member:manage'),
(9431, 'TENANT_ADMIN',   'clinic:member:view'),
(9432, 'TENANT_ADMIN',   'clinic:member:manage'),
(9433, 'STAFF',          'clinic:member:view');

-- ==================== v46 影像 AI ====================
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(9494, 'clinic:imaging:ai:export', '影像 AI 训练集导出', 'ACTION', NULL, NULL, NULL, 238, 1);

INSERT INTO sys_role_permission (id, role_code, perm_code) VALUES
(9434, 'PLATFORM_ADMIN', 'clinic:imaging:ai:export'),
(9435, 'TENANT_ADMIN',   'clinic:imaging:ai:export');
