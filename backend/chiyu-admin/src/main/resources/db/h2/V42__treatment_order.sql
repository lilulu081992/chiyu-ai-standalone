-- =============================================================================
-- v42 单机版（H2 文件库）增量升级脚本：处置单 / 处置明细 + 技耗分离
-- -----------------------------------------------------------------------------
-- 对应 MySQL 增量脚本 sql/schema-treatment-order-v42.sql。
-- 桌面版老用户不会手工跑 sql 脚本，所以这里用 H2 方言的幂等 DDL 补齐，
-- 由 H2AutoUpgradeRunner 在启动时按文件名顺序执行一次。
--
-- 写法约束：只用 ADD COLUMN IF NOT EXISTS / CREATE TABLE IF NOT EXISTS /
-- CREATE INDEX IF NOT EXISTS / MERGE ... KEY(id)；不写存储过程、不加 NOT NULL
-- （存量行需要有可读默认值）；分句器按分号切分。
-- =============================================================================

-- ---------- bill：收费单可回溯到处置单 ----------
ALTER TABLE bill ADD COLUMN IF NOT EXISTS order_id BIGINT DEFAULT NULL;
CREATE INDEX IF NOT EXISTS idx_bill_order ON bill (tenant_id, order_id);

-- ---------- bill_item / charge_item：技耗拆分口径 ----------
ALTER TABLE bill_item ADD COLUMN IF NOT EXISTS item_kind VARCHAR(16) DEFAULT NULL;
ALTER TABLE bill_item ADD COLUMN IF NOT EXISTS tech_fee DECIMAL(10,2) DEFAULT 0;
ALTER TABLE bill_item ADD COLUMN IF NOT EXISTS material_fee DECIMAL(10,2) DEFAULT 0;

ALTER TABLE charge_item ADD COLUMN IF NOT EXISTS item_kind VARCHAR(16) DEFAULT NULL;
ALTER TABLE charge_item ADD COLUMN IF NOT EXISTS tech_fee DECIMAL(12,2) DEFAULT 0;
ALTER TABLE charge_item ADD COLUMN IF NOT EXISTS material_fee DECIMAL(12,2) DEFAULT 0;

-- ---------- 新表：处置单头 ----------
CREATE TABLE IF NOT EXISTS treatment_order (
    id                BIGINT        NOT NULL,
    tenant_id         BIGINT        NOT NULL,
    clinic_patient_id BIGINT        NOT NULL,
    visit_id          BIGINT        DEFAULT NULL,
    order_no          VARCHAR(32)   NOT NULL,
    title             VARCHAR(128),
    doctor_id         BIGINT        DEFAULT NULL,
    doctor_name       VARCHAR(64),
    status            VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    total_amount      DECIMAL(12,2) NOT NULL DEFAULT 0,
    tech_amount       DECIMAL(12,2) NOT NULL DEFAULT 0,
    material_amount   DECIMAL(12,2) NOT NULL DEFAULT 0,
    discount_amount   DECIMAL(12,2) NOT NULL DEFAULT 0,
    receivable        DECIMAL(12,2) NOT NULL DEFAULT 0,
    bill_id           BIGINT        DEFAULT NULL,
    source            VARCHAR(20)   NOT NULL DEFAULT 'MANUAL',
    remark            VARCHAR(500),
    created_by        VARCHAR(64),
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_to_no UNIQUE (tenant_id, order_no)
);
CREATE INDEX IF NOT EXISTS idx_to_tenant_patient ON treatment_order (tenant_id, clinic_patient_id, status);
CREATE INDEX IF NOT EXISTS idx_to_bill ON treatment_order (tenant_id, bill_id);
CREATE INDEX IF NOT EXISTS idx_to_created ON treatment_order (tenant_id, created_at);

-- ---------- 新表：处置明细 ----------
CREATE TABLE IF NOT EXISTS treatment_record (
    id              BIGINT        NOT NULL,
    tenant_id       BIGINT        NOT NULL,
    order_id        BIGINT        NOT NULL,
    seq             INT           NOT NULL,
    tooth_code      VARCHAR(4),
    charge_item_id  BIGINT        DEFAULT NULL,
    item_code       VARCHAR(32),
    item_name       VARCHAR(128)  NOT NULL,
    item_kind       VARCHAR(16)   NOT NULL DEFAULT 'SERVICE',
    category        VARCHAR(64),
    billing_unit    VARCHAR(16),
    insurance_type  VARCHAR(16),
    standard_price  DECIMAL(12,2) NOT NULL DEFAULT 0,
    quantity        DECIMAL(10,2) NOT NULL DEFAULT 1,
    unit_price      DECIMAL(12,2) NOT NULL DEFAULT 0,
    tech_fee        DECIMAL(12,2) NOT NULL DEFAULT 0,
    material_fee    DECIMAL(12,2) NOT NULL DEFAULT 0,
    amount          DECIMAL(12,2) NOT NULL DEFAULT 0,
    executor_id     BIGINT        DEFAULT NULL,
    executor_name   VARCHAR(64),
    executed_at     DATETIME,
    remark          VARCHAR(255),
    created_at      DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_tr_order_seq UNIQUE (order_id, seq)
);
CREATE INDEX IF NOT EXISTS idx_tr_order ON treatment_record (order_id);
CREATE INDEX IF NOT EXISTS idx_tr_tooth ON treatment_record (tenant_id, tooth_code);
CREATE INDEX IF NOT EXISTS idx_tr_charge ON treatment_record (tenant_id, charge_item_id);

-- ---------- 权限种子 ----------
-- 老库的 data.sql 不会重跑，新权限点必须在这里补，否则新菜单点了就 403
MERGE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) KEY(id) VALUES
(9488, 'clinic:treatment:view',   '处置单',             'MENU',   NULL, 'treatments', 'clipboard', 93, 1),
(9489, 'clinic:treatment:manage', '处置单（开单/收费）', 'ACTION', NULL, NULL, NULL, 234, 1);

MERGE INTO sys_role_permission (id, role_code, perm_code) KEY(id) VALUES
(9417, 'PLATFORM_ADMIN', 'clinic:treatment:view'),
(9418, 'PLATFORM_ADMIN', 'clinic:treatment:manage'),
(9419, 'TENANT_ADMIN',   'clinic:treatment:view'),
(9420, 'TENANT_ADMIN',   'clinic:treatment:manage'),
(9421, 'STAFF',          'clinic:treatment:view'),
(9422, 'STAFF',          'clinic:treatment:manage');
