-- =============================================================================
-- 修复 sys_permission.name 的双重编码
--
-- 现象：角色权限页显示 åD'î'à°ae½'ðèâé 之类乱码
-- 原因：这 6 条权限的 UTF-8 字节被当成 Windows-1252 解码后又按 UTF-8 存了一次
--       （写入时连接字符集不是 utf8mb4，或经由 GBK 终端/脚本中转）
-- 写法：用 UNHEX 直接写死正确字节，不依赖连接字符集，重复执行安全（幂等）
-- 执行：docker exec -i chiyu-mysql mysql --default-character-set=utf8mb4 \
--         -uroot -p\$MYSQL_ROOT_PASSWORD chiyu_ai < fix-perm-name-encoding.sql
-- =============================================================================

SET NAMES utf8mb4;

-- 先备份，出问题可回滚：RENAME TABLE sys_permission_bak TO sys_permission;
CREATE TABLE IF NOT EXISTS sys_permission_bak_1209 AS SELECT * FROM sys_permission;

UPDATE sys_permission SET name = CONVERT(UNHEX('E997A8E5BA97E7AEA1E79086') USING utf8mb4) WHERE id = 9443 AND code = 'store:admin';
UPDATE sys_permission SET name = CONVERT(UNHEX('E890A5E99480E6B4BBE58AA8') USING utf8mb4) WHERE id = 9444 AND code = 'marketing:view';
UPDATE sys_permission SET name = CONVERT(UNHEX('E6B4BBE58AA8E7BBB4E68AA4') USING utf8mb4) WHERE id = 9445 AND code = 'marketing:manage';
UPDATE sys_permission SET name = CONVERT(UNHEX('E5B08FE7A88BE5BA8FE8AEBEE7BDAE') USING utf8mb4) WHERE id = 9447 AND code = 'miniapp:view';
UPDATE sys_permission SET name = CONVERT(UNHEX('E5B08FE7A88BE5BA8FE9858DE7BDAE') USING utf8mb4) WHERE id = 9448 AND code = 'miniapp:manage';
UPDATE sys_permission SET name = CONVERT(UNHEX('414920E794A8E9878F') USING utf8mb4) WHERE id = 9449 AND code = 'aiusage:view';

-- 校验：6 行都应为中文，无 ? 或 Latin-1 字符
SELECT id, code, name FROM sys_permission WHERE id BETWEEN 9443 AND 9449 ORDER BY id;
