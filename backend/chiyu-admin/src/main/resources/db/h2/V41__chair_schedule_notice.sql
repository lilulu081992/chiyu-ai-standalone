-- =============================================================================
-- v41 单机版（H2 文件库）增量升级脚本
-- -----------------------------------------------------------------------------
-- 为什么单独一份：
--   桌面版老用户是「双击升级」，没有人会去手工执行 sql/schema-ops-v41.sql；
--   而 standalone profile 的 spring.sql.init.mode 默认是 never（data.sql 是全量
--   DELETE+INSERT，日常绝不能跑），所以老库不会自动拿到新列。
--   这里用 H2 方言的幂等 DDL 补齐，由 H2AutoUpgradeRunner 在启动时按版本号执行一次。
--
-- 写法约束（改动时务必遵守）：
--   · 只用 `ADD COLUMN IF NOT EXISTS` / `CREATE TABLE IF NOT EXISTS` /
--     `CREATE INDEX IF NOT EXISTS` / `MERGE ... KEY(id)`，保证重复执行无副作用；
--   · 不写存储过程、不写 DELIMITER，分句器按分号切分；
--   · 加列不做 NOT NULL（存量行要有可读默认值），确实需要默认值的写成 DEFAULT；
--   · 本文件只在 H2 上执行。MySQL 私有化部署仍走 sql/schema-ops-v41.sql（手动、幂等）。
-- =============================================================================

-- ---------- 预约：初诊/复诊、预计时长、椅位、排队号 ----------
ALTER TABLE appointment ADD COLUMN IF NOT EXISTS visit_type VARCHAR(16) DEFAULT 'FIRST';
ALTER TABLE appointment ADD COLUMN IF NOT EXISTS est_minutes INT;
ALTER TABLE appointment ADD COLUMN IF NOT EXISTS chair_id BIGINT;
ALTER TABLE appointment ADD COLUMN IF NOT EXISTS queue_no INT;

-- 同店同日排队号唯一；queue_no 为 NULL 时不参与约束，因此存量预约不受影响
CREATE UNIQUE INDEX IF NOT EXISTS uk_appointment_queue
    ON appointment (tenant_id, appoint_date, queue_no);

-- ---------- 排班：椅位与来源模板 ----------
-- 刻意不纳入 uk_shift_slot（唯一键仍是「同医同时段」），椅位冲突只在应用层提示
ALTER TABLE doctor_shift ADD COLUMN IF NOT EXISTS chair_id BIGINT;
ALTER TABLE doctor_shift ADD COLUMN IF NOT EXISTS template_id BIGINT;

-- ---------- 口腔检查：牙周专科指标（可空，不回溯） ----------
ALTER TABLE oral_exam_finding ADD COLUMN IF NOT EXISTS pocket_depth INT;
ALTER TABLE oral_exam_finding ADD COLUMN IF NOT EXISTS mobility TINYINT;
ALTER TABLE oral_exam_finding ADD COLUMN IF NOT EXISTS bleeding TINYINT;
ALTER TABLE oral_exam_finding ADD COLUMN IF NOT EXISTS attachment_loss INT;
ALTER TABLE oral_exam_finding ADD COLUMN IF NOT EXISTS furcation TINYINT;

-- ---------- 技工单：SLA 与成本核算 ----------
-- stage 与 status 并存：status 是物流状态机（不改），stage 是生产节点（不可跳级）
ALTER TABLE denture_order ADD COLUMN IF NOT EXISTS sla_due DATE;
ALTER TABLE denture_order ADD COLUMN IF NOT EXISTS stage VARCHAR(16);
ALTER TABLE denture_order ADD COLUMN IF NOT EXISTS cost_material DECIMAL(10,2) NOT NULL DEFAULT 0;
ALTER TABLE denture_order ADD COLUMN IF NOT EXISTS cost_labor DECIMAL(10,2) NOT NULL DEFAULT 0;

-- ---------- 新表：椅位字典 ----------
CREATE TABLE IF NOT EXISTS chair (
    id         BIGINT       NOT NULL,
    tenant_id  BIGINT       NOT NULL,
    code       VARCHAR(16)  NOT NULL,
    name       VARCHAR(32),
    room       VARCHAR(32),
    status     TINYINT      NOT NULL DEFAULT 1,
    sort_no    INT          NOT NULL DEFAULT 0,
    created_at DATETIME,
    updated_at DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_chair_code UNIQUE (tenant_id, code)
);
CREATE INDEX IF NOT EXISTS idx_chair_status ON chair (tenant_id, status, sort_no);

-- ---------- 新表：排班模板（只做生成器，不参与号源判断） ----------
CREATE TABLE IF NOT EXISTS shift_template (
    id             BIGINT       NOT NULL,
    tenant_id      BIGINT       NOT NULL,
    doctor_id      BIGINT       NOT NULL,
    doctor_name    VARCHAR(64),
    weekday        TINYINT      NOT NULL,
    start_time     VARCHAR(8)   NOT NULL,
    end_time       VARCHAR(8),
    slot_minutes   INT          NOT NULL DEFAULT 30,
    chair_id       BIGINT,
    status         VARCHAR(16)  NOT NULL DEFAULT 'NORMAL',
    effective_from DATE,
    effective_to   DATE,
    remark         VARCHAR(255),
    created_by     VARCHAR(64),
    created_at     DATETIME,
    updated_at     DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_shift_template UNIQUE (tenant_id, doctor_id, weekday, start_time)
);

-- ---------- 新表：预约提醒幂等流水 ----------
CREATE TABLE IF NOT EXISTS appointment_notice (
    id             BIGINT       NOT NULL,
    tenant_id      BIGINT       NOT NULL,
    appointment_id BIGINT       NOT NULL,
    notice_type    VARCHAR(16)  NOT NULL,
    notice_date    DATE         NOT NULL,
    channel        VARCHAR(16),
    status         VARCHAR(16)  NOT NULL,
    detail         VARCHAR(255),
    created_at     DATETIME,
    updated_at     DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_appointment_notice UNIQUE (appointment_id, notice_type)
);
CREATE INDEX IF NOT EXISTS idx_notice_date ON appointment_notice (tenant_id, notice_date);

-- ---------- 权限种子 ----------
-- 老库的 data.sql 不会重跑，三个新权限点必须在这里补，否则新按钮点了就 403
MERGE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) KEY(id) VALUES
(9485, 'ops:schedule:chair',    '椅位管理',     'ACTION', NULL, NULL, NULL, 231, 1),
(9486, 'ops:schedule:template', '排班模板',     'ACTION', NULL, NULL, NULL, 232, 1),
(9487, 'clinic:oralexam:perio', '牙周指标录入', 'ACTION', NULL, NULL, NULL, 233, 1);

MERGE INTO sys_role_permission (id, role_code, perm_code) KEY(id) VALUES
(9408, 'PLATFORM_ADMIN', 'ops:schedule:chair'),
(9409, 'PLATFORM_ADMIN', 'ops:schedule:template'),
(9410, 'PLATFORM_ADMIN', 'clinic:oralexam:perio'),
(9411, 'TENANT_ADMIN',   'ops:schedule:chair'),
(9412, 'TENANT_ADMIN',   'ops:schedule:template'),
(9413, 'TENANT_ADMIN',   'clinic:oralexam:perio'),
(9414, 'STAFF',          'ops:schedule:chair'),
(9415, 'STAFF',          'ops:schedule:template'),
(9416, 'STAFF',          'clinic:oralexam:perio');
