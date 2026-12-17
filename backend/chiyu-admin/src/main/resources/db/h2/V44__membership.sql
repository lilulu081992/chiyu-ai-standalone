-- =============================================================================
-- v44 单机版（H2 文件库）增量升级脚本：会员等级
-- -----------------------------------------------------------------------------
-- 对应 MySQL 增量脚本 sql/schema-membership-v44.sql。
-- 患者档案加会员快照列（等级、入会时间、累计消费），外加一张等级规则表。
-- 幂等写法同 V41~V43。
-- =============================================================================

-- ---------- 患者档案：会员快照（可空，不回溯既有患者） ----------
ALTER TABLE clinic_patient ADD COLUMN IF NOT EXISTS member_level VARCHAR(32);
ALTER TABLE clinic_patient ADD COLUMN IF NOT EXISTS member_since DATETIME;
ALTER TABLE clinic_patient ADD COLUMN IF NOT EXISTS total_spent DECIMAL(12,2) DEFAULT 0;

-- ---------- 新表：会员等级规则 ----------
CREATE TABLE IF NOT EXISTS membership_rule (
    id               BIGINT        NOT NULL,
    tenant_id        BIGINT        NOT NULL,
    level_code       VARCHAR(32)   NOT NULL,
    level_name       VARCHAR(64)   NOT NULL,
    threshold_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
    discount_rate    DECIMAL(5,4)  NOT NULL DEFAULT 1.0000,
    points_rate      DECIMAL(5,2)  NOT NULL DEFAULT 1.00,
    status           TINYINT       NOT NULL DEFAULT 1,
    sort_no          INT           NOT NULL DEFAULT 0,
    remark           VARCHAR(255),
    created_at       DATETIME,
    updated_at       DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_mr_code UNIQUE (tenant_id, level_code)
);
CREATE INDEX IF NOT EXISTS idx_mr_threshold ON membership_rule (tenant_id, threshold_amount);

-- ---------- 权限种子 ----------
MERGE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) KEY(id) VALUES
(9492, 'clinic:member:view',   '会员等级',     'MENU',   NULL, 'members', 'crown', 87, 1),
(9493, 'clinic:member:manage', '会员规则维护', 'ACTION', NULL, NULL, NULL, 237, 1);

MERGE INTO sys_role_permission (id, role_code, perm_code) KEY(id) VALUES
(9429, 'PLATFORM_ADMIN', 'clinic:member:view'),
(9430, 'PLATFORM_ADMIN', 'clinic:member:manage'),
(9431, 'TENANT_ADMIN',   'clinic:member:view'),
(9432, 'TENANT_ADMIN',   'clinic:member:manage'),
(9433, 'STAFF',          'clinic:member:view');
