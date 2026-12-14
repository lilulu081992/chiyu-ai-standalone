-- v11：商户模块订阅（AI 接听/外呼、门诊、营销等）
-- 说明：ALTER TABLE 只需执行一次；其余语句可重复执行。
-- 执行后由平台在「商户详情 → 订阅与菜单权限」中按合同调整。

-- MySQL 8 没有 ADD COLUMN IF NOT EXISTS，用 information_schema 判一次，让整份脚本可重复执行
-- 客户端字符集必须显式声明：默认 latin1 时中文会被双重编码存坏，
-- 表现为页面显示 åD'î'à°ae½'ðèâé 之类乱码（修复见 fix-perm-name-encoding.sql）
SET NAMES utf8mb4;

SET @has_plan_code := (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'merchant' AND column_name = 'plan_code'
);
SET @ddl := IF(@has_plan_code = 0,
    'ALTER TABLE merchant ADD COLUMN plan_code VARCHAR(32) NOT NULL DEFAULT ''PRO'' AFTER store_quota',
    'DO 0');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS merchant_module (
    id           BIGINT       NOT NULL,
    merchant_id  BIGINT       NOT NULL,
    module_code  VARCHAR(32)  NOT NULL,
    status       TINYINT      NOT NULL DEFAULT 1,
    updated_at   DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_merchant_module UNIQUE (merchant_id, module_code)
);

-- 存量商户默认全模块开通，避免升级后菜单突然消失
-- ★ 种子 id 用「当前最大 id + 行号」分配，不要用 m.id * 10：
--   线上 id 是 19 位雪花（约 2.1e18），乘 10 直接溢出 BIGINT 上限（9.2e18），
--   迁移会在 snowflake 商户上报 1690 out of range，而小的演示 id 反而不会暴露。
SET @mm_base := (SELECT COALESCE(MAX(id), 0) FROM merchant_module);
INSERT INTO merchant_module (id, merchant_id, module_code, status, updated_at)
SELECT @mm_base + ROW_NUMBER() OVER (ORDER BY m.id, n.seq), m.id, n.code, 1, NOW()
FROM merchant m
JOIN (
    SELECT 1 AS seq, 'base' AS code
    UNION ALL SELECT 2, 'kb'
    UNION ALL SELECT 3, 'ai_inbound'
    UNION ALL SELECT 4, 'ai_outbound'
    UNION ALL SELECT 5, 'clinic'
    UNION ALL SELECT 6, 'marketing'
) n
WHERE NOT EXISTS (
    SELECT 1 FROM merchant_module mm
    WHERE mm.merchant_id = m.id AND mm.module_code = n.code
);
