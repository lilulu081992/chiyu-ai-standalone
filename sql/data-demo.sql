-- =============================================================================
-- 齿语 AI · 演示数据（MySQL 8）
-- =============================================================================
-- 内容为虚构，不代表任何真实机构。
--
-- 演示账号（上线前必须改掉）：
--   admin        / Admin@123   平台管理员
--   13900001111  / Store@123   商户管理员（国贸店 + 望京店）
--   staff01      / Staff@123   门店员工（只看国贸店来电与知识库只读）
--
-- ⚠ 本脚本开头会 DELETE 全部业务数据，只用于首次演示初始化。
--   生产环境请勿执行；重复执行会清空已有客户数据。
--
-- 执行：mysql -u root -p chiyu_ai < data-demo.sql
-- =============================================================================

SET NAMES utf8mb4;

DELETE FROM kb_article;
DELETE FROM audit_log;
DELETE FROM sys_permission;
DELETE FROM fallback_event;
DELETE FROM usage_record;
DELETE FROM appointment;
DELETE FROM call_slot;
DELETE FROM call_turn;
DELETE FROM call_session;
DELETE FROM sys_user_tenant;
DELETE FROM sys_user;
DELETE FROM sys_role_permission;
DELETE FROM sys_role;
DELETE FROM doctor;
DELETE FROM service_item;
DELETE FROM tenant;
DELETE FROM merchant;

-- 商户：一个合同主体，底下挂多家门店
INSERT INTO merchant (id, code, name, contact_name, contact_phone, status, service_start, service_end, store_quota, remark, created_at) VALUES
(7001, 'MY-0001', '齿语口腔连锁', '王总', '13900001111', 1, '2026-01-01', '2027-06-30', 8,
 '演示商户：含国贸店、望京店两家门店，服务期至 2027-06-30', '2026-01-01 10:00:00'),
(7002, 'MY-0002', '康乐齿科', '张院长', '13900005555', 1, '2026-03-01', '2026-12-31', 2,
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
(9446, 'ops:platform',       '平台级运维', 'ACTION', NULL, NULL, NULL, 200, 1);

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
(9312, 'STAFF',          'tutorial:view'),
-- v11：平台级运维只给平台管理员。ops:control 留在商户侧，只管本门店转移开关
(9340, 'PLATFORM_ADMIN', 'ops:platform');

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
