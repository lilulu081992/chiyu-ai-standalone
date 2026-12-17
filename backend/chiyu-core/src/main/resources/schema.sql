-- 齿语 AI 数据库结构 v3（服务代运营版 + 商户账号体系）
-- 兼容 H2(MODE=MySQL) 与 MySQL 8。避免使用 JSON 等两类数据库差异较大的类型。
--
-- v3 相对 v2 的变化：
--   1. 新增 merchant（商户）：合同主体，持有服务期与门店数上限；tenant 增加 merchant_id
--   2. 新增账号权限四表：sys_user / sys_user_tenant / sys_role / sys_role_permission
--      - sys_user 不带 tenant_id：一个账号可管多家门店，平台账号跨全部商户
--      - sys_user_tenant 表达"某人能管哪些门店、在其中是什么角色"，支持连锁场景
--   3. tenant 仍是门店语义（一个门店一个租户 = 一个公布号码），租户隔离逻辑不变

-- ==================== 商户（合同主体） ====================
CREATE TABLE IF NOT EXISTS merchant (
    id               BIGINT       NOT NULL,
    code             VARCHAR(32)  NOT NULL,
    name             VARCHAR(128) NOT NULL,
    contact_name     VARCHAR(64),
    contact_phone    VARCHAR(32),
    status           TINYINT      NOT NULL DEFAULT 1,
    service_start    DATE,
    service_end      DATE,
    store_quota      INT          NOT NULL DEFAULT 3,
    plan_code        VARCHAR(32)  NOT NULL DEFAULT 'PRO',
    remark           VARCHAR(255),
    created_at       DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_merchant_code UNIQUE (code)
);

-- 商户订阅的模块（菜单与接口的付费开关，按商户生效，作用于旗下全部门店）
CREATE TABLE IF NOT EXISTS merchant_module (
    id           BIGINT       NOT NULL,
    merchant_id  BIGINT       NOT NULL,
    module_code  VARCHAR(32)  NOT NULL,
    status       TINYINT      NOT NULL DEFAULT 1,
    updated_at   DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_merchant_module UNIQUE (merchant_id, module_code)
);

-- ==================== 门店（租户隔离单元） ====================
CREATE TABLE IF NOT EXISTS tenant (
    id               BIGINT       NOT NULL,
    merchant_id      BIGINT,
    name             VARCHAR(128) NOT NULL,
    status           TINYINT      NOT NULL DEFAULT 1,
    contact_name     VARCHAR(64),
    contact_phone    VARCHAR(32),
    public_phone     VARCHAR(32),
    transfer_number  VARCHAR(32),
    transfer_enabled TINYINT      NOT NULL DEFAULT 0,
    business_hours   VARCHAR(255),
    address          VARCHAR(255),
    parking          VARCHAR(255),
    monthly_fee      DECIMAL(10, 2),
    -- 积分抵扣换算：多少积分抵 1 元，门店可自定义
    points_per_yuan  INT          NOT NULL DEFAULT 100,
    -- 好友通过分享首次进入时给推荐人的积分，为空按 100 处理
    share_reward_points INT       NOT NULL DEFAULT 100,
    PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS service_item (
    id         BIGINT        NOT NULL,
    tenant_id  BIGINT        NOT NULL,
    code       VARCHAR(64)   NOT NULL,
    name       VARCHAR(128)  NOT NULL,
    category   VARCHAR(64),
    alias      VARCHAR(255),
    price_min  DECIMAL(10, 2),
    price_max  DECIMAL(10, 2),
    price_unit VARCHAR(32),
    status     TINYINT       NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    CONSTRAINT uk_service_item_code UNIQUE (tenant_id, code)
);

CREATE TABLE IF NOT EXISTS doctor (
    id             BIGINT       NOT NULL,
    tenant_id      BIGINT       NOT NULL,
    code           VARCHAR(32),
    name           VARCHAR(64)  NOT NULL,
    title          VARCHAR(64),
    specialty      VARCHAR(255),
    schedule_days  VARCHAR(32),
    schedule_slots VARCHAR(255),
    his_doctor_id  VARCHAR(128),
    status         TINYINT      NOT NULL DEFAULT 1,
    PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS call_session (
    id              BIGINT      NOT NULL,
    tenant_id       BIGINT      NOT NULL,
    call_id         VARCHAR(128),
    caller_masked   VARCHAR(32),
    caller_hmac     VARCHAR(128),
    direction       TINYINT     NOT NULL DEFAULT 1,
    status          VARCHAR(32),
    start_time      DATETIME,
    end_time        DATETIME,
    duration_sec    INT,
    intent_primary  VARCHAR(64),
    appointment_id  BIGINT,
    transfer_reason VARCHAR(128),
    fallback_level  VARCHAR(8),
    summary         VARCHAR(1000),
    created_at      DATETIME,
    PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS call_turn (
    id                BIGINT        NOT NULL,
    tenant_id         BIGINT        NOT NULL,
    session_id        BIGINT        NOT NULL,
    seq               INT           NOT NULL,
    role              TINYINT       NOT NULL,
    asr_text          VARCHAR(2000),
    asr_confidence    DECIMAL(4, 3),
    intent            VARCHAR(64),
    intent_confidence DECIMAL(4, 3),
    tts_text          VARCHAR(2000),
    reply_source      VARCHAR(32),
    latency_ms        INT,
    created_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_turn_session_seq UNIQUE (session_id, seq)
);

CREATE TABLE IF NOT EXISTS call_slot (
    id               BIGINT       NOT NULL,
    tenant_id        BIGINT       NOT NULL,
    session_id       BIGINT       NOT NULL,
    slot_name        VARCHAR(64)  NOT NULL,
    slot_value       VARCHAR(255),
    normalized_value VARCHAR(255),
    confidence       DECIMAL(4, 3),
    confirmed        TINYINT      NOT NULL DEFAULT 0,
    updated_at       DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_slot_session_name UNIQUE (session_id, slot_name)
);

-- ==================== v5：患者（微信小程序用户） ====================
-- 患者是跨门店的全局身份，不带 tenant_id，不参与租户插件过滤。
-- 手机号保留脱敏值与明文：脱敏值对外展示，明文仅供后台关联档案、建档使用。
CREATE TABLE IF NOT EXISTS patient (
    id            BIGINT       NOT NULL,
    open_id       VARCHAR(64)  NOT NULL,
    union_id      VARCHAR(64),
    phone_masked  VARCHAR(32),
    phone         VARCHAR(32),
    nickname      VARCHAR(64),
    avatar_url    VARCHAR(512),
    status        TINYINT      NOT NULL DEFAULT 1,
    last_login_at DATETIME,
    created_at    DATETIME,
    updated_at    DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_patient_open_id UNIQUE (open_id)
);
CREATE INDEX IF NOT EXISTS idx_patient_phone ON patient (phone);

CREATE TABLE IF NOT EXISTS marketing_campaign (
    id                BIGINT       NOT NULL,
    tenant_id         BIGINT       NOT NULL,
    code              VARCHAR(64)  NOT NULL,
    title             VARCHAR(128) NOT NULL,
    subtitle          VARCHAR(255),
    description       VARCHAR(1000),
    reward_type       VARCHAR(16)  NOT NULL,
    reward_name       VARCHAR(64)  NOT NULL,
    reward_value      INT          NOT NULL,
    reward_threshold  VARCHAR(128),
    min_spend         DECIMAL(10,2) NOT NULL DEFAULT 0,
    valid_days        INT           NOT NULL DEFAULT 30,
    total_stock       INT          NOT NULL DEFAULT 0,
    claimed_count     INT          NOT NULL DEFAULT 0,
    start_at          DATETIME,
    end_at            DATETIME,
    status            TINYINT      NOT NULL DEFAULT 1,
    created_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_campaign_code UNIQUE (tenant_id, code)
);

CREATE TABLE IF NOT EXISTS marketing_claim (
    id             BIGINT       NOT NULL,
    tenant_id      BIGINT       NOT NULL,
    -- 为空表示门店后台手工发放，不挂具体活动
    campaign_id    BIGINT       DEFAULT NULL,
    patient_id     BIGINT       NOT NULL,
    patient_name   VARCHAR(64),
    phone_masked   VARCHAR(32),
    source         VARCHAR(16),
    referrer       VARCHAR(64),
    campaign_title VARCHAR(128),
    store_name     VARCHAR(128),
    reward_type    VARCHAR(16),
    reward_name    VARCHAR(64),
    reward_value   INT,
    reward_unit    VARCHAR(16),
    reward_code    VARCHAR(64),
    status         VARCHAR(16),
    min_spend      DECIMAL(10,2) NOT NULL DEFAULT 0,
    valid_from     DATETIME,
    valid_to       DATETIME,
    bill_id        BIGINT,
    redeem_amount  DECIMAL(10,2),
    used_by        VARCHAR(64),
    used_at        DATETIME,
    created_at     DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_campaign_claim UNIQUE (tenant_id, campaign_id, patient_id),
    CONSTRAINT uk_claim_reward_code UNIQUE (tenant_id, reward_code)
);

CREATE INDEX IF NOT EXISTS idx_campaign_tenant_status ON marketing_campaign (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_claim_patient_time ON marketing_claim (patient_id, created_at);
CREATE INDEX IF NOT EXISTS idx_claim_bill ON marketing_claim (bill_id);

CREATE TABLE IF NOT EXISTS coupon_redeem_log (
    id              BIGINT        NOT NULL,
    tenant_id       BIGINT        NOT NULL,
    claim_id        BIGINT        NOT NULL,
    bill_id         BIGINT,
    action          VARCHAR(16)   NOT NULL,
    amount          DECIMAL(10,2) NOT NULL DEFAULT 0,
    operator        VARCHAR(64),
    idempotency_key VARCHAR(128)  NOT NULL,
    remark          VARCHAR(255),
    created_at      DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_coupon_log_idem UNIQUE (idempotency_key)
);
CREATE INDEX IF NOT EXISTS idx_coupon_log_claim ON coupon_redeem_log (claim_id, created_at);

-- 门店积分账户：按门店 + 小程序患者维度记账，余额是流水的汇总缓存
CREATE TABLE IF NOT EXISTS patient_points (
    id          BIGINT      NOT NULL,
    tenant_id   BIGINT      NOT NULL,
    patient_id  BIGINT      NOT NULL,
    balance     INT         NOT NULL DEFAULT 0,
    updated_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_points_tenant_patient UNIQUE (tenant_id, patient_id)
);

-- 积分流水：GRANT 赠送 / SHARE 分享奖励 / CAMPAIGN 活动奖励 / RELEASE 作废返还（增加）
--           DEDUCT 手工扣减 / REDEEM 收费抵扣（减少）。见 PointsTxnType 枚举
CREATE TABLE IF NOT EXISTS points_txn (
    id              BIGINT       NOT NULL,
    tenant_id       BIGINT       NOT NULL,
    patient_id      BIGINT       NOT NULL,
    type            VARCHAR(16)  NOT NULL,
    amount          INT          NOT NULL,
    balance_after   INT          NOT NULL,
    bill_id         BIGINT       DEFAULT NULL,
    operator        VARCHAR(64),
    idempotency_key VARCHAR(128) NOT NULL,
    remark          VARCHAR(255),
    created_at      DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_points_txn_idem UNIQUE (idempotency_key)
);
CREATE INDEX IF NOT EXISTS idx_points_txn_patient ON points_txn (tenant_id, patient_id, created_at);


CREATE TABLE IF NOT EXISTS appointment (
    id                   BIGINT       NOT NULL,
    tenant_id            BIGINT       NOT NULL,
    session_id           BIGINT,
    patient_id           BIGINT,
    patient_name         VARCHAR(64),
    patient_phone_masked VARCHAR(32),
    doctor_id            BIGINT,
    service_item_id      BIGINT,
    service_name         VARCHAR(100),
    appoint_date         DATE,
    appoint_time         VARCHAR(16),
    idempotency_key      VARCHAR(128) NOT NULL,
    status               VARCHAR(32),
    fail_reason          VARCHAR(255),
    notified             TINYINT      NOT NULL DEFAULT 0,
    -- v41：初诊/复诊、预计时长、椅位、排队号（均可空，旧行读出为 FIRST / NULL）
    visit_type           VARCHAR(16)  DEFAULT 'FIRST',
    est_minutes          INT,
    chair_id             BIGINT,
    queue_no             INT,
    created_at           DATETIME,
    updated_at           DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_appointment_idem UNIQUE (tenant_id, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_appoint_patient ON appointment (tenant_id, patient_id, appoint_date);

-- v41 叫号：同店同日排队号唯一。queue_no 为 NULL 时不受约束（MySQL 与 H2 均按「NULL 互不相等」处理），
-- 因此存量预约不受影响，只有真正叫过号的单据才纳入唯一性校验，并发重号由数据库兜底。
CREATE UNIQUE INDEX IF NOT EXISTS uk_appointment_queue
    ON appointment (tenant_id, appoint_date, queue_no);

CREATE TABLE IF NOT EXISTS usage_record (
    id                BIGINT      NOT NULL,
    tenant_id         BIGINT      NOT NULL,
    stat_month        VARCHAR(16) NOT NULL,
    call_count        INT         NOT NULL DEFAULT 0,
    ai_handled_count  INT         NOT NULL DEFAULT 0,
    appointment_count INT         NOT NULL DEFAULT 0,
    transfer_count    INT         NOT NULL DEFAULT 0,
    duration_sec      BIGINT      NOT NULL DEFAULT 0,
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_usage_tenant_month UNIQUE (tenant_id, stat_month)
);

CREATE TABLE IF NOT EXISTS fallback_event (
    id         BIGINT       NOT NULL,
    tenant_id  BIGINT       NOT NULL,
    level      VARCHAR(8)   NOT NULL,
    dependency VARCHAR(32),
    reason     VARCHAR(255),
    action     VARCHAR(128),
    created_at DATETIME,
    PRIMARY KEY (id)
);

-- ==================== 账号与权限 ====================
-- 账号不带 tenant_id：一个账号可管多家门店（连锁场景），平台账号可跨全部商户。
-- 因此 sys_user 不参与 MyBatis-Plus 租户插件过滤，所有查询必须显式带条件。
CREATE TABLE IF NOT EXISTS sys_user (
    id                   BIGINT       NOT NULL,
    username             VARCHAR(64)  NOT NULL,
    password_hash        VARCHAR(255) NOT NULL,
    display_name         VARCHAR(64),
    phone                VARCHAR(32),
    user_type            VARCHAR(16)  NOT NULL,
    status               TINYINT      NOT NULL DEFAULT 1,
    must_change_password TINYINT      NOT NULL DEFAULT 0,
    fail_count           INT          NOT NULL DEFAULT 0,
    locked_until         DATETIME,
    last_login_at        DATETIME,
    session_id           VARCHAR(64),
    created_at           DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_user_username UNIQUE (username)
);

-- 某账号可管哪些门店、在其中担任什么角色
CREATE TABLE IF NOT EXISTS sys_user_tenant (
    id         BIGINT      NOT NULL,
    user_id    BIGINT      NOT NULL,
    tenant_id  BIGINT      NOT NULL,
    role_code  VARCHAR(32) NOT NULL,
    doctor_id  BIGINT      DEFAULT NULL,
    status     TINYINT     NOT NULL DEFAULT 1,
    created_at DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_user_tenant UNIQUE (user_id, tenant_id)
);

CREATE TABLE IF NOT EXISTS sys_role (
    id         BIGINT      NOT NULL,
    code       VARCHAR(32) NOT NULL,
    name       VARCHAR(64) NOT NULL,
    scope      VARCHAR(16) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_role_code UNIQUE (code)
);

CREATE TABLE IF NOT EXISTS sys_role_permission (
    id         BIGINT      NOT NULL,
    role_code  VARCHAR(32) NOT NULL,
    perm_code  VARCHAR(64) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_role_perm UNIQUE (role_code, perm_code)
);

CREATE INDEX IF NOT EXISTS idx_user_tenant_user ON sys_user_tenant (user_id);
CREATE INDEX IF NOT EXISTS idx_tenant_merchant ON tenant (merchant_id);

-- ==================== v4：菜单权限点 ====================
-- 一个权限点既可能是"菜单"（前端渲染导航），也可能是"操作"（按钮/接口）。
-- 角色与权限点的关系复用 sys_role_permission，不重复建表。
CREATE TABLE IF NOT EXISTS sys_permission (
    id          BIGINT      NOT NULL,
    code        VARCHAR(64) NOT NULL,
    name        VARCHAR(64) NOT NULL,
    type        VARCHAR(16) NOT NULL DEFAULT 'MENU',
    parent_code VARCHAR(64),
    path        VARCHAR(128),
    icon        VARCHAR(64),
    sort        INT         NOT NULL DEFAULT 0,
    status      TINYINT     NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_perm_code UNIQUE (code)
);

-- ==================== v4：本地知识库 ====================
-- 商户呼入时，结构化数据（价格/排班/门店信息）答不了的，先查这里，命中才回答。
-- 硬规则：答案里若出现金额，必须与 service_item 一致，否则拒绝回答转人工——
-- 知识库是运营手写的，容易出现"改了价目表忘了改话术"的过期价格。
CREATE TABLE IF NOT EXISTS kb_article (
    id          BIGINT       NOT NULL,
    tenant_id   BIGINT       NOT NULL,
    category    VARCHAR(64),
    question    VARCHAR(255) NOT NULL,
    answer      VARCHAR(2000) NOT NULL,
    keywords    VARCHAR(500),
    priority    INT          NOT NULL DEFAULT 0,
    status      TINYINT      NOT NULL DEFAULT 1,
    hit_count   INT          NOT NULL DEFAULT 0,
    last_hit_at DATETIME,
    source      VARCHAR(16),
    created_by  VARCHAR(64),
    created_at  DATETIME,
    updated_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_kb_tenant_question UNIQUE (tenant_id, question)
);

-- ==================== v4：操作审计日志 ====================
-- 谁、何时、对谁、做了什么、成败、耗时、IP。
-- tenant_id 可为空（平台级动作），因此本表不参与租户插件过滤，查询需显式带条件。
CREATE TABLE IF NOT EXISTS audit_log (
    id            BIGINT       NOT NULL,
    tenant_id     BIGINT,
    operator_id   BIGINT,
    operator_name VARCHAR(64),
    action        VARCHAR(64)  NOT NULL,
    target_type   VARCHAR(32),
    target_id     VARCHAR(64),
    detail        VARCHAR(1000),
    result        VARCHAR(16),
    error_msg     VARCHAR(500),
    ip            VARCHAR(64),
    duration_ms   INT,
    created_at    DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_audit_tenant_time ON audit_log (tenant_id, created_at);
CREATE INDEX IF NOT EXISTS idx_audit_action_time ON audit_log (action, created_at);

-- ==================== v6 门诊诊疗闭环（独立设计，按门店隔离） ====================
-- 设计要点：
--   1. 复用 v5 的 patient 作为"微信身份"（全局表，跨门店），门诊档案另建 clinic_patient，
--      通过 patient_id 关联。同一个微信用户在 A/B 两家门店各有独立档案，互不串数据。
--   2. 以下 8 张表全部带 tenant_id，由 MybatisPlusConfig 的租户插件自动追加条件。
--   3. 金额一律 DECIMAL，Java 侧用 BigDecimal，禁止 double 累加。

CREATE TABLE IF NOT EXISTS clinic_patient (
    id               BIGINT       NOT NULL,
    tenant_id        BIGINT       NOT NULL,
    patient_id       BIGINT       DEFAULT NULL,
    chart_no         VARCHAR(32)  NOT NULL,
    name             VARCHAR(64)  NOT NULL,
    phone            VARCHAR(32),
    phone_masked     VARCHAR(32),
    sex              VARCHAR(8),
    birthday         DATE,
    id_card_masked   VARCHAR(32),
    address          VARCHAR(255),
    allergy_history  VARCHAR(500),
    medication_history VARCHAR(500),
    past_history     VARCHAR(500),
    source           VARCHAR(32),
    referrer         VARCHAR(64),
    tags             VARCHAR(255),
    patient_group    VARCHAR(64),
    member_level     VARCHAR(32),
    member_since     DATETIME,
    total_spent      DECIMAL(12,2) NOT NULL DEFAULT 0,
    remark           VARCHAR(500),
    merged_into      BIGINT       DEFAULT NULL,
    deleted          TINYINT      NOT NULL DEFAULT 0,
    status           TINYINT      NOT NULL DEFAULT 1,
    created_by       VARCHAR(64),
    created_at       DATETIME,
    updated_at       DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_cp_chart_no UNIQUE (tenant_id, chart_no)
);
CREATE INDEX IF NOT EXISTS idx_cp_tenant_name ON clinic_patient (tenant_id, name);
CREATE INDEX IF NOT EXISTS idx_cp_tenant_phone ON clinic_patient (tenant_id, phone_masked);

CREATE TABLE IF NOT EXISTS clinic_tag (
    id          BIGINT      NOT NULL,
    tenant_id   BIGINT      NOT NULL,
    name        VARCHAR(32) NOT NULL,
    color       VARCHAR(16),
    sort_no     INT         NOT NULL DEFAULT 0,
    status      TINYINT     NOT NULL DEFAULT 1,
    created_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_ct_name UNIQUE (tenant_id, name)
);

CREATE TABLE IF NOT EXISTS clinic_visit (
    id                BIGINT      NOT NULL,
    tenant_id         BIGINT      NOT NULL,
    clinic_patient_id BIGINT      NOT NULL,
    appointment_id    BIGINT      DEFAULT NULL,
    visit_date        DATE        NOT NULL,
    doctor_id         BIGINT      DEFAULT NULL,
    doctor_name       VARCHAR(64),
    room              VARCHAR(32),
    queue_no          INT         DEFAULT NULL,
    priority          VARCHAR(16) NOT NULL DEFAULT 'NORMAL',
    called_at         DATETIME,
    called_by         VARCHAR(64),
    skip_count        INT         NOT NULL DEFAULT 0,
    status            VARCHAR(20) NOT NULL DEFAULT 'WAITING',
    check_in_at       DATETIME,
    start_at          DATETIME,
    end_at            DATETIME,
    remark            VARCHAR(255),
    created_by        VARCHAR(64),
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_cv_queue UNIQUE (tenant_id, visit_date, queue_no)
);
CREATE INDEX IF NOT EXISTS idx_cv_tenant_date ON clinic_visit (tenant_id, visit_date);

CREATE TABLE IF NOT EXISTS medical_record (
    id                BIGINT       NOT NULL,
    tenant_id         BIGINT       NOT NULL,
    clinic_patient_id BIGINT       NOT NULL,
    visit_id          BIGINT       DEFAULT NULL,
    record_no         VARCHAR(32)  NOT NULL,
    visit_date        DATE,
    doctor_id         BIGINT       DEFAULT NULL,
    doctor_name       VARCHAR(64),
    chief_complaint   VARCHAR(500),
    present_illness   VARCHAR(1000),
    oral_exam         VARCHAR(1000),
    diagnosis         VARCHAR(500),
    treatment         VARCHAR(1000),
    advice            VARCHAR(1000),
    -- 本次病历涉及牙位的冗余展示串（如 36,37,46），由子表派生，便于列表一眼看到患牙
    tooth_positions   VARCHAR(200),
    status            VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',
    finalized_at      DATETIME,
    finalized_by      VARCHAR(64),
    created_by        VARCHAR(64),
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_mr_no UNIQUE (tenant_id, record_no)
);
CREATE INDEX IF NOT EXISTS idx_mr_tenant_patient ON medical_record (tenant_id, clinic_patient_id);

-- 病历牙位：一颗牙一行。牙位用 FDI 编码（恒牙 11-48，乳牙 51-85），
-- 拆分存子表而不是塞一个字符串，是为了能回答「36 号牙这些年做过什么」。
CREATE TABLE IF NOT EXISTS medical_record_tooth (
    id              BIGINT      NOT NULL,
    tenant_id       BIGINT      NOT NULL,
    record_id       BIGINT      NOT NULL,
    tooth_code      VARCHAR(4)  NOT NULL,
    tooth_condition VARCHAR(32),
    note            VARCHAR(200),
    created_at      DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_mrt_record_tooth UNIQUE (record_id, tooth_code)
);
CREATE INDEX IF NOT EXISTS idx_mrt_tenant_tooth ON medical_record_tooth (tenant_id, tooth_code);

-- 影像资料：片子存文件系统，库里只存索引。record_id 为空表示挂在患者档案上。
-- 病历定稿后正文锁定，但影像允许补传（当天忘拍、后来补片是常态）。
CREATE TABLE IF NOT EXISTS record_attachment (
    id                BIGINT       NOT NULL,
    tenant_id         BIGINT       NOT NULL,
    clinic_patient_id BIGINT       NOT NULL,
    record_id         BIGINT       DEFAULT NULL,
    category          VARCHAR(20)  NOT NULL DEFAULT 'OTHER',
    file_name         VARCHAR(200) NOT NULL,
    content_type      VARCHAR(100) NOT NULL,
    size_bytes        BIGINT       NOT NULL DEFAULT 0,
    storage_key       VARCHAR(255) NOT NULL,
    sha256            CHAR(64),
    uploaded_by       VARCHAR(64),
    uploaded_at       DATETIME,
    deleted           TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_ra_storage UNIQUE (storage_key)
);
CREATE INDEX IF NOT EXISTS idx_ra_tenant_patient ON record_attachment (tenant_id, clinic_patient_id, deleted);
CREATE INDEX IF NOT EXISTS idx_ra_record ON record_attachment (record_id);

CREATE TABLE IF NOT EXISTS medical_record_item (
    id              BIGINT        NOT NULL,
    tenant_id       BIGINT        NOT NULL,
    record_id       BIGINT        NOT NULL,
    service_item_id BIGINT        DEFAULT NULL,
    charge_item_id  BIGINT        DEFAULT NULL,
    item_code       VARCHAR(32)   DEFAULT NULL,
    billing_unit    VARCHAR(16)   DEFAULT NULL,
    insurance_type  VARCHAR(16)   DEFAULT NULL,
    standard_price  DECIMAL(10,2) NOT NULL DEFAULT 0,
    item_name       VARCHAR(128)  NOT NULL,
    quantity        DECIMAL(10,2) NOT NULL DEFAULT 1,
    unit_price      DECIMAL(10,2) NOT NULL DEFAULT 0,
    amount          DECIMAL(10,2) NOT NULL DEFAULT 0,
    remark          VARCHAR(255),
    created_at      DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_mri_record ON medical_record_item (record_id);

CREATE TABLE IF NOT EXISTS bill (
    id                BIGINT        NOT NULL,
    tenant_id         BIGINT        NOT NULL,
    bill_no           VARCHAR(32)   NOT NULL,
    clinic_patient_id BIGINT        NOT NULL,
    record_id         BIGINT        DEFAULT NULL,
    order_id          BIGINT        DEFAULT NULL,
    total_amount      DECIMAL(10,2) NOT NULL DEFAULT 0,
    discount_amount   DECIMAL(10,2) NOT NULL DEFAULT 0,
    coupon_discount   DECIMAL(10,2) NOT NULL DEFAULT 0,
    coupon_claim_id   BIGINT        DEFAULT NULL,
    points_used       INT           NOT NULL DEFAULT 0,
    points_discount   DECIMAL(10,2) NOT NULL DEFAULT 0,
    receivable        DECIMAL(10,2) NOT NULL DEFAULT 0,
    paid_amount       DECIMAL(10,2) NOT NULL DEFAULT 0,
    refunded_amount   DECIMAL(10,2) NOT NULL DEFAULT 0,
    status            VARCHAR(20)   NOT NULL DEFAULT 'UNPAID',
    remark            VARCHAR(255),
    created_by        VARCHAR(64),
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_bill_no UNIQUE (tenant_id, bill_no)
);
CREATE INDEX IF NOT EXISTS idx_bill_tenant_status ON bill (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_bill_order ON bill (tenant_id, order_id);

CREATE TABLE IF NOT EXISTS bill_item (
    id              BIGINT        NOT NULL,
    tenant_id       BIGINT        NOT NULL,
    bill_id         BIGINT        NOT NULL,
    charge_item_id  BIGINT        DEFAULT NULL,
    item_code       VARCHAR(32)   DEFAULT NULL,
    category        VARCHAR(64)   DEFAULT NULL,
    billing_unit    VARCHAR(16)   DEFAULT NULL,
    insurance_type  VARCHAR(16)   DEFAULT NULL,
    standard_price  DECIMAL(10,2) NOT NULL DEFAULT 0,
    manual_item     TINYINT       NOT NULL DEFAULT 0,
    item_name   VARCHAR(128)  NOT NULL,
    quantity    DECIMAL(10,2) NOT NULL DEFAULT 1,
    unit_price  DECIMAL(10,2) NOT NULL DEFAULT 0,
    amount      DECIMAL(10,2) NOT NULL DEFAULT 0,
    item_kind   VARCHAR(16)   DEFAULT NULL,
    tech_fee    DECIMAL(10,2) NOT NULL DEFAULT 0,
    material_fee DECIMAL(10,2) NOT NULL DEFAULT 0,
    source      VARCHAR(20)   NOT NULL DEFAULT 'MANUAL',
    created_at  DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_bi_bill ON bill_item (bill_id);

CREATE TABLE IF NOT EXISTS payment (
    id          BIGINT        NOT NULL,
    tenant_id   BIGINT        NOT NULL,
    bill_id     BIGINT        NOT NULL,
    direction   VARCHAR(8)    NOT NULL,
    amount      DECIMAL(10,2) NOT NULL,
    method      VARCHAR(20),
    trade_no    VARCHAR(64),
    operator    VARCHAR(64),
    occurred_at DATETIME,
    remark      VARCHAR(255),
    created_at  DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_pay_bill ON payment (bill_id);

-- ============================================================
-- v7 门诊运营增强：排班与改约、回访随访、预交与对账、库房耗材
-- 全部带 tenant_id，自动纳入租户插件隔离。
-- ============================================================

CREATE TABLE IF NOT EXISTS doctor_shift (
    id            BIGINT        NOT NULL,
    tenant_id     BIGINT        NOT NULL,
    doctor_id     BIGINT        NOT NULL,
    doctor_name   VARCHAR(64),
    shift_date    DATE          NOT NULL,
    start_time    VARCHAR(8)    NOT NULL,
    end_time      VARCHAR(8),
    slot_minutes  INT           DEFAULT 30,
    status        VARCHAR(16)   NOT NULL DEFAULT 'NORMAL',
    reason        VARCHAR(255),
    -- v41：椅位与生成来源模板。刻意不纳入唯一键——uk_shift_slot 已保证「同医同时段唯一」，
    -- 纳入椅位会放宽约束引发双订；椅位冲突仅在应用层做前置提示。
    chair_id      BIGINT,
    template_id   BIGINT,
    created_by    VARCHAR(64),
    created_at    DATETIME,
    updated_at    DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_shift_slot UNIQUE (tenant_id, doctor_id, shift_date, start_time)
);
CREATE INDEX IF NOT EXISTS idx_shift_date ON doctor_shift (tenant_id, shift_date);

CREATE TABLE IF NOT EXISTS appointment_log (
    id             BIGINT       NOT NULL,
    tenant_id      BIGINT       NOT NULL,
    appointment_id BIGINT       NOT NULL,
    action         VARCHAR(20)  NOT NULL,
    from_date      DATE,
    from_time      VARCHAR(8),
    to_date        DATE,
    to_time        VARCHAR(8),
    reason         VARCHAR(255),
    operator       VARCHAR(64),
    created_at     DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_appt_log ON appointment_log (appointment_id);

CREATE TABLE IF NOT EXISTS follow_up_rule (
    id              BIGINT       NOT NULL,
    tenant_id       BIGINT       NOT NULL,
    project_keyword VARCHAR(128) NOT NULL,
    offset_days     INT          NOT NULL DEFAULT 0,
    channel         VARCHAR(20)  DEFAULT 'PHONE',
    template        VARCHAR(500),
    status          TINYINT      DEFAULT 1,
    created_at      DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_fu_rule UNIQUE (tenant_id, project_keyword)
);

CREATE TABLE IF NOT EXISTS follow_up_task (
    id                BIGINT        NOT NULL,
    tenant_id         BIGINT        NOT NULL,
    clinic_patient_id BIGINT        NOT NULL,
    patient_name      VARCHAR(64),
    phone_masked      VARCHAR(32),
    visit_id          BIGINT,
    project_name      VARCHAR(128),
    due_date          DATE          NOT NULL,
    type              VARCHAR(20)   DEFAULT 'POSTOP',
    channel           VARCHAR(20)   DEFAULT 'PHONE',
    assignee          VARCHAR(64),
    status            VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    result            VARCHAR(1000),
    remark            VARCHAR(500),
    completed_at      DATETIME,
    source_key        VARCHAR(128),
    created_by        VARCHAR(64),
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_fu_source UNIQUE (tenant_id, source_key)
);
CREATE INDEX IF NOT EXISTS idx_fu_due ON follow_up_task (tenant_id, status, due_date);

CREATE TABLE IF NOT EXISTS patient_account (
    id                BIGINT        NOT NULL,
    tenant_id         BIGINT        NOT NULL,
    clinic_patient_id BIGINT        NOT NULL,
    balance           DECIMAL(12,2) NOT NULL DEFAULT 0,
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_pa_patient UNIQUE (tenant_id, clinic_patient_id)
);

CREATE TABLE IF NOT EXISTS account_txn (
    id                BIGINT        NOT NULL,
    tenant_id         BIGINT        NOT NULL,
    account_id        BIGINT        NOT NULL,
    clinic_patient_id BIGINT        NOT NULL,
    type              VARCHAR(16)   NOT NULL,
    amount            DECIMAL(12,2) NOT NULL,
    balance_after     DECIMAL(12,2) NOT NULL,
    bill_id           BIGINT,
    method            VARCHAR(20),
    operator          VARCHAR(64),
    remark            VARCHAR(255),
    created_at        DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_at_account ON account_txn (account_id);

CREATE TABLE IF NOT EXISTS inventory_item (
    id            BIGINT        NOT NULL,
    tenant_id     BIGINT        NOT NULL,
    sku           VARCHAR(64)   NOT NULL,
    name          VARCHAR(128)  NOT NULL,
    category      VARCHAR(64),
    spec          VARCHAR(128),
    unit          VARCHAR(16),
    safety_stock  DECIMAL(12,2) DEFAULT 0,
    status        TINYINT       DEFAULT 1,
    created_at    DATETIME,
    updated_at    DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_inv_sku UNIQUE (tenant_id, sku)
);

CREATE TABLE IF NOT EXISTS inventory_batch (
    id           BIGINT        NOT NULL,
    tenant_id    BIGINT        NOT NULL,
    item_id      BIGINT        NOT NULL,
    batch_no     VARCHAR(64)   NOT NULL,
    quantity     DECIMAL(12,2) NOT NULL DEFAULT 0,
    unit_cost    DECIMAL(12,2) DEFAULT 0,
    expiry_date  DATE,
    created_at   DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_inv_batch UNIQUE (tenant_id, item_id, batch_no)
);
CREATE INDEX IF NOT EXISTS idx_inv_batch_exp ON inventory_batch (tenant_id, expiry_date);

CREATE TABLE IF NOT EXISTS inventory_txn (
    id          BIGINT        NOT NULL,
    tenant_id   BIGINT        NOT NULL,
    item_id     BIGINT        NOT NULL,
    batch_id    BIGINT,
    type        VARCHAR(12)   NOT NULL,
    quantity    DECIMAL(12,2) NOT NULL,
    before_qty  DECIMAL(12,2),
    after_qty   DECIMAL(12,2),
    operator    VARCHAR(64),
    remark      VARCHAR(255),
    created_at  DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_inv_txn_item ON inventory_txn (item_id);

-- v8 使用反馈：商户提交、平台运营回复
CREATE TABLE IF NOT EXISTS feedback (
    id          BIGINT        NOT NULL,
    tenant_id   BIGINT        NOT NULL,
    user_id     BIGINT,
    user_name   VARCHAR(64),
    category    VARCHAR(32)   DEFAULT '其他',
    content     VARCHAR(2000) NOT NULL,
    contact     VARCHAR(64),
    status      VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    reply       VARCHAR(2000),
    replied_by  VARCHAR(64),
    replied_at  DATETIME,
    created_at  DATETIME,
    updated_at  DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_feedback_tenant ON feedback (tenant_id, created_at);
CREATE INDEX IF NOT EXISTS idx_feedback_status ON feedback (status, created_at);

-- ==================== v12 门店订阅与 AI 电话计量 ====================
-- 计费单位是门店（tenant），不是商户：同一合同下不同门店可以买不同套餐。
-- merchant.service_start/end 仍是合同期；门店可用期 = min(合同期, 订阅期)。

CREATE TABLE IF NOT EXISTS tenant_subscription (
    id                    BIGINT        NOT NULL,
    tenant_id             BIGINT        NOT NULL,
    sku_code              VARCHAR(32)   NOT NULL,
    monthly_fee           DECIMAL(10,2) NOT NULL DEFAULT 0,
    ai_minutes_included   INT           NOT NULL DEFAULT 0,
    ai_overage_price      DECIMAL(6,2)  NOT NULL DEFAULT 0,
    ai_minutes_cap        INT           NOT NULL DEFAULT 0,
    outbound_minutes_cap  INT           NOT NULL DEFAULT 0,
    service_start         DATE,
    service_end           DATE,
    status                TINYINT       NOT NULL DEFAULT 1,
    auto_renew            TINYINT       NOT NULL DEFAULT 1,
    created_at            DATETIME,
    updated_at            DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_tenant_subscription UNIQUE (tenant_id)
);

CREATE TABLE IF NOT EXISTS tenant_module (
    id           BIGINT       NOT NULL,
    tenant_id    BIGINT       NOT NULL,
    module_code  VARCHAR(32)  NOT NULL,
    status       TINYINT      NOT NULL DEFAULT 1,
    updated_at   DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_tenant_module UNIQUE (tenant_id, module_code)
);
CREATE INDEX IF NOT EXISTS idx_tenant_module_tenant ON tenant_module (tenant_id);

-- AI 通话计费流水：按话单号幂等，转人工后不再累计
CREATE TABLE IF NOT EXISTS ai_usage_ledger (
    id                BIGINT       NOT NULL,
    tenant_id         BIGINT       NOT NULL,
    provider_call_id  VARCHAR(128) NOT NULL,
    direction         TINYINT      NOT NULL DEFAULT 1,
    answered_at       DATETIME,
    ended_at          DATETIME,
    billable_seconds  INT          NOT NULL DEFAULT 0,
    excluded_reason   VARCHAR(32),
    created_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_ai_ledger_call UNIQUE (provider_call_id)
);
CREATE INDEX IF NOT EXISTS idx_ai_ledger_tenant_time ON ai_usage_ledger (tenant_id, answered_at);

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
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_ai_monthly UNIQUE (tenant_id, stat_month)
);

CREATE TABLE IF NOT EXISTS subscription_invoice (
    id            BIGINT        NOT NULL,
    tenant_id     BIGINT        NOT NULL,
    invoice_month VARCHAR(16)   NOT NULL,
    monthly_fee   DECIMAL(10,2) NOT NULL DEFAULT 0,
    ai_fee        DECIMAL(10,2) NOT NULL DEFAULT 0,
    total_amount  DECIMAL(10,2) NOT NULL DEFAULT 0,
    status        VARCHAR(16)   NOT NULL DEFAULT 'UNPAID',
    due_date      DATE,
    paid_at       DATETIME,
    created_at    DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_invoice_tenant_month UNIQUE (tenant_id, invoice_month)
);

-- ==================== v19 治疗计划（种植 / 正畸 / 多阶段疗程） ====================
-- 一份方案 = 阶段 × 处置项目 + 分期收款。四张表全部带 tenant_id，由租户插件自动隔离。
-- 金额站：项目行 amount = quantity × unit_price 由服务端算；方案 total_amount 由明细汇总；
-- 已收金额只认核销到 bill 的收款计划，不让前端传汇总数字。
CREATE TABLE IF NOT EXISTS treatment_plan (
    id                BIGINT        NOT NULL,
    tenant_id         BIGINT        NOT NULL,
    clinic_patient_id BIGINT        NOT NULL,
    plan_no           VARCHAR(32)   NOT NULL,
    title             VARCHAR(128)  NOT NULL,
    diagnosis         VARCHAR(500),
    doctor_id         BIGINT        DEFAULT NULL,
    doctor_name       VARCHAR(64),
    start_date        DATE,
    end_date          DATE,
    tooth_positions   VARCHAR(200),
    status            VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    total_amount      DECIMAL(12,2) NOT NULL DEFAULT 0,
    paid_amount       DECIMAL(12,2) NOT NULL DEFAULT 0,
    remark            VARCHAR(500),
    created_by        VARCHAR(64),
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_tp_no UNIQUE (tenant_id, plan_no)
);
CREATE INDEX IF NOT EXISTS idx_tp_tenant_patient ON treatment_plan (tenant_id, clinic_patient_id, status);

CREATE TABLE IF NOT EXISTS treatment_plan_stage (
    id           BIGINT       NOT NULL,
    tenant_id    BIGINT       NOT NULL,
    plan_id      BIGINT       NOT NULL,
    seq          INT          NOT NULL,
    name         VARCHAR(128) NOT NULL,
    planned_date DATE,
    status       VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    remark       VARCHAR(255),
    completed_at DATETIME,
    created_at   DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_tps_plan_seq UNIQUE (plan_id, seq)
);
CREATE INDEX IF NOT EXISTS idx_tps_plan ON treatment_plan_stage (plan_id);

CREATE TABLE IF NOT EXISTS treatment_plan_item (
    id          BIGINT        NOT NULL,
    tenant_id   BIGINT        NOT NULL,
    plan_id     BIGINT        NOT NULL,
    stage_id    BIGINT        NOT NULL,
    item_name   VARCHAR(128)  NOT NULL,
    tooth_code  VARCHAR(4),
    quantity    DECIMAL(10,2) NOT NULL DEFAULT 1,
    unit_price  DECIMAL(10,2) NOT NULL DEFAULT 0,
    amount      DECIMAL(12,2) NOT NULL DEFAULT 0,
    remark      VARCHAR(255),
    created_at  DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_tpi_plan ON treatment_plan_item (plan_id);
CREATE INDEX IF NOT EXISTS idx_tpi_tooth ON treatment_plan_item (tenant_id, tooth_code);

CREATE TABLE IF NOT EXISTS treatment_plan_payment (
    id          BIGINT        NOT NULL,
    tenant_id   BIGINT        NOT NULL,
    plan_id     BIGINT        NOT NULL,
    seq         INT           NOT NULL,
    name        VARCHAR(128)  NOT NULL,
    due_date    DATE,
    amount      DECIMAL(12,2) NOT NULL DEFAULT 0,
    status      VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    paid_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
    paid_at     DATETIME,
    bill_id     BIGINT        DEFAULT NULL,
    remark      VARCHAR(255),
    created_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_tpp_plan_seq UNIQUE (plan_id, seq)
);
CREATE INDEX IF NOT EXISTS idx_tpp_plan ON treatment_plan_payment (plan_id);
CREATE INDEX IF NOT EXISTS idx_tpp_bill ON treatment_plan_payment (tenant_id, bill_id);

-- ==================== v21 分享短链与邀请奖励 ====================
-- 一条短链 = 一位推荐人 + 一家门店；短码同时用于 /s/{code} 短链与小程序码 scene=r={code}
CREATE TABLE IF NOT EXISTS share_link (
    id          BIGINT       NOT NULL,
    tenant_id   BIGINT       NOT NULL,
    patient_id  BIGINT       NOT NULL,
    code        VARCHAR(16)  NOT NULL,
    status      VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    visit_count INT          NOT NULL DEFAULT 0,
    expire_at   DATETIME,
    created_at  DATETIME,
    updated_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_share_link_code UNIQUE (code)
);
CREATE INDEX IF NOT EXISTS idx_share_link_owner ON share_link (tenant_id, patient_id, status);

-- 同一好友在同一门店只能给一位推荐人发一次奖励，唯一键即防刷闸门
CREATE TABLE IF NOT EXISTS share_reward (
    id          BIGINT      NOT NULL,
    tenant_id   BIGINT      NOT NULL,
    referrer_id BIGINT      NOT NULL,
    invitee_id  BIGINT      NOT NULL,
    link_code   VARCHAR(16),
    points      INT         NOT NULL,
    created_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_share_reward_invitee UNIQUE (tenant_id, invitee_id)
);
CREATE INDEX IF NOT EXISTS idx_share_reward_referrer ON share_reward (tenant_id, referrer_id, created_at);

-- ==================== v22 口腔专科检查与知情同意 ====================
-- 参考单店版 DentOS：口腔检查按「主表 + 逐牙发现」拆分，
-- 健康等级与下次复查独立成字段，便于随访与统计复用。
CREATE TABLE IF NOT EXISTS oral_exam (
    id                BIGINT      NOT NULL,
    tenant_id         BIGINT      NOT NULL,
    clinic_patient_id BIGINT      NOT NULL,
    exam_date         DATE        NOT NULL,
    doctor_id         BIGINT,
    doctor_name       VARCHAR(64),
    health_level      VARCHAR(16) NOT NULL,
    next_followup     DATE,
    note              VARCHAR(500),
    created_by        VARCHAR(64),
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_oral_exam_patient ON oral_exam (tenant_id, clinic_patient_id, exam_date);

CREATE TABLE IF NOT EXISTS oral_exam_finding (
    id           BIGINT       NOT NULL,
    tenant_id    BIGINT       NOT NULL,
    exam_id      BIGINT       NOT NULL,
    tooth_code   VARCHAR(4)   NOT NULL,
    symptom      VARCHAR(200) NOT NULL,
    severity     VARCHAR(16),
    suggest_time VARCHAR(64),
    note         VARCHAR(200),
    -- v41 牙周专科指标（均可空：旧记录不回溯，风险指数由读时按口径计算，不落冗余列）
    pocket_depth    INT      COMMENT '牙周袋深度 mm，0-15',
    mobility        TINYINT  COMMENT '松动度 0-3',
    bleeding        TINYINT  COMMENT '探诊出血 0/1',
    attachment_loss INT      COMMENT '附着丧失 mm，0-15',
    furcation       TINYINT  COMMENT '根分叉病变 0-3',
    created_at   DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_oral_finding_tooth UNIQUE (exam_id, tooth_code)
);
CREATE INDEX IF NOT EXISTS idx_oral_finding_tooth ON oral_exam_finding (tenant_id, tooth_code);

-- 内置模板按租户初始化，租户插件照常隔离；签署时快照正文，模板改版不改历史。
CREATE TABLE IF NOT EXISTS consent_template (
    id          BIGINT       NOT NULL,
    tenant_id   BIGINT       NOT NULL,
    code        VARCHAR(64)  NOT NULL,
    name        VARCHAR(100) NOT NULL,
    category    VARCHAR(32)  NOT NULL,
    content     TEXT         NOT NULL,
    builtin     INT          NOT NULL DEFAULT 0,
    sort_no     INT          NOT NULL DEFAULT 0,
    status      INT          NOT NULL DEFAULT 1,
    created_by  VARCHAR(64),
    created_at  DATETIME,
    updated_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_consent_template_code UNIQUE (tenant_id, code)
);

CREATE TABLE IF NOT EXISTS consent_document (
    id                BIGINT       NOT NULL,
    tenant_id         BIGINT       NOT NULL,
    clinic_patient_id BIGINT       NOT NULL,
    visit_id          BIGINT,
    template_id       BIGINT       NOT NULL,
    template_name     VARCHAR(100) NOT NULL,
    content           TEXT         NOT NULL,
    signer            VARCHAR(64)  NOT NULL,
    sign_method       VARCHAR(16)  NOT NULL,
    signature_url     VARCHAR(500),
    signed_at         DATETIME     NOT NULL,
    status            VARCHAR(16)  NOT NULL DEFAULT 'SIGNED',
    void_reason       VARCHAR(200),
    void_at           DATETIME,
    remark            VARCHAR(255),
    created_by        VARCHAR(64),
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_consent_doc_patient ON consent_document (tenant_id, clinic_patient_id, signed_at);

-- ==================== v25：门店自带大模型凭证与 AI 助理用量 ====================
CREATE TABLE IF NOT EXISTS tenant_llm_config (
    id            BIGINT       NOT NULL,
    tenant_id     BIGINT       NOT NULL,
    provider      VARCHAR(32)  NOT NULL DEFAULT 'DEEPSEEK',
    model         VARCHAR(128) NOT NULL DEFAULT 'deepseek-chat',
    base_url      VARCHAR(512) NOT NULL DEFAULT 'https://api.deepseek.com',
    key_cipher    VARCHAR(512) NOT NULL,
    key_mask      VARCHAR(64)  NOT NULL,
    status        TINYINT      NOT NULL DEFAULT 1,
    created_by    BIGINT,
    created_at    DATETIME,
    updated_at    DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_tenant_llm_config UNIQUE (tenant_id, provider)
);

CREATE TABLE IF NOT EXISTS ai_assistant_usage (
    id                BIGINT       NOT NULL,
    tenant_id         BIGINT       NOT NULL,
    user_id           BIGINT,
    call_type         VARCHAR(32)  NOT NULL DEFAULT 'CLASSIFY',
    status            VARCHAR(16)  NOT NULL,
    error_code        VARCHAR(32),
    prompt_tokens     INT          NOT NULL DEFAULT 0,
    completion_tokens INT          NOT NULL DEFAULT 0,
    latency_ms        INT          NOT NULL DEFAULT 0,
    created_at        DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_ai_assistant_usage_tenant_time ON ai_assistant_usage (tenant_id, created_at);

-- ==================== v28：公众号日报推送（绑定关系 / 绑定码 / 推送流水） ====================
CREATE TABLE IF NOT EXISTS wx_mp_follower (
    id               BIGINT      NOT NULL,
    tenant_id        BIGINT      NOT NULL,
    user_id          BIGINT,
    openid           VARCHAR(64) NOT NULL,
    nickname         VARCHAR(64),
    subscribed       TINYINT     NOT NULL DEFAULT 1,
    bound_at         DATETIME,
    last_interact_at DATETIME,
    created_at       DATETIME,
    updated_at       DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_wx_mp_follower_tenant_openid UNIQUE (tenant_id, openid)
);
CREATE INDEX IF NOT EXISTS idx_wx_mp_follower_openid ON wx_mp_follower (openid);

CREATE TABLE IF NOT EXISTS wx_mp_bind_code (
    id          BIGINT      NOT NULL,
    tenant_id   BIGINT      NOT NULL,
    user_id     BIGINT,
    code        VARCHAR(16) NOT NULL,
    status      VARCHAR(16) NOT NULL DEFAULT 'WAIT',
    expire_at   DATETIME,
    used_openid VARCHAR(64),
    created_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_wx_mp_bind_code UNIQUE (code)
);
CREATE INDEX IF NOT EXISTS idx_wx_mp_bind_code_tenant ON wx_mp_bind_code (tenant_id, status);

CREATE TABLE IF NOT EXISTS report_push_log (
    id          BIGINT      NOT NULL,
    tenant_id   BIGINT      NOT NULL,
    report_date DATE        NOT NULL,
    channel     VARCHAR(16) NOT NULL,
    status      VARCHAR(16) NOT NULL,
    detail      VARCHAR(255),
    created_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_report_push_log UNIQUE (tenant_id, report_date, channel)
);

-- ==================== v30：影像中心（检查单 / 标注 / 诊断报告） ====================
CREATE TABLE IF NOT EXISTS imaging_study (
    id                BIGINT      NOT NULL,
    tenant_id         BIGINT      NOT NULL,
    clinic_patient_id BIGINT      NOT NULL,
    record_id         BIGINT,
    attachment_id     BIGINT      NOT NULL,
    image_type        VARCHAR(20) NOT NULL DEFAULT 'OTHER',
    shot_date         DATE        NOT NULL,
    body_part         VARCHAR(64),
    device            VARCHAR(64),
    remark            VARCHAR(255),
    status            VARCHAR(16) NOT NULL DEFAULT 'WAITING',
    deleted           TINYINT     NOT NULL DEFAULT 0,
    created_by        VARCHAR(64),
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_imaging_study_attachment UNIQUE (attachment_id)
);
CREATE INDEX IF NOT EXISTS idx_imaging_study_patient ON imaging_study (tenant_id, clinic_patient_id, shot_date);
CREATE INDEX IF NOT EXISTS idx_imaging_study_status ON imaging_study (tenant_id, status, shot_date);

CREATE TABLE IF NOT EXISTS imaging_annotation (
    id         BIGINT       NOT NULL,
    tenant_id  BIGINT       NOT NULL,
    study_id   BIGINT       NOT NULL,
    anno_type  VARCHAR(16)  NOT NULL,
    label      VARCHAR(200),
    data_json  TEXT         NOT NULL,
    color      VARCHAR(16),
    created_by VARCHAR(64),
    created_at DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_imaging_anno_study ON imaging_annotation (tenant_id, study_id);

CREATE TABLE IF NOT EXISTS imaging_report (
    id                BIGINT      NOT NULL,
    tenant_id         BIGINT      NOT NULL,
    study_id          BIGINT      NOT NULL,
    clinic_patient_id BIGINT      NOT NULL,
    findings          TEXT,
    conclusion        TEXT,
    suggestion        TEXT,
    report_doctor     VARCHAR(64),
    status            VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    reported_at       DATETIME,
    created_by        VARCHAR(64),
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_imaging_report_study UNIQUE (study_id)
);
CREATE INDEX IF NOT EXISTS idx_imaging_report_patient ON imaging_report (tenant_id, clinic_patient_id);

-- ==================== v31：技工加工 / 义齿追踪 ====================
CREATE TABLE IF NOT EXISTS lab_vendor (
    id          BIGINT       NOT NULL,
    tenant_id   BIGINT       NOT NULL,
    name        VARCHAR(64)  NOT NULL,
    contact     VARCHAR(32),
    phone       VARCHAR(32),
    address     VARCHAR(255),
    cycle_days  INT          NOT NULL DEFAULT 7,
    status      TINYINT      NOT NULL DEFAULT 1,
    remark      VARCHAR(255),
    created_by  VARCHAR(64),
    created_at  DATETIME,
    updated_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_lab_vendor_name UNIQUE (tenant_id, name)
);

CREATE TABLE IF NOT EXISTS denture_preset (
    id           BIGINT      NOT NULL,
    tenant_id    BIGINT      NOT NULL,
    preset_type  VARCHAR(16) NOT NULL,
    preset_value VARCHAR(64) NOT NULL,
    sort_no      INT         NOT NULL DEFAULT 0,
    builtin      TINYINT     NOT NULL DEFAULT 0,
    status       TINYINT     NOT NULL DEFAULT 1,
    created_at   DATETIME,
    updated_at   DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_denture_preset UNIQUE (tenant_id, preset_type, preset_value)
);

CREATE TABLE IF NOT EXISTS denture_order (
    id                BIGINT        NOT NULL,
    tenant_id         BIGINT        NOT NULL,
    clinic_patient_id BIGINT        NOT NULL,
    record_id         BIGINT,
    order_no          VARCHAR(32)   NOT NULL,
    vendor_id         BIGINT,
    vendor_name       VARCHAR(64),
    product_type      VARCHAR(64)   NOT NULL,
    tooth_codes       VARCHAR(255),
    shade             VARCHAR(32),
    material          VARCHAR(64),
    quantity          INT           NOT NULL DEFAULT 1,
    unit_price        DECIMAL(10,2) NOT NULL DEFAULT 0,
    amount            DECIMAL(10,2) NOT NULL DEFAULT 0,
    order_date        DATE          NOT NULL,
    expected_date     DATE,
    received_date     DATE,
    try_in_date       DATE,
    completed_date    DATE,
    status            VARCHAR(16)   NOT NULL DEFAULT 'ORDERED',
    -- v41：SLA 与成本核算。stage 与 status 并存：status 是历史物流状态机（不改），
    -- stage 是技工生产节点（下单→回件→试戴→返工→完成），用于考核节点时效与不可跳级。
    sla_due           DATE,
    stage             VARCHAR(16),
    cost_material     DECIMAL(10,2) NOT NULL DEFAULT 0,
    cost_labor        DECIMAL(10,2) NOT NULL DEFAULT 0,
    deleted           TINYINT       NOT NULL DEFAULT 0,
    note              VARCHAR(500),
    created_by        VARCHAR(64),
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_denture_order_no UNIQUE (tenant_id, order_no)
);
CREATE INDEX IF NOT EXISTS idx_denture_order_patient ON denture_order (tenant_id, clinic_patient_id, order_date);
CREATE INDEX IF NOT EXISTS idx_denture_order_status ON denture_order (tenant_id, status, expected_date);

-- ==================== v32：感控与设备 ====================
CREATE TABLE IF NOT EXISTS equipment (
    id             BIGINT       NOT NULL,
    tenant_id      BIGINT       NOT NULL,
    name           VARCHAR(64)  NOT NULL,
    category       VARCHAR(32),
    brand          VARCHAR(64),
    model          VARCHAR(64),
    serial_no      VARCHAR(64),
    location       VARCHAR(64),
    owner          VARCHAR(32),
    purchase_date  DATE,
    warranty_until DATE,
    status         VARCHAR(16)  NOT NULL DEFAULT 'NORMAL',
    remark         VARCHAR(255),
    deleted        TINYINT      NOT NULL DEFAULT 0,
    created_by     VARCHAR(64),
    created_at     DATETIME,
    updated_at     DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_equipment_status ON equipment (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_equipment_warranty ON equipment (tenant_id, warranty_until);

CREATE TABLE IF NOT EXISTS equipment_maintenance (
    id            BIGINT        NOT NULL,
    tenant_id     BIGINT        NOT NULL,
    equipment_id  BIGINT        NOT NULL,
    maint_type    VARCHAR(16)   NOT NULL,
    done_date     DATE          NOT NULL,
    next_due_date DATE,
    cost          DECIMAL(10,2) NOT NULL DEFAULT 0,
    vendor        VARCHAR(64),
    content       VARCHAR(500),
    result        VARCHAR(16)   NOT NULL DEFAULT 'OK',
    operator      VARCHAR(32),
    created_at    DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_maint_equipment ON equipment_maintenance (tenant_id, equipment_id, done_date);
CREATE INDEX IF NOT EXISTS idx_maint_due ON equipment_maintenance (tenant_id, next_due_date);

CREATE TABLE IF NOT EXISTS disinfection_record (
    id             BIGINT       NOT NULL,
    tenant_id      BIGINT       NOT NULL,
    batch_no       VARCHAR(32)  NOT NULL,
    method         VARCHAR(16)  NOT NULL,
    equipment_name VARCHAR(64),
    started_at     DATETIME     NOT NULL,
    ended_at       DATETIME,
    temperature    DECIMAL(6,2),
    duration_min   INT,
    pack_count     INT          NOT NULL DEFAULT 0,
    monitor_result VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    operator       VARCHAR(32),
    reviewer       VARCHAR(32),
    remark         VARCHAR(255),
    created_by     VARCHAR(64),
    created_at     DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_disinfection_batch UNIQUE (tenant_id, batch_no)
);
CREATE INDEX IF NOT EXISTS idx_disinfection_time ON disinfection_record (tenant_id, started_at);

CREATE TABLE IF NOT EXISTS medical_waste_record (
    id              BIGINT        NOT NULL,
    tenant_id       BIGINT        NOT NULL,
    record_date     DATE          NOT NULL,
    category        VARCHAR(16)   NOT NULL,
    weight_kg       DECIMAL(10,2) NOT NULL DEFAULT 0,
    bag_count       INT           NOT NULL DEFAULT 0,
    box_count       INT           NOT NULL DEFAULT 0,
    handover_person VARCHAR(32),
    receiver_org    VARCHAR(64),
    manifest_no     VARCHAR(64),
    disposal_method VARCHAR(32),
    remark          VARCHAR(255),
    created_by      VARCHAR(64),
    created_at      DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_waste_date ON medical_waste_record (tenant_id, record_date);

-- ==================== v33：消息触达 ====================
CREATE TABLE IF NOT EXISTS message_template (
    id         BIGINT        NOT NULL,
    tenant_id  BIGINT        NOT NULL,
    scene      VARCHAR(24)   NOT NULL,
    channel    VARCHAR(12)   NOT NULL,
    title      VARCHAR(100)  NOT NULL,
    content    VARCHAR(1000) NOT NULL,
    builtin    TINYINT       NOT NULL DEFAULT 0,
    status     TINYINT       NOT NULL DEFAULT 1,
    created_at DATETIME,
    updated_at DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_message_template UNIQUE (tenant_id, scene, channel)
);

CREATE TABLE IF NOT EXISTS message_record (
    id                BIGINT        NOT NULL,
    tenant_id         BIGINT        NOT NULL,
    clinic_patient_id BIGINT,
    patient_name      VARCHAR(64),
    phone             VARCHAR(32),
    channel           VARCHAR(12)   NOT NULL,
    scene             VARCHAR(24),
    template_id       BIGINT,
    title             VARCHAR(100),
    content           VARCHAR(1000) NOT NULL,
    status            VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    remark            VARCHAR(255),
    batch_no          VARCHAR(32),
    sent_at           DATETIME,
    read_at           DATETIME,
    created_by        VARCHAR(64),
    created_at        DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_message_created ON message_record (tenant_id, created_at);
CREATE INDEX IF NOT EXISTS idx_message_status ON message_record (tenant_id, status);

-- ==================== v34：备份中心 ====================
CREATE TABLE IF NOT EXISTS backup_config (
    id                  BIGINT       NOT NULL,
    tenant_id           BIGINT       NOT NULL,
    auto_before_restore TINYINT      NOT NULL DEFAULT 1,
  auto_backup         TINYINT      NOT NULL DEFAULT 1,
    keep_days           INT          NOT NULL DEFAULT 30,
    dir                 VARCHAR(255),
    last_backup_at      DATETIME,
    last_backup_by      VARCHAR(64),
    created_at          DATETIME,
    updated_at          DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_backup_config UNIQUE (tenant_id)
);

CREATE TABLE IF NOT EXISTS backup_record (
    id          BIGINT       NOT NULL,
    tenant_id   BIGINT       NOT NULL,
    backup_no   VARCHAR(32)  NOT NULL,
    mode        VARCHAR(16)  NOT NULL,
    file_name   VARCHAR(160),
    dir         VARCHAR(255),
    size_bytes  BIGINT       NOT NULL DEFAULT 0,
    table_count INT          NOT NULL DEFAULT 0,
    row_count   BIGINT       NOT NULL DEFAULT 0,
    status      VARCHAR(16)  NOT NULL,
    remark      VARCHAR(255),
    created_by  VARCHAR(64),
    created_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_backup_no UNIQUE (tenant_id, backup_no)
);
CREATE INDEX IF NOT EXISTS idx_backup_created ON backup_record (tenant_id, created_at);

-- ==================== v35：咨询与转介 ====================
CREATE TABLE IF NOT EXISTS consult_session (
    id                   BIGINT        NOT NULL,
    tenant_id            BIGINT        NOT NULL,
    session_no           VARCHAR(32)   NOT NULL,
    patient_id           BIGINT,
    patient_name         VARCHAR(64),
    phone                VARCHAR(32),
    channel              VARCHAR(16)   NOT NULL,
    source               VARCHAR(24),
    intent_item          VARCHAR(128),
    content              VARCHAR(1000) NOT NULL,
    status               VARCHAR(16)   NOT NULL DEFAULT 'NEW',
    assigned_to          VARCHAR(64),
    first_reply_at       DATETIME,
    converted_patient_id BIGINT,
    converted_at         DATETIME,
    remark               VARCHAR(255),
    created_by           VARCHAR(64),
    created_at           DATETIME,
    updated_at           DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_consult_no UNIQUE (tenant_id, session_no)
);
CREATE INDEX IF NOT EXISTS idx_consult_status ON consult_session (tenant_id, status, created_at);

CREATE TABLE IF NOT EXISTS consult_message (
    id          BIGINT        NOT NULL,
    tenant_id   BIGINT        NOT NULL,
    session_id  BIGINT        NOT NULL,
    sender_role VARCHAR(12)   NOT NULL,
    content     VARCHAR(1000) NOT NULL,
    created_by  VARCHAR(64),
    created_at  DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_consult_msg ON consult_message (session_id, created_at);

CREATE TABLE IF NOT EXISTS patient_referral (
    id                  BIGINT        NOT NULL,
    tenant_id           BIGINT        NOT NULL,
    referral_no         VARCHAR(32)   NOT NULL,
    referral_type       VARCHAR(12)   NOT NULL DEFAULT 'NEW',
    referrer_patient_id BIGINT,
    referrer_name       VARCHAR(64),
    referrer_phone      VARCHAR(32),
    referred_name       VARCHAR(64)   NOT NULL,
    referred_phone      VARCHAR(32),
    referred_patient_id BIGINT,
    status              VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    reward_points       INT           NOT NULL DEFAULT 0,
    reward_status       VARCHAR(12)   NOT NULL DEFAULT 'NONE',
    reward_granted_at   DATETIME,
    reward_remark       VARCHAR(255),
    remark              VARCHAR(255),
    created_by          VARCHAR(64),
    created_at          DATETIME,
    updated_at          DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_referral_no UNIQUE (tenant_id, referral_no)
);
CREATE INDEX IF NOT EXISTS idx_referral_status ON patient_referral (tenant_id, status, created_at);

-- ==================== v36：考勤排班 ====================
CREATE TABLE IF NOT EXISTS employee (
    id          BIGINT       NOT NULL,
    tenant_id   BIGINT       NOT NULL,
    emp_no      VARCHAR(32)  NOT NULL,
    name        VARCHAR(64)  NOT NULL,
    role        VARCHAR(32),
    department  VARCHAR(64),
    doctor_id   BIGINT,
    phone       VARCHAR(32),
    status      VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    join_date   DATE,
    remark      VARCHAR(255),
    created_at  DATETIME,
    updated_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_employee_no UNIQUE (tenant_id, emp_no)
);
CREATE INDEX IF NOT EXISTS idx_employee_status ON employee (tenant_id, status);

CREATE TABLE IF NOT EXISTS employee_schedule (
    id          BIGINT       NOT NULL,
    tenant_id   BIGINT       NOT NULL,
    employee_id BIGINT       NOT NULL,
    work_date   DATE         NOT NULL,
    shift       VARCHAR(16)  NOT NULL,
    start_time  TIME         NOT NULL,
    end_time    TIME         NOT NULL,
    department  VARCHAR(64),
    remark      VARCHAR(255),
    created_at  DATETIME,
    updated_at  DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_schedule_slot UNIQUE (tenant_id, employee_id, work_date, shift)
);
CREATE INDEX IF NOT EXISTS idx_schedule_date ON employee_schedule (tenant_id, work_date);

CREATE TABLE IF NOT EXISTS attendance_record (
    id            BIGINT       NOT NULL,
    tenant_id     BIGINT       NOT NULL,
    employee_id   BIGINT       NOT NULL,
    work_date     DATE         NOT NULL,
    clock_in      DATETIME,
    clock_out     DATETIME,
    status        VARCHAR(16)  NOT NULL,
    late_minutes  INT          NOT NULL DEFAULT 0,
    early_minutes INT          NOT NULL DEFAULT 0,
    work_minutes  INT          NOT NULL DEFAULT 0,
    source        VARCHAR(12)  NOT NULL DEFAULT 'WEB',
    remark        VARCHAR(255),
    created_by    VARCHAR(64),
    created_at    DATETIME,
    updated_at    DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_attendance_day UNIQUE (tenant_id, employee_id, work_date)
);
CREATE INDEX IF NOT EXISTS idx_attendance_date ON attendance_record (tenant_id, work_date);

-- ==================== v37：价目与模板 ====================
CREATE TABLE IF NOT EXISTS charge_item (
    id                BIGINT        NOT NULL,
    tenant_id         BIGINT        NOT NULL,
    code              VARCHAR(32)   NOT NULL,
    name              VARCHAR(128)  NOT NULL,
    category          VARCHAR(64),
    tech_flag         VARCHAR(16),
    fee_group         VARCHAR(32),
    medical_insurance VARCHAR(16),
    billing_unit      VARCHAR(16),
    outpatient_price  DECIMAL(12,2) NOT NULL DEFAULT 0,
    item_kind         VARCHAR(16),
    tech_fee          DECIMAL(12,2) NOT NULL DEFAULT 0,
    material_fee      DECIMAL(12,2) NOT NULL DEFAULT 0,
    insurance_price_1 DECIMAL(12,2) NOT NULL DEFAULT 0,
    insurance_price_2 DECIMAL(12,2) NOT NULL DEFAULT 0,
    insurance_price_3 DECIMAL(12,2) NOT NULL DEFAULT 0,
    limit_price       DECIMAL(12,2) NOT NULL DEFAULT 0,
    pricing_method    VARCHAR(32),
    calc_method       VARCHAR(32),
    pricing_note      VARCHAR(1000),
    service_content   VARCHAR(1000),
    charge_item_type  VARCHAR(32),
    charge_level      VARCHAR(16),
    approval_flag     VARCHAR(32),
    enabled           TINYINT       NOT NULL DEFAULT 1,
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_charge_code UNIQUE (tenant_id, code)
);
CREATE INDEX IF NOT EXISTS idx_charge_category ON charge_item (tenant_id, category, enabled);

CREATE TABLE IF NOT EXISTS charge_combo (
    id                   BIGINT        NOT NULL,
    tenant_id            BIGINT        NOT NULL,
    code                 VARCHAR(32),
    name                 VARCHAR(128)  NOT NULL,
    category             VARCHAR(64),
    remark               VARCHAR(255),
    items_json           CLOB,
    total_tech_fee       DECIMAL(12,2) NOT NULL DEFAULT 0,
    total_consumable_fee DECIMAL(12,2) NOT NULL DEFAULT 0,
    total_fee            DECIMAL(12,2) NOT NULL DEFAULT 0,
    enabled              TINYINT       NOT NULL DEFAULT 1,
    created_at           DATETIME,
    updated_at           DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_combo_category ON charge_combo (tenant_id, category, enabled);

CREATE TABLE IF NOT EXISTS print_template (
    id                BIGINT       NOT NULL,
    tenant_id         BIGINT       NOT NULL,
    name              VARCHAR(64)  NOT NULL,
    template_type     VARCHAR(24)  NOT NULL,
    clinic_name       VARCHAR(128),
    tax_no            VARCHAR(32),
    address           VARCHAR(255),
    phone             VARCHAR(32),
    logo_url          VARCHAR(500),
    seal_text         VARCHAR(64),
    header_note       VARCHAR(255),
    footer_text       VARCHAR(255),
    paper_size        VARCHAR(16),
    font_size         VARCHAR(16),
    accent_color      VARCHAR(16),
    show_qr           TINYINT      NOT NULL DEFAULT 0,
    show_clinic_info  TINYINT      NOT NULL DEFAULT 1,
    show_patient_info TINYINT      NOT NULL DEFAULT 1,
    is_default        TINYINT      NOT NULL DEFAULT 0,
    enabled           TINYINT      NOT NULL DEFAULT 1,
    created_at        DATETIME,
    updated_at        DATETIME,
    PRIMARY KEY (id)
);
CREATE INDEX IF NOT EXISTS idx_template_type ON print_template (tenant_id, template_type, enabled);

-- ==================== v38：语音助手热词 ====================
CREATE TABLE IF NOT EXISTS hotword (
    id         BIGINT       NOT NULL,
    tenant_id  BIGINT       NOT NULL,
    word       VARCHAR(64)  NOT NULL,
    category   VARCHAR(32),
    sort_no    INT          NOT NULL DEFAULT 0,
    builtin    TINYINT      NOT NULL DEFAULT 0,
    enabled    TINYINT      NOT NULL DEFAULT 1,
    hit_count  INT          NOT NULL DEFAULT 0,
    created_at DATETIME,
    updated_at DATETIME,
    PRIMARY KEY (id),
    CONSTRAINT uk_hotword UNIQUE (tenant_id, word)
);
CREATE INDEX IF NOT EXISTS idx_hotword_cat ON hotword (tenant_id, category, enabled);

-- ==================== v41：椅位、排班模板与预约提醒 ====================
-- 椅位字典：口腔门诊的核心资源维度（牙椅），与诊室解耦（一个诊室可放多把牙椅）。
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

-- 排班模板：医生 × 星期 × 时段，按生效区间批量生成班次。
-- 只作为「生成器」，不参与号源判断；生成出来的 doctor_shift 才是唯一真相源。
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

-- 预约提醒流水：(appointment_id, notice_type) 唯一，保证重复执行只推一次。
-- 与 appointment.notified 并存：notified 是「是否有过成功推送」的服务交付凭据，
-- 本表是「哪一类提醒、哪一天推过」的幂等流水，二者职责不同，不能互相替代。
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
    PRIMARY KEY (id),
    CONSTRAINT uk_appointment_notice UNIQUE (appointment_id, notice_type)
);
CREATE INDEX IF NOT EXISTS idx_appointment_notice_date ON appointment_notice (tenant_id, notice_date);

-- ==================== v42：处置单 / 处置记录（技耗分离） ====================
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

-- ==================== v44：会员等级规则 ====================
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

-- ==================== v46：影像 AI 推理与纠错闭环 ====================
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


-- v50 账号级界面偏好（教程进度 / 常用收藏 / 最近访问等，换设备同步）
CREATE TABLE IF NOT EXISTS ui_pref (
    user_id    BIGINT       NOT NULL,
    prefs_json VARCHAR(65535) NOT NULL,
    updated_at TIMESTAMP    DEFAULT NULL,
    PRIMARY KEY (user_id)
);

-- v51 R6-P0-3 日报推送历史归档（预览可编辑、推送留档可查历史版本）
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
