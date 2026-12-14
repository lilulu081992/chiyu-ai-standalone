-- v14：门店积分账户、积分抵扣与手工代金券。执行前请备份。
SET NAMES utf8mb4;

-- 门店自定义积分兑换比例：多少积分抵 1 元，默认 100
ALTER TABLE tenant
    ADD COLUMN points_per_yuan INT NOT NULL DEFAULT 100 AFTER monthly_fee;

-- 账单记录积分抵扣，discount_amount 继续汇总手工优惠 + 代金券 + 积分
ALTER TABLE bill
    ADD COLUMN points_used INT NOT NULL DEFAULT 0 AFTER coupon_claim_id,
    ADD COLUMN points_discount DECIMAL(10,2) NOT NULL DEFAULT 0 AFTER points_used;

-- 门店后台手工发放的代金券不挂活动，需要允许 campaign_id 为空
ALTER TABLE marketing_claim
    MODIFY COLUMN campaign_id BIGINT NULL COMMENT '活动；为空表示门店手工发放';

CREATE TABLE IF NOT EXISTS patient_points (
    id         BIGINT   NOT NULL,
    tenant_id  BIGINT   NOT NULL COMMENT '门店',
    patient_id BIGINT   NOT NULL COMMENT '小程序患者（全局身份）',
    balance    INT      NOT NULL DEFAULT 0 COMMENT '当前积分余额',
    updated_at DATETIME DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_points_tenant_patient (tenant_id, patient_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='门店积分账户';

CREATE TABLE IF NOT EXISTS points_txn (
    id              BIGINT       NOT NULL,
    tenant_id       BIGINT       NOT NULL COMMENT '门店',
    patient_id      BIGINT       NOT NULL COMMENT '小程序患者',
    type            VARCHAR(16)  NOT NULL COMMENT 'GRANT/DEDUCT/REDEEM/RELEASE',
    amount          INT          NOT NULL COMMENT '变动积分（正数）',
    balance_after   INT          NOT NULL COMMENT '变动后余额',
    bill_id         BIGINT       DEFAULT NULL COMMENT '关联收费单',
    operator        VARCHAR(64)  DEFAULT NULL COMMENT '操作人',
    idempotency_key VARCHAR(128) NOT NULL COMMENT '幂等键',
    remark          VARCHAR(255) DEFAULT NULL,
    created_at      DATETIME     DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_points_txn_idem (idempotency_key),
    KEY idx_points_txn_patient (tenant_id, patient_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='积分流水';
