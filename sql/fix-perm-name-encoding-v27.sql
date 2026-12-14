-- =============================================================================
-- 修复 sys_permission.name / sys_role.name 乱码（v27）
--
-- 现象：菜单管理、角色权限页里的菜单名显示成 å•†æˆ·ç®¡ç† / ??? / 方块，
--       但接口 code、path、排序都正常（这些是 ASCII，不受字符集影响）。
-- 原因：导入 SQL 时客户端字符集不是 utf8mb4。典型是
--       docker exec -i chiyu-mysql mysql ... < xxx.sql 少了 --default-character-set=utf8mb4，
--       容器 locale 为 C 时客户端按 latin1 解释 stdin，中文 UTF-8 字节被二次编码。
--
-- 为什么本脚本能修：全程不写中文字面量，正确名称用 UNHEX 写死 UTF-8 字节，
--   即使当前连接字符集是 latin1 也能落对；重复执行安全（幂等）。
--
-- 执行：
--   docker exec -i chiyu-mysql mysql --default-character-set=utf8mb4 \
--     -uroot -p"$MYSQL_ROOT_PASSWORD" chiyu_ai < sql/fix-perm-name-encoding-v27.sql
--
-- 回滚：DROP TABLE sys_permission; RENAME TABLE sys_permission_bak_v27 TO sys_permission;
-- =============================================================================

SET NAMES utf8mb4;

-- 备份（只留首次快照：重复执行时 INSERT IGNORE 不会覆盖，也不会报主键冲突）
-- 不用 CREATE TABLE ... AS SELECT：MySQL 对 IF NOT EXISTS 与 AS SELECT 的组合支持不稳
CREATE TABLE IF NOT EXISTS sys_permission_bak_v27 LIKE sys_permission;
INSERT IGNORE INTO sys_permission_bak_v27 SELECT * FROM sys_permission;
CREATE TABLE IF NOT EXISTS sys_role_bak_v27 LIKE sys_role;
INSERT IGNORE INTO sys_role_bak_v27 SELECT * FROM sys_role;

-- -----------------------------------------------------------------------------
-- 1. 体检：先看清哪些行是乱码，不改数据
--    判据（纯 ASCII 正则，不依赖连接字符集）：
--      含 C3 8x~C3 Bx = 含 Latin-1 扩展字符（å æ ç 这类，正常中文名不该有）
--      不含 E4~E9 8x~Bx = 不含任何中日韩字符（正常菜单名一定含中文）
--    查到 0 行说明库里没有乱码，后面的 UPDATE 也不会动任何数据。
-- -----------------------------------------------------------------------------
SELECT id, code, name, HEX(name) AS name_hex
FROM sys_permission
WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
   OR HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}'
ORDER BY sort, id;

-- -----------------------------------------------------------------------------
-- 2. 修正权限点名称（52 个已知权限点，按 code 定位，不依赖 id）
-- -----------------------------------------------------------------------------
UPDATE sys_permission SET name = CASE code
  WHEN 'merchant:view' THEN CONVERT(UNHEX('E59586E688B7E7AEA1E79086') USING utf8mb4)  -- 商户管理
  WHEN 'store:view' THEN CONVERT(UNHEX('E997A8E5BA97E6A682E8A788') USING utf8mb4)  -- 门店概览
  WHEN 'call:view' THEN CONVERT(UNHEX('E9809AE8AF9DE8AEB0E5BD95') USING utf8mb4)  -- 通话记录
  WHEN 'account:view' THEN CONVERT(UNHEX('E8B4A6E58FB7E7AEA1E79086') USING utf8mb4)  -- 账号管理
  WHEN 'kb:view' THEN CONVERT(UNHEX('E79FA5E8AF86E5BA93') USING utf8mb4)  -- 知识库
  WHEN 'role:view' THEN CONVERT(UNHEX('E8A792E889B2E69D83E99990') USING utf8mb4)  -- 角色权限
  WHEN 'menu:view' THEN CONVERT(UNHEX('E88F9CE58D95E7AEA1E79086') USING utf8mb4)  -- 菜单管理
  WHEN 'audit:view' THEN CONVERT(UNHEX('E6938DE4BD9CE697A5E5BF97') USING utf8mb4)  -- 操作日志
  WHEN 'tutorial:view' THEN CONVERT(UNHEX('E4B88AE6898BE69599E7A88B') USING utf8mb4)  -- 上手教程
  WHEN 'merchant:manage' THEN CONVERT(UNHEX('E5BC80E9809A2FE7BBADE8B4B9E59586E688B7') USING utf8mb4)  -- 开通/续费商户
  WHEN 'store:manage' THEN CONVERT(UNHEX('E58AA0E5BC80E997A8E5BA97') USING utf8mb4)  -- 加开门店
  WHEN 'account:manage' THEN CONVERT(UNHEX('E8B4A6E58FB7E7BBB4E68AA4') USING utf8mb4)  -- 账号维护
  WHEN 'kb:manage' THEN CONVERT(UNHEX('E79FA5E8AF86E5BA93E7BC96E8BE91') USING utf8mb4)  -- 知识库编辑
  WHEN 'role:manage' THEN CONVERT(UNHEX('E8A792E889B2E68E88E69D83') USING utf8mb4)  -- 角色授权
  WHEN 'menu:manage' THEN CONVERT(UNHEX('E88F9CE58D95E7BBB4E68AA4') USING utf8mb4)  -- 菜单维护
  WHEN 'report:view' THEN CONVERT(UNHEX('E697A5E68AA5') USING utf8mb4)  -- 日报
  WHEN 'usage:view' THEN CONVERT(UNHEX('E794A8E9878FE8B4A6E58D95') USING utf8mb4)  -- 用量账单
  WHEN 'ops:control' THEN CONVERT(UNHEX('E591BCE58FABE8BDACE7A7BBE68EA7E588B6') USING utf8mb4)  -- 呼叫转移控制
  WHEN 'clinic:workbench' THEN CONVERT(UNHEX('E4BB8AE697A5E5B7A5E4BD9C') USING utf8mb4)  -- 今日工作
  WHEN 'clinic:patient:view' THEN CONVERT(UNHEX('E682A3E88085E6A1A3E6A188') USING utf8mb4)  -- 患者档案
  WHEN 'clinic:record:view' THEN CONVERT(UNHEX('E794B5E5AD90E79785E58E86') USING utf8mb4)  -- 电子病历
  WHEN 'clinic:bill:view' THEN CONVERT(UNHEX('E694B6E8B4B9E7AEA1E79086') USING utf8mb4)  -- 收费管理
  WHEN 'clinic:patient:manage' THEN CONVERT(UNHEX('E682A3E88085E6A1A3E6A188E7BBB4E68AA4') USING utf8mb4)  -- 患者档案维护
  WHEN 'clinic:record:manage' THEN CONVERT(UNHEX('E79785E58E86E4B9A6E58699') USING utf8mb4)  -- 病历书写
  WHEN 'clinic:bill:manage' THEN CONVERT(UNHEX('E694B6E8B4B9E6938DE4BD9C') USING utf8mb4)  -- 收费操作
  WHEN 'ops:schedule:view' THEN CONVERT(UNHEX('E9A284E7BAA6E68E92E78FAD') USING utf8mb4)  -- 预约排班
  WHEN 'ops:followup:view' THEN CONVERT(UNHEX('E59B9EE8AEBFE99A8FE8AEBF') USING utf8mb4)  -- 回访随访
  WHEN 'ops:finance:view' THEN CONVERT(UNHEX('E5AFB9E8B4A6E68AA5E8A1A8') USING utf8mb4)  -- 对账报表
  WHEN 'ops:inventory:view' THEN CONVERT(UNHEX('E5BA93E688BFE88097E69D90') USING utf8mb4)  -- 库房耗材
  WHEN 'ops:schedule:manage' THEN CONVERT(UNHEX('E68E92E78FADE4B88EE694B9E7BAA6') USING utf8mb4)  -- 排班与改约
  WHEN 'ops:followup:manage' THEN CONVERT(UNHEX('E59B9EE8AEBFE7BBB4E68AA4') USING utf8mb4)  -- 回访维护
  WHEN 'ops:finance:manage' THEN CONVERT(UNHEX('E9A284E4BAA4E6ACBEE6938DE4BD9C') USING utf8mb4)  -- 预交款操作
  WHEN 'ops:inventory:manage' THEN CONVERT(UNHEX('E5BA93E688BFE6938DE4BD9C') USING utf8mb4)  -- 库房操作
  WHEN 'feedback:view' THEN CONVERT(UNHEX('E4BDBFE794A8E58F8DE9A688') USING utf8mb4)  -- 使用反馈
  WHEN 'feedback:submit' THEN CONVERT(UNHEX('E68F90E4BAA4E58F8DE9A688') USING utf8mb4)  -- 提交反馈
  WHEN 'feedback:manage' THEN CONVERT(UNHEX('E59B9EE5A48DE58F8DE9A688') USING utf8mb4)  -- 回复反馈
  WHEN 'store:admin' THEN CONVERT(UNHEX('E997A8E5BA97E7AEA1E79086') USING utf8mb4)  -- 门店管理
  WHEN 'marketing:view' THEN CONVERT(UNHEX('E890A5E99480E6B4BBE58AA8') USING utf8mb4)  -- 营销活动
  WHEN 'marketing:manage' THEN CONVERT(UNHEX('E6B4BBE58AA8E7BBB4E68AA4') USING utf8mb4)  -- 活动维护
  WHEN 'ops:platform' THEN CONVERT(UNHEX('E5B9B3E58FB0E7BAA7E8BF90E7BBB4') USING utf8mb4)  -- 平台级运维
  WHEN 'miniapp:view' THEN CONVERT(UNHEX('E5B08FE7A88BE5BA8FE8AEBEE7BDAE') USING utf8mb4)  -- 小程序设置
  WHEN 'miniapp:manage' THEN CONVERT(UNHEX('E5B08FE7A88BE5BA8FE9858DE7BDAE') USING utf8mb4)  -- 小程序配置
  WHEN 'aiusage:view' THEN CONVERT(UNHEX('414920E794A8E9878F') USING utf8mb4)  -- AI 用量
  WHEN 'clinic:plan:view' THEN CONVERT(UNHEX('E6B2BBE79697E8AEA1E58892') USING utf8mb4)  -- 治疗计划
  WHEN 'clinic:plan:manage' THEN CONVERT(UNHEX('E696B9E6A188E4B88EE694B6E6ACBEE7BBB4E68AA4') USING utf8mb4)  -- 方案与收款维护
  WHEN 'clinic:oralexam:view' THEN CONVERT(UNHEX('E58FA3E88594E6A380E69FA5') USING utf8mb4)  -- 口腔检查
  WHEN 'clinic:consent:view' THEN CONVERT(UNHEX('E79FA5E68385E5908CE6848FE4B9A6') USING utf8mb4)  -- 知情同意书
  WHEN 'clinic:oralexam:manage' THEN CONVERT(UNHEX('E58FA3E88594E6A380E69FA5E8AEB0E5BD95') USING utf8mb4)  -- 口腔检查记录
  WHEN 'clinic:consent:manage' THEN CONVERT(UNHEX('E5908CE6848FE4B9A6E7ADBEE7BDB2') USING utf8mb4)  -- 同意书签署
  WHEN 'assistant:view' THEN CONVERT(UNHEX('414920E68AA5E8A1A8E58AA9E79086') USING utf8mb4)  -- AI 报表助理
  WHEN 'assistant:search' THEN CONVERT(UNHEX('414920E58AA9E790862DE682A3E88085E79785E58E86E6A380E7B4A2') USING utf8mb4)  -- AI 助理-患者病历检索
  WHEN 'assistant:config' THEN CONVERT(UNHEX('414920E58AA9E790862DE997A8E5BA974B6579E9858DE7BDAE') USING utf8mb4)  -- AI 助理-门店Key配置
  ELSE name END
WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
   OR HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}';

-- -----------------------------------------------------------------------------
-- 3. 修正角色名称（角色卡片标题）
-- -----------------------------------------------------------------------------
UPDATE sys_role SET name = CASE code
  WHEN 'PLATFORM_ADMIN' THEN CONVERT(UNHEX('E5B9B3E58FB0E7AEA1E79086E59198') USING utf8mb4)  -- 平台管理员
  WHEN 'TENANT_ADMIN' THEN CONVERT(UNHEX('E59586E688B7E7AEA1E79086E59198') USING utf8mb4)  -- 商户管理员
  WHEN 'STAFF' THEN CONVERT(UNHEX('E997A8E5BA97E59198E5B7A5') USING utf8mb4)  -- 门店员工
  ELSE name END
WHERE code IN ('PLATFORM_ADMIN','TENANT_ADMIN','STAFF')
  AND (HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
    OR HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}');

-- -----------------------------------------------------------------------------
-- 4. 校验：中文应正常显示，name_hex 里不应再出现 C3 8x~Bx 开头
-- -----------------------------------------------------------------------------
SELECT id, code, name, HEX(name) AS name_hex FROM sys_permission ORDER BY sort, id;
SELECT id, code, name, HEX(name) AS name_hex FROM sys_role ORDER BY id;

-- 如果某些行仍然乱码（例如成了'门店ç®¡ç†'这种半损坏、含中文的），
-- 说明判据没覆盖到，把该行 SELECT 出来的 name_hex 发我，我按字节修。
