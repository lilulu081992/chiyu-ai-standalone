-- =============================================================================
-- v51 单机版（H2 文件库）增量升级脚本：日报推送历史归档
-- -----------------------------------------------------------------------------
-- 对应 MySQL 增量脚本 sql/schema-v51-report-archive.sql。
-- 日报「预览可编辑、推送留档」，历史版本可查。
-- =============================================================================

CREATE TABLE IF NOT EXISTS daily_report_archive (
    id           BIGINT        NOT NULL,
    tenant_id    BIGINT        NOT NULL,
    report_date  DATE          NOT NULL,
    built_text   VARCHAR(65535),
    final_text   VARCHAR(65535),
    edited       INT           DEFAULT 0,
    push_status  VARCHAR(32),
    push_detail  VARCHAR(255),
    pushed_at    TIMESTAMP     DEFAULT NULL,
    created_at   TIMESTAMP     DEFAULT NULL,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_dra_tenant_date ON daily_report_archive (tenant_id, report_date);
