-- v12：门店级订阅与 AI 电话计量（MySQL 8）
-- 执行前请备份。除 ALTER 外均按"可重复执行"设计。
-- 计费单位从"商户"下沉到"门店"：merchant_module 保留历史，新逻辑只读 tenant_module。

-- 客户端字符集必须显式声明：默认 latin1 时中文会被双重编码存坏，
-- 表现为页面显示 åD'î'à°ae½'ðèâé 之类乱码（修复见 fix-perm-name-encoding.sql）
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS tenant_subscription (
    id                    BIGINT        NOT NULL,
    tenant_id             BIGINT        NOT NULL,
    sku_code              VARCHAR(32)   NOT NULL,
    monthly_fee           DECIMAL(10,2) NOT NULL DEFAULT 0,
    ai_minutes_included   INT           NOT NULL DEFAULT 0,
    ai_overage_price      DECIMAL(6,2)  NOT NULL DEFAULT 0,
    ai_minutes_cap        INT           NOT NULL DEFAULT 0,
    outbound_minutes_cap  INT           NOT NULL DEFAULT 0,
    service_start         DATE          NULL,
    service_end           DATE          NULL,
    status                TINYINT       NOT NULL DEFAULT 1,
    auto_renew            TINYINT       NOT NULL DEFAULT 1,
    created_at            DATETIME      NULL,
    updated_at            DATETIME      NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_subscription (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='门店订阅';

CREATE TABLE IF NOT EXISTS tenant_module (
    id           BIGINT      NOT NULL,
    tenant_id    BIGINT      NOT NULL,
    module_code  VARCHAR(32) NOT NULL,
    status       TINYINT     NOT NULL DEFAULT 1,
    updated_at   DATETIME    NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_module (tenant_id, module_code),
    KEY idx_tenant_module_tenant (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='门店订阅模块';

CREATE TABLE IF NOT EXISTS ai_usage_ledger (
    id                BIGINT       NOT NULL,
    tenant_id         BIGINT       NOT NULL,
    provider_call_id  VARCHAR(128) NOT NULL,
    direction         TINYINT      NOT NULL DEFAULT 1,
    answered_at       DATETIME     NULL,
    ended_at          DATETIME     NULL,
    billable_seconds  INT          NOT NULL DEFAULT 0,
    excluded_reason   VARCHAR(32)  NULL,
    created_at        DATETIME     NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_ledger_call (provider_call_id),
    KEY idx_ai_ledger_tenant_time (tenant_id, answered_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='AI 通话计费流水';

CREATE TABLE IF NOT EXISTS ai_usage_monthly (
    id                BIGINT        NOT NULL,
    tenant_id         BIGINT        NOT NULL,
    stat_month        VARCHAR(16)   NOT NULL,
    inbound_seconds   BIGINT        NOT NULL DEFAULT 0,
    outbound_seconds  BIGINT        NOT NULL DEFAULT 0,
    billable_seconds  BIGINT        NOT NULL DEFAULT 0,
    included_seconds  BIGINT        NOT NULL DEFAULT 0,
    overage_seconds   BIGINT        NOT NULL DEFAULT 0,
    overage_amount    DECIMAL(10,2) NOT NULL DEFAULT 0,
    status            VARCHAR(16)   NOT NULL DEFAULT 'NORMAL',
    updated_at        DATETIME      NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_monthly (tenant_id, stat_month)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='AI 月度汇总';

CREATE TABLE IF NOT EXISTS subscription_invoice (
    id            BIGINT        NOT NULL,
    tenant_id     BIGINT        NOT NULL,
    invoice_month VARCHAR(16)   NOT NULL,
    monthly_fee   DECIMAL(10,2) NOT NULL DEFAULT 0,
    ai_fee        DECIMAL(10,2) NOT NULL DEFAULT 0,
    total_amount  DECIMAL(10,2) NOT NULL DEFAULT 0,
    status        VARCHAR(16)   NOT NULL DEFAULT 'UNPAID',
    due_date      DATE          NULL,
    paid_at       DATETIME      NULL,
    created_at    DATETIME      NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_invoice_tenant_month (tenant_id, invoice_month)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='门店订阅账单';

-- 小程序权限点
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status)
SELECT 9447, 'miniapp:view', '小程序设置', 'MENU', NULL, 'miniapp', 'mobile', 45, 1
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE code = 'miniapp:view');
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status)
SELECT 9448, 'miniapp:manage', '小程序配置', 'ACTION', NULL, NULL, NULL, 295, 1
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE code = 'miniapp:manage');

INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9341, 'PLATFORM_ADMIN', 'miniapp:view' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_role_permission WHERE role_code='PLATFORM_ADMIN' AND perm_code='miniapp:view');
INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9342, 'PLATFORM_ADMIN', 'miniapp:manage' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_role_permission WHERE role_code='PLATFORM_ADMIN' AND perm_code='miniapp:manage');
INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9343, 'TENANT_ADMIN', 'miniapp:view' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_role_permission WHERE role_code='TENANT_ADMIN' AND perm_code='miniapp:view');
INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9344, 'TENANT_ADMIN', 'miniapp:manage' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_role_permission WHERE role_code='TENANT_ADMIN' AND perm_code='miniapp:manage');
INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9345, 'STAFF', 'miniapp:view' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_role_permission WHERE role_code='STAFF' AND perm_code='miniapp:view');

-- AI 用量菜单（平台专属）
-- 前端菜单可见性 = 「有权限点」且「后端下发了 path 相同的菜单项」，
-- path 必须写成前端 data-page 的值 aiUsage，大小写一致，否则菜单命中不了路径、页面打不开。
INSERT INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status)
SELECT 9449, 'aiusage:view', 'AI 用量', 'MENU', NULL, 'aiUsage', 'chart', 13, 1
WHERE NOT EXISTS (SELECT 1 FROM sys_permission WHERE code = 'aiusage:view');
INSERT INTO sys_role_permission (id, role_code, perm_code)
SELECT 9346, 'PLATFORM_ADMIN', 'aiusage:view' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_role_permission WHERE role_code='PLATFORM_ADMIN' AND perm_code='aiusage:view');

-- 存量模块从商户复制到其全部门店
-- ★ 种子 id 一律用「当前最大 id + 行号」，不要用 t.id * 100：
--   线上 id 是 19 位雪花（约 2.1e18），乘 100 溢出 BIGINT 上限，迁移会报 1690。
SET @tm_base := (SELECT COALESCE(MAX(id), 0) FROM tenant_module);
INSERT INTO tenant_module (id, tenant_id, module_code, status, updated_at)
SELECT @tm_base + ROW_NUMBER() OVER (ORDER BY t.id, mm.module_code),
       t.id, mm.module_code, 1, NOW()
FROM tenant t
JOIN merchant_module mm ON mm.merchant_id = t.merchant_id AND mm.status = 1
WHERE NOT EXISTS (
    SELECT 1 FROM tenant_module tm WHERE tm.tenant_id = t.id AND tm.module_code = mm.module_code
);

-- 买了营销活动的门店补齐小程序模块（营销依赖小程序）
SET @tm_base2 := (SELECT COALESCE(MAX(id), 0) FROM tenant_module);
INSERT INTO tenant_module (id, tenant_id, module_code, status, updated_at)
SELECT @tm_base2 + ROW_NUMBER() OVER (ORDER BY t.id), t.id, 'miniapp', 1, NOW()
FROM tenant t
WHERE EXISTS (SELECT 1 FROM tenant_module tm WHERE tm.tenant_id = t.id AND tm.module_code = 'marketing')
  AND NOT EXISTS (SELECT 1 FROM tenant_module tm WHERE tm.tenant_id = t.id AND tm.module_code = 'miniapp');

-- 存量门店默认「增长 + AI 电话」600 元/店/月，运营再按合同调整
SET @ts_base := (SELECT COALESCE(MAX(id), 0) FROM tenant_subscription);
INSERT INTO tenant_subscription (id, tenant_id, sku_code, monthly_fee, ai_minutes_included,
                                 ai_overage_price, ai_minutes_cap, outbound_minutes_cap,
                                 service_start, service_end, status, auto_renew, created_at, updated_at)
SELECT @ts_base + ROW_NUMBER() OVER (ORDER BY t.id), t.id, 'GROWTH_AI', 600.00, 500, 0.35, 1000, 300,
       m.service_start, m.service_end, 1, 1, NOW(), NOW()
FROM tenant t
JOIN merchant m ON m.id = t.merchant_id
WHERE NOT EXISTS (SELECT 1 FROM tenant_subscription ts WHERE ts.tenant_id = t.id);
