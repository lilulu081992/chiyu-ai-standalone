-- =============================================================================
-- 菜单名乱码最小修复（直接粘进 Navicat / DBeaver / mysql 命令行执行）
-- 适用：菜单名显示成 ä¿®æ”¹（= 修改）、ä¿®æ”¹åŠŸèƒ½（= 修改功能）这类
-- 原理：UTF-8 字节被按 latin1 读了一遍，反向解码一次即可还原
-- 不依赖 code：线上有代码库里没有的权限点（如「修改」）也能修
-- =============================================================================

SET NAMES utf8mb4;


-- ① 预览（只读，不改数据）。看 fixed 列是不是正常中文。
SELECT id, code, name AS now_name,
       CONVERT(CAST(CONVERT(name USING latin1) AS BINARY) USING utf8mb4) AS fixed
  FROM sys_permission
 WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
 ORDER BY sort, id;

-- ★ fixed 列全是正常中文 → 继续往下跑
-- ★ fixed 列出现 ?        → 停下！说明库里存的是 cp1252 符号而不是原始字节，
--                            这条路会毁数据。把 id / name / HEX(name) 发我，
--                            我按字节写定点 UPDATE


-- ② 备份（只建一次，重复执行不覆盖首次快照）
CREATE TABLE IF NOT EXISTS sys_permission_bak_mini LIKE sys_permission;
INSERT IGNORE INTO sys_permission_bak_mini SELECT * FROM sys_permission;
CREATE TABLE IF NOT EXISTS sys_role_bak_mini LIKE sys_role;
INSERT IGNORE INTO sys_role_bak_mini SELECT * FROM sys_role;


-- ③ 修菜单名
UPDATE sys_permission
   SET name = CONVERT(CAST(CONVERT(name USING latin1) AS BINARY) USING utf8mb4)
 WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
   AND HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}';


-- ④ 修角色名（角色卡片标题）
UPDATE sys_role
   SET name = CONVERT(CAST(CONVERT(name USING latin1) AS BINARY) USING utf8mb4)
 WHERE HEX(name) REGEXP 'C3[89AB][0-9A-F]{2}'
   AND HEX(name) NOT REGEXP 'E[4-9][89AB][0-9A-F]{2}';


-- ⑤ 验收：应全是正常中文
SELECT id, code, name FROM sys_permission ORDER BY sort, id;
SELECT id, code, name FROM sys_role ORDER BY id;


-- ⑥ 万一修坏了，回滚
-- UPDATE sys_permission p JOIN sys_permission_bak_mini b ON b.id = p.id SET p.name = b.name;
-- UPDATE sys_role       p JOIN sys_role_bak_mini       b ON b.id = p.id SET p.name = b.name;
