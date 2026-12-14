-- v13：代金券实例、账单抵扣与核销记录。执行前请备份。
SET NAMES utf8mb4;

ALTER TABLE marketing_campaign
    ADD COLUMN min_spend DECIMAL(10,2) NOT NULL DEFAULT 0 AFTER reward_threshold,
    ADD COLUMN valid_days INT NOT NULL DEFAULT 30 AFTER min_spend;

ALTER TABLE marketing_claim
    ADD COLUMN min_spend DECIMAL(10,2) NOT NULL DEFAULT 0 AFTER status,
    ADD COLUMN valid_from DATETIME NULL AFTER min_spend,
    ADD COLUMN valid_to DATETIME NULL AFTER valid_from,
    ADD COLUMN bill_id BIGINT NULL AFTER valid_to,
    ADD COLUMN redeem_amount DECIMAL(10,2) NULL AFTER bill_id,
    ADD COLUMN used_by VARCHAR(64) NULL AFTER redeem_amount,
    ADD COLUMN used_at DATETIME NULL AFTER used_by;

UPDATE marketing_campaign SET min_spend = 200.00, valid_days = 30
WHERE code = 'NEW-STORE-2026' AND reward_type = 'COUPON';

-- 存量已领取代金券按活动规则补齐；新领取时由后端固化到券实例。
UPDATE marketing_claim c
JOIN marketing_campaign m ON m.id = c.campaign_id
SET c.min_spend = COALESCE(m.min_spend, 0),
    c.valid_from = COALESCE(c.valid_from, c.created_at),
    c.valid_to = COALESCE(c.valid_to, DATE_ADD(c.created_at, INTERVAL COALESCE(m.valid_days, 30) DAY))
WHERE c.reward_type = 'COUPON';

CREATE UNIQUE INDEX uk_claim_reward_code ON marketing_claim (tenant_id, reward_code);
CREATE INDEX idx_claim_bill ON marketing_claim (bill_id);

ALTER TABLE bill
    ADD COLUMN coupon_discount DECIMAL(10,2) NOT NULL DEFAULT 0 AFTER discount_amount,
    ADD COLUMN coupon_claim_id BIGINT NULL AFTER coupon_discount;

CREATE TABLE IF NOT EXISTS coupon_redeem_log (
    id              BIGINT        NOT NULL,
    tenant_id       BIGINT        NOT NULL,
    claim_id        BIGINT        NOT NULL,
    bill_id         BIGINT        NULL,
    action          VARCHAR(16)   NOT NULL,
    amount          DECIMAL(10,2) NOT NULL DEFAULT 0,
    operator        VARCHAR(64)   NULL,
    idempotency_key VARCHAR(128)  NOT NULL,
    remark          VARCHAR(255)  NULL,
    created_at      DATETIME      NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_coupon_log_idem (idempotency_key),
    KEY idx_coupon_log_claim (claim_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='代金券核销记录';
