-- =============================================================================
-- v46 单机版（H2 文件库）增量升级脚本：影像 AI 推理与纠错闭环
-- -----------------------------------------------------------------------------
-- 对应 MySQL 增量脚本 sql/schema-imaging-ai-v46.sql。
-- 单机版默认不接影像 AI 边车（application-common.yml 里 base-url 留空即关闭），
-- 但表结构要先补齐：不补的话，影像页一打开就查不到模型表而报错。
-- =============================================================================

-- ---------- 新表：影像模型 ----------
CREATE TABLE IF NOT EXISTS imaging_model (
    id            BIGINT       NOT NULL,
    tenant_id     BIGINT       NOT NULL,
    model_code    VARCHAR(64)  NOT NULL,
    model_name    VARCHAR(128) NOT NULL,
    version       VARCHAR(32)  NOT NULL,
    modality      VARCHAR(32)  NOT NULL DEFAULT 'PANORAMIC',
    endpoint_path VARCHAR(255),
    config_json   TEXT,
    status        TINYINT      NOT NULL DEFAULT 1,
    remark        VARCHAR(255),
    created_at    DATETIME,
    updated_at    DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_im_code UNIQUE (tenant_id, model_code, version)
);
CREATE INDEX IF NOT EXISTS idx_im_modality ON imaging_model (tenant_id, modality, status);

-- ---------- 新表：推理记录 ----------
CREATE TABLE IF NOT EXISTS imaging_ai_inference (
    id            BIGINT       NOT NULL,
    tenant_id     BIGINT       NOT NULL,
    study_id      BIGINT       NOT NULL,
    model_id      BIGINT,
    model_code    VARCHAR(64),
    model_version VARCHAR(32),
    status        VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    findings_json TEXT,
    confidence    DECIMAL(5,4),
    latency_ms    INT,
    error_code    VARCHAR(64),
    error_message VARCHAR(255),
    operator      VARCHAR(64),
    created_at    DATETIME,
    finished_at   DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_iai_study ON imaging_ai_inference (tenant_id, study_id, created_at);
CREATE INDEX IF NOT EXISTS idx_iai_status ON imaging_ai_inference (tenant_id, status);

-- ---------- 新表：人工纠错留痕 ----------
CREATE TABLE IF NOT EXISTS imaging_correction (
    id           BIGINT       NOT NULL,
    tenant_id    BIGINT       NOT NULL,
    inference_id BIGINT       NOT NULL,
    study_id     BIGINT       NOT NULL,
    before_json  TEXT,
    after_json   TEXT         NOT NULL,
    reason       VARCHAR(255),
    operator     VARCHAR(64),
    created_at   DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_ic_inference ON imaging_correction (tenant_id, inference_id, created_at);

-- ---------- 新表：训练集导出样本 ----------
CREATE TABLE IF NOT EXISTS imaging_train_sample (
    id            BIGINT       NOT NULL,
    tenant_id     BIGINT       NOT NULL,
    study_id      BIGINT       NOT NULL,
    inference_id  BIGINT       NOT NULL,
    correction_id BIGINT,
    snapshot_json TEXT         NOT NULL,
    note          VARCHAR(255),
    exported_by   VARCHAR(64),
    exported_at   DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_its_study ON imaging_train_sample (tenant_id, study_id);
CREATE INDEX IF NOT EXISTS idx_its_inference ON imaging_train_sample (tenant_id, inference_id);

-- ---------- 权限种子 ----------
MERGE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) KEY(id) VALUES
(9494, 'clinic:imaging:ai:export', '影像 AI 训练集导出', 'ACTION', NULL, NULL, NULL, 238, 1);

MERGE INTO sys_role_permission (id, role_code, perm_code) KEY(id) VALUES
(9434, 'PLATFORM_ADMIN', 'clinic:imaging:ai:export'),
(9435, 'TENANT_ADMIN',   'clinic:imaging:ai:export');
