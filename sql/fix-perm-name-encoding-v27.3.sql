-- =============================================================================
-- 修复 sys_permission.name / sys_role.name 乱码（v27.3，体检 + 自愈 + 按字节还原 + CASE 兜底）
--
-- 现象：菜单管理、角色权限页里的菜单名显示成 å•†æˆ·ç®¡ç† / ??? / 方块，
--       但 code、path、排序正常（ASCII 不受字符集影响）。
--
-- 为什么上一版 v27 可能"跑了还是乱码"，本版逐一兜住：
--   A. 命令没真正执行：-p"$MYSQL_ROOT_PASSWORD" 里的变量只在 deploy/ 目录
--      （.env 所在处）才有值，换个目录执行就是空密码，mysql 直接 Access denied，
--      脚本一行都没跑，但终端输出滚过去了很容易被忽略。→ 本版开头有 STEP0 输出，
--      一条都看不到就说明脚本没跑成。
--   B. 表/列字符集不是 utf8mb4：线上表若是早期建的（CREATE TABLE IF NOT EXISTS
--      不会改已存在表的字符集），name 列是 latin1 时，写进去的中文会被替换成 ?。
--      → 本版 STEP1 会检测并自动 CONVERT TO utf8mb4（已是的则空操作，不动数据）。
--   C. 判据没覆盖：本版 STEP0 把"没有中日韩字符"的行全部列出，含 ??? 与纯英文。
--   D. 修的不是这张表：若 STEP0 显示 0 行乱码，说明乱码在别的表（门店名/医生名等），
--      别继续跑，把 STEP0 输出发我，我换方向。
--
-- 执行（二选一，推荐第一种：不依赖 shell 变量）：
--   cd /path/to/chiyu-ai
--   docker exec -i chiyu-mysql mysql --default-character-set=utf8mb4 -uroot -p \
--     chiyu_ai < sql/fix-perm-name-encoding-v27.2.sql
--
--   或者从 deploy/.env 取密码、非交互执行：
--   cd /path/to/chiyu-ai/deploy && RP=$(grep '^MYSQL_ROOT_PASSWORD=' .env | cut -d= -f2-) \
--     && docker exec -i chiyu-mysql mysql --default-character-set=utf8mb4 \
--        -uroot -p"$RP" chiyu_ai < ../sql/fix-perm-name-encoding-v27.2.sql
--
-- 执行前先确认容器名：docker ps --format '{{.Names}}'
--
-- 回滚：
--   DROP TABLE sys_permission; RENAME TABLE sys_permission_bak_v27 TO sys_permission;
--   DROP TABLE sys_role;       RENAME TABLE sys_role_bak_v27       TO sys_role;
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 0. 体检（只读）。先看这段输出，再决定要不要往下走。
-- -----------------------------------------------------------------------------
-- 先确认连的是哪个库：如果这里不是 chiyu_ai（服务实际用的库），
-- 那上一版脚本改的是另一个库，页面当然没变化。
SELECT DATABASE() AS current_db, VERSION() AS mysql_version;

SELECT 'STEP0-A 表字符集（应为 utf8mb4）' AS step;
SELECT TABLE_NAME, TABLE_COLLATION
  FROM information_schema.TABLES
 WHERE TABLE_SCHEMA = DATABASE()
   AND TABLE_NAME IN ('sys_permission', 'sys_role');

SELECT 'STEP0-B name 列字符集（应为 utf8mb4）' AS step;
SELECT TABLE_NAME, COLUMN_NAME, CHARACTER_SET_NAME, COLLATION_NAME
  FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE()
   AND TABLE_NAME IN ('sys_permission', 'sys_role')
   AND COLUMN_NAME = 'name';

SELECT 'STEP0-C 乱码行明细（判据：含 Latin-1 扩展字符，或完全不含中日韩字符）' AS step;
SELECT id, code, name, HEX(name) AS name_hex
  FROM sys_permission
 WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
    OR HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}'
 ORDER BY sort, id;

SELECT 'STEP0-D 行数对照（suspect 为 0 说明这两张表没有乱码）' AS step;
SELECT COUNT(*) AS total,
       SUM(HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
           OR HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}') AS suspect
  FROM sys_permission;

-- -----------------------------------------------------------------------------
-- 1. 自愈字符集：仅当 name 列不是 utf8mb4 时才转换（否则写中文会变 ?）
--    MySQL 不允许在普通 SQL 里写条件 DDL，这里用动态 SQL 做幂等判断。
-- -----------------------------------------------------------------------------
SET @cs_p := (SELECT CHARACTER_SET_NAME FROM information_schema.COLUMNS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_permission' AND COLUMN_NAME = 'name');
SET @ddl_p := IF(COALESCE(@cs_p, '') <> 'utf8mb4',
  'ALTER TABLE sys_permission CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci',
  'DO 0');
PREPARE st_p FROM @ddl_p; EXECUTE st_p; DEALLOCATE PREPARE st_p;

SET @cs_r := (SELECT CHARACTER_SET_NAME FROM information_schema.COLUMNS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_role' AND COLUMN_NAME = 'name');
SET @ddl_r := IF(COALESCE(@cs_r, '') <> 'utf8mb4',
  'ALTER TABLE sys_role CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci',
  'DO 0');
PREPARE st_r FROM @ddl_r; EXECUTE st_r; DEALLOCATE PREPARE st_r;

SELECT 'STEP1 自愈后 name 列字符集（应为 utf8mb4）' AS step;
SELECT TABLE_NAME, COLUMN_NAME, CHARACTER_SET_NAME
  FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE()
   AND TABLE_NAME IN ('sys_permission', 'sys_role')
   AND COLUMN_NAME = 'name';

-- -----------------------------------------------------------------------------
-- 2. 备份（只留首次快照：INSERT IGNORE 不覆盖，重复执行也不报主键冲突）
--    在 STEP1 之后建，备份表才继承 utf8mb4
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_permission_bak_v27 LIKE sys_permission;
INSERT IGNORE INTO sys_permission_bak_v27 SELECT * FROM sys_permission;
CREATE TABLE IF NOT EXISTS sys_role_bak_v27 LIKE sys_role;
INSERT IGNORE INTO sys_role_bak_v27 SELECT * FROM sys_role;

-- -----------------------------------------------------------------------------
-- 3. 预览：按字节还原双重编码（只读，第 4 步才写库）
--
--    为什么必须换成这个写法：
--      线上权限表里有代码库里没有的权限点（例如「修改」「修改功能」），
--      第 5 步的 CASE 只认 52 个已知 code，这些行命中 ELSE name END 被原样保留，
--      所以上一版跑完"还是乱码"。这里的还原不依赖 code，任意条数都能修。
--
--    原理（mojibake 的逆运算）：
--      CONVERT(name USING latin1)  每个乱码字符退回单字节（MySQL 的 latin1 覆盖
--                                  0x00-0xFF 全部字节，往返无损）
--      CAST(... AS BINARY)         拿到原始字节
--      CONVERT(... USING utf8mb4)  按 UTF-8 重新解码 = 原文
--    例：修改 = E4 BF AE E6 94 B9 → 被读成 ä¿®æ”¹ → 反向还原回 修改
--
--    ★★ 执行前必看：preview 列必须全是正常中文。
--       如果 preview 里出现 ?，说明库里存的是 cp1252 符号（U+201D 这类）而不是
--       U+0094 原始字节，这条路走不通 —— 立即停止，别执行第 4 步，
--       把 id / name / name_hex 三列发我，我按字节生成定点 CASE。
-- -----------------------------------------------------------------------------
SELECT 'STEP3 预览 sys_permission（preview 应全为正常中文）' AS step;
SELECT id, code, name AS current_name, HEX(name) AS name_hex,
       CONVERT(CAST(CONVERT(name USING latin1) AS BINARY) USING utf8mb4) AS preview
  FROM sys_permission
 WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
   AND HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}'
 ORDER BY sort, id;

SELECT 'STEP3 预览 sys_role（preview 应全为正常中文）' AS step;
SELECT id, code, name AS current_name, HEX(name) AS name_hex,
       CONVERT(CAST(CONVERT(name USING latin1) AS BINARY) USING utf8mb4) AS preview
  FROM sys_role
 WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
   AND HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}'
 ORDER BY id;

-- -----------------------------------------------------------------------------
-- 4. 执行还原（表达式与 WHERE 与第 3 步完全一致，跑两遍以覆盖二次污染）
-- -----------------------------------------------------------------------------
UPDATE sys_permission
   SET name = CONVERT(CAST(CONVERT(name USING latin1) AS BINARY) USING utf8mb4)
 WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
   AND HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}';

UPDATE sys_permission
   SET name = CONVERT(CAST(CONVERT(name USING latin1) AS BINARY) USING utf8mb4)
 WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
   AND HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}';

UPDATE sys_role
   SET name = CONVERT(CAST(CONVERT(name USING latin1) AS BINARY) USING utf8mb4)
 WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
   AND HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}';

UPDATE sys_role
   SET name = CONVERT(CAST(CONVERT(name USING latin1) AS BINARY) USING utf8mb4)
 WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
   AND HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}';

SELECT 'STEP4 还原后仍乱码的行（为空=全部修好；只剩 ??? 交给第 5 步）' AS step;
SELECT id, code, name, HEX(name) AS name_hex
  FROM sys_permission
 WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
    OR HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}'
 ORDER BY sort, id;

-- -----------------------------------------------------------------------------
-- 5. 修正权限点名称（52 个已知权限点，按 code 定位，不依赖 id）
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
-- 6. 修正角色名称（角色卡片标题）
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
-- 7. 校验：中文应正常显示，name_hex 里不应再出现 C3 8x~Bx 开头
-- -----------------------------------------------------------------------------
SELECT id, code, name, HEX(name) AS name_hex FROM sys_permission ORDER BY sort, id;
SELECT id, code, name, HEX(name) AS name_hex FROM sys_role ORDER BY id;

-- 如果某些行仍然乱码（例如成了'门店ç®¡ç†'这种半损坏、含中文的），
-- 说明判据没覆盖到，把该行 SELECT 出来的 name_hex 发我，我按字节修。

