-- =============================================================================
-- 齿语 AI · 数据库表结构（MySQL 8 / InnoDB / utf8mb4）
-- =============================================================================
-- 共 14 张表，分四组：
--   商户与门店（2）：merchant、tenant
--   门店配置（2）：service_item、doctor
--   通话与预约（5）：call_session、call_turn、call_slot、appointment、usage_record
--   账号权限（4）：sys_user、sys_user_tenant、sys_role、sys_role_permission
--   降级记录（1）：fallback_event
--
-- 设计要点：
--   1. 主键统一 BIGINT，由 MyBatis-Plus 雪花算法生成（IdType.ASSIGN_ID），
--      不用 AUTO_INCREMENT——多实例部署时自增会打架。
--   2. tenant_id 是租户隔离字段，所有业务表都带，并由 MyBatis-Plus 租户插件
--      自动追加 WHERE 条件。因此每张业务表的 tenant_id 必须建索引。
--   3. 不带 tenant_id 的全局表：merchant、tenant、sys_user、sys_user_tenant、
--      sys_role、sys_role_permission。这些表的查询由代码显式带条件。
--   4. 金额 DECIMAL 不用 FLOAT；手机号不存明文，只存掩码 + HMAC 哈希。
--
-- 执行方式：mysql -u root -p chiyu_ai < schema-mysql.sql
-- 注意：本脚本只建表，不灌数据；演示数据见 data-demo.sql。
-- =============================================================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- -----------------------------------------------------------------------------
-- 1. merchant：商户（合同主体）
--    一份合同 = 一个商户，持有服务期与门店数上限，下面挂 1..N 家门店。
--    服务期与状态决定旗下门店能否接听来电（ServiceGuard）。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `merchant` (
  `id`            BIGINT       NOT NULL                COMMENT '主键，雪花 ID',
  `code`          VARCHAR(32)  NOT NULL                COMMENT '商户编号，如 MY-0001，对账用',
  `name`          VARCHAR(128) NOT NULL                COMMENT '商户名称',
  `contact_name`  VARCHAR(64)  DEFAULT NULL            COMMENT '联系人',
  `contact_phone` VARCHAR(32)  DEFAULT NULL            COMMENT '联系电话',
  `status`        TINYINT      NOT NULL DEFAULT 1      COMMENT '1 服务中 / 0 已停用',
  `service_start` DATE         DEFAULT NULL            COMMENT '服务起始日',
  `service_end`   DATE         DEFAULT NULL            COMMENT '服务到期日，过期即停接听',
  `store_quota`   INT          NOT NULL DEFAULT 3      COMMENT '门店数上限，合同条款，超限拒绝开通',
  `remark`        VARCHAR(255) DEFAULT NULL            COMMENT '备注',
  `created_at`    DATETIME     DEFAULT NULL            COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_merchant_code` (`code`),
  KEY `idx_merchant_service_end` (`service_end`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='商户（合同主体）';

-- -----------------------------------------------------------------------------
-- 2. tenant：门店（= 租户隔离单元，一个门店一个公布号码）
--    public_phone 患者拨打 → transfer_number 本系统接入号，靠呼叫转移连接。
--    transfer_enabled 为 0 表示电话已回落到门店原号码（降级状态）。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tenant` (
  `id`               BIGINT       NOT NULL             COMMENT '主键，雪花 ID',
  `merchant_id`      BIGINT       DEFAULT NULL         COMMENT '归属商户',
  `name`             VARCHAR(128) NOT NULL             COMMENT '门店名称',
  `status`           TINYINT      NOT NULL DEFAULT 1   COMMENT '1 启用 / 0 停用',
  `contact_name`     VARCHAR(64)  DEFAULT NULL         COMMENT '门店负责人',
  `contact_phone`    VARCHAR(32)  DEFAULT NULL         COMMENT '负责人电话',
  `public_phone`     VARCHAR(32)  DEFAULT NULL         COMMENT '对外公布号码（患者拨这个）',
  `transfer_number`  VARCHAR(32)  DEFAULT NULL         COMMENT '呼叫转移落地号码（本系统接这个）',
  `transfer_enabled` TINYINT      NOT NULL DEFAULT 0   COMMENT '1 已开启转移 / 0 已回落原号码',
  `business_hours`   VARCHAR(255) DEFAULT NULL         COMMENT '营业时间（AI 应答原文）',
  `address`          VARCHAR(255) DEFAULT NULL         COMMENT '地址（AI 应答原文）',
  `parking`          VARCHAR(255) DEFAULT NULL         COMMENT '停车信息（AI 应答原文）',
  `monthly_fee`      DECIMAL(10,2) DEFAULT NULL        COMMENT '门店月费，用于账单',
  `points_per_yuan`  INT           NOT NULL DEFAULT 100 COMMENT '多少积分抵 1 元，门店自定义',
  `share_reward_points` INT        NOT NULL DEFAULT 100 COMMENT '好友通过分享首次进入时给推荐人的积分',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_merchant` (`merchant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='门店（租户隔离单元）';

-- -----------------------------------------------------------------------------
-- 3. service_item：服务项目与价格
--    ★ 价格的唯一真实来源。AI 只能说这里的数字，匹配不到就转前台，绝不猜。
--    alias 存口语别名（"种牙,种植,缺牙"），用于口语匹配。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `service_item` (
  `id`         BIGINT       NOT NULL               COMMENT '主键',
  `tenant_id`  BIGINT       NOT NULL               COMMENT '门店',
  `code`       VARCHAR(64)  NOT NULL               COMMENT '项目编码，如 IMP-KR',
  `name`       VARCHAR(128) NOT NULL               COMMENT '项目名称',
  `category`   VARCHAR(64)  DEFAULT NULL           COMMENT '分类：种植/正畸/牙周/儿童',
  `alias`      VARCHAR(255) DEFAULT NULL           COMMENT '口语别名，逗号分隔',
  `price_min`  DECIMAL(10,2) DEFAULT NULL          COMMENT '最低价',
  `price_max`  DECIMAL(10,2) DEFAULT NULL          COMMENT '最高价；与 min 相同则报单一价',
  `price_unit` VARCHAR(32)  DEFAULT NULL           COMMENT '计价单位：颗/次',
  `status`     TINYINT      NOT NULL DEFAULT 1     COMMENT '1 启用 / 0 停用',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_service_item_code` (`tenant_id`, `code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='服务项目与价格（价格唯一真源）';

-- -----------------------------------------------------------------------------
-- 4. doctor：医生与本地排班
--    v2 不依赖 HIS：本地算出可约时段（schedule_days 出诊星期 / schedule_slots 时段池）。
--    his_doctor_id 预留给产品化阶段与 HIS 对齐。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `doctor` (
  `id`             BIGINT       NOT NULL             COMMENT '主键',
  `tenant_id`      BIGINT       NOT NULL             COMMENT '门店',
  `code`           VARCHAR(32)  DEFAULT NULL         COMMENT '医生编号，门店内唯一，如 D001（v17）',
  `name`           VARCHAR(64)  NOT NULL             COMMENT '医生姓名',
  `title`          VARCHAR(64)  DEFAULT NULL         COMMENT '职称',
  `specialty`      VARCHAR(255) DEFAULT NULL         COMMENT '擅长领域，用于按项目推荐医生',
  `schedule_days`  VARCHAR(32)  DEFAULT NULL         COMMENT '出诊星期，1=周一..7=周日，逗号分隔',
  `schedule_slots` VARCHAR(255) DEFAULT NULL         COMMENT '时段池，如 09:00,10:00,14:00',
  `his_doctor_id`  VARCHAR(128) DEFAULT NULL         COMMENT 'HIS 医生 ID（预留）',
  `status`         TINYINT      NOT NULL DEFAULT 1   COMMENT '1 在职 / 0 停用',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_doctor_tenant_code` (`tenant_id`, `code`),
  KEY `idx_doctor_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='医生与本地排班';

-- -----------------------------------------------------------------------------
-- 5. call_session：一通电话
--    状态机：GREETING → SLOT_COLLECT → ... → CONFIRMED / TRANSFERRED / ENDED
--    caller_masked 给界面看（138****5678），caller_hmac 用于识别回访（不可逆）。
--    ★ 一通话只在挂机时结算 ai_handled_count，避免"AI 处理数 > 通话数"。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `call_session` (
  `id`              BIGINT       NOT NULL             COMMENT '主键',
  `tenant_id`       BIGINT       NOT NULL             COMMENT '门店',
  `call_id`         VARCHAR(128) DEFAULT NULL         COMMENT '网关侧通话标识',
  `caller_masked`   VARCHAR(32)  DEFAULT NULL         COMMENT '来电号码掩码',
  `caller_hmac`     VARCHAR(128) DEFAULT NULL         COMMENT '来电号码 HMAC，用于老客识别',
  `direction`       TINYINT      NOT NULL DEFAULT 1   COMMENT '1 呼入 / 2 呼出',
  `status`          VARCHAR(32)  DEFAULT NULL         COMMENT '会话状态',
  `start_time`      DATETIME     DEFAULT NULL         COMMENT '接通时间',
  `end_time`        DATETIME     DEFAULT NULL         COMMENT '挂机时间',
  `duration_sec`    INT          DEFAULT NULL         COMMENT '通话时长（秒）',
  `intent_primary`  VARCHAR(64)  DEFAULT NULL         COMMENT '主意图',
  `appointment_id`  BIGINT       DEFAULT NULL         COMMENT '产出的预约',
  `transfer_reason` VARCHAR(128) DEFAULT NULL         COMMENT '转人工原因',
  `fallback_level`  VARCHAR(8)   DEFAULT NULL         COMMENT '降级级别 L1/L2/L3',
  `summary`         VARCHAR(1000) DEFAULT NULL        COMMENT '给前台的摘要',
  `created_at`      DATETIME     DEFAULT NULL         COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_session_tenant_time` (`tenant_id`, `start_time`),
  KEY `idx_session_caller_hmac` (`tenant_id`, `caller_hmac`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='通话会话';

-- -----------------------------------------------------------------------------
-- 6. call_turn：一轮对话（ASR → 意图 → TTS）
--    latency_ms 是延迟打点：产品生死线是端到端 1.5 秒内。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `call_turn` (
  `id`                BIGINT       NOT NULL           COMMENT '主键',
  `tenant_id`         BIGINT       NOT NULL           COMMENT '门店',
  `session_id`        BIGINT       NOT NULL           COMMENT '会话',
  `seq`               INT          NOT NULL           COMMENT '第几轮，从 1 开始',
  `role`              TINYINT      NOT NULL           COMMENT '1 患者 / 2 AI',
  `asr_text`          VARCHAR(2000) DEFAULT NULL      COMMENT 'ASR 原文',
  `asr_confidence`    DECIMAL(4,3) DEFAULT NULL       COMMENT 'ASR 置信度',
  `intent`            VARCHAR(64)  DEFAULT NULL       COMMENT '识别意图',
  `intent_confidence` DECIMAL(4,3) DEFAULT NULL       COMMENT '意图置信度',
  `tts_text`          VARCHAR(2000) DEFAULT NULL      COMMENT 'AI 应答原文',
  `reply_source`      VARCHAR(32)  DEFAULT NULL       COMMENT 'STRUCTURED / RULE / FALLBACK',
  `latency_ms`        INT          DEFAULT NULL       COMMENT '该轮端到端延迟',
  `created_at`        DATETIME     DEFAULT NULL       COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_turn_session_seq` (`session_id`, `seq`),
  KEY `idx_turn_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='对话轮次';

-- -----------------------------------------------------------------------------
-- 7. call_slot：槽位（原始值 + 标准化值分离）
--    "下周三" 存原始值，标准化为 2026-12-16 存另一列。
--    confirmed=1 表示已向患者复述确认过——手机号必须确认后才能落单。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `call_slot` (
  `id`               BIGINT       NOT NULL            COMMENT '主键',
  `tenant_id`        BIGINT       NOT NULL            COMMENT '门店',
  `session_id`       BIGINT       NOT NULL            COMMENT '会话',
  `slot_name`        VARCHAR(64)  NOT NULL            COMMENT '槽位名：SERVICE/DATE/TIME/NAME/PHONE/DOCTOR',
  `slot_value`       VARCHAR(255) DEFAULT NULL        COMMENT '患者原话',
  `normalized_value` VARCHAR(255) DEFAULT NULL        COMMENT '标准化值',
  `confidence`       DECIMAL(4,3) DEFAULT NULL        COMMENT '置信度',
  `confirmed`        TINYINT      NOT NULL DEFAULT 0  COMMENT '1 已复述确认',
  `updated_at`       DATETIME     DEFAULT NULL        COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_slot_session_name` (`session_id`, `slot_name`),
  KEY `idx_slot_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='对话槽位';

-- -----------------------------------------------------------------------------
-- 8. patient：微信小程序患者
--    ★ 跨门店全局身份，不带 tenant_id；open_id 唯一，手机号只存脱敏值。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `patient` (
  `id`            BIGINT       NOT NULL             COMMENT '主键',
  `open_id`       VARCHAR(64)  NOT NULL             COMMENT '微信 openid',
  `union_id`      VARCHAR(64)  DEFAULT NULL         COMMENT '微信 unionid',
  `phone_masked`  VARCHAR(32)  DEFAULT NULL         COMMENT '脱敏手机号 138****5678',
  `phone`         VARCHAR(32)  DEFAULT NULL         COMMENT '小程序登录手机号（明文，仅后台使用）',
  `nickname`      VARCHAR(64)  DEFAULT NULL         COMMENT '昵称',
  `avatar_url`    VARCHAR(512) DEFAULT NULL         COMMENT '头像',
  `status`        TINYINT      NOT NULL DEFAULT 1   COMMENT '1 正常 / 0 停用',
  `last_login_at` DATETIME     DEFAULT NULL         COMMENT '最近登录时间',
  `created_at`    DATETIME     DEFAULT NULL         COMMENT '创建时间',
  `updated_at`    DATETIME     DEFAULT NULL         COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_patient_open_id` (`open_id`),
  KEY `idx_patient_phone` (`phone`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='小程序患者';

-- -----------------------------------------------------------------------------
-- 9. appointment：预约
--    ★ uk_appointment_idem 是防重复锁号的最后一道防线：
--      同一通电话对同一号源重复提交，只会产生一条预约（并发下也不会两条）。
--    patient_id 非空表示来自小程序自助预约。
--    notified 记录是否已推送到前台，为 0 的需要补推。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `appointment` (
  `id`                   BIGINT       NOT NULL        COMMENT '主键',
  `tenant_id`            BIGINT       NOT NULL        COMMENT '门店',
  `session_id`           BIGINT       DEFAULT NULL    COMMENT '来源通话',
  `patient_id`           BIGINT       DEFAULT NULL    COMMENT '来源患者（小程序）',
  `patient_name`         VARCHAR(64)  DEFAULT NULL    COMMENT '患者姓名',
  `patient_phone_masked` VARCHAR(32)  DEFAULT NULL    COMMENT '手机号掩码',
  `doctor_id`            BIGINT       DEFAULT NULL    COMMENT '医生',
  `service_item_id`      BIGINT       DEFAULT NULL    COMMENT '服务项目',
  `service_name`         VARCHAR(100) DEFAULT NULL    COMMENT '项目名称(手工预约自由录入)',
  `appoint_date`         DATE         DEFAULT NULL    COMMENT '就诊日期',
  `appoint_time`         VARCHAR(16)  DEFAULT NULL    COMMENT '就诊时间 HH:mm',
  `idempotency_key`      VARCHAR(128) NOT NULL        COMMENT '幂等键：会话 + 号源',
  `status`               VARCHAR(32)  DEFAULT NULL    COMMENT 'CONFIRMED / CANCELLED / FAILED',
  `fail_reason`          VARCHAR(255) DEFAULT NULL    COMMENT '失败原因',
  `notified`             TINYINT      NOT NULL DEFAULT 0 COMMENT '1 已推送前台',
  `created_at`           DATETIME     DEFAULT NULL    COMMENT '创建时间',
  `updated_at`           DATETIME     DEFAULT NULL    COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_appointment_idem` (`tenant_id`, `idempotency_key`),
  KEY `idx_appoint_tenant_date` (`tenant_id`, `appoint_date`),
  KEY `idx_appoint_doctor_date` (`tenant_id`, `doctor_id`, `appoint_date`),
  KEY `idx_appoint_patient` (`tenant_id`, `patient_id`, `appoint_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='预约';

-- -----------------------------------------------------------------------------
-- 9. usage_record：按月用量与计费
--    唯一键 (tenant_id, stat_month) 保证一店一月一行，累加而不是插入新行。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `usage_record` (
  `id`                BIGINT      NOT NULL            COMMENT '主键',
  `tenant_id`         BIGINT      NOT NULL            COMMENT '门店',
  `stat_month`        VARCHAR(16) NOT NULL            COMMENT '统计月份 yyyy-MM',
  `call_count`        INT         NOT NULL DEFAULT 0  COMMENT '来电总数',
  `ai_handled_count`  INT         NOT NULL DEFAULT 0  COMMENT 'AI 独立处理（未转人工）',
  `appointment_count` INT         NOT NULL DEFAULT 0  COMMENT '成功预约数',
  `transfer_count`    INT         NOT NULL DEFAULT 0  COMMENT '转人工数',
  `duration_sec`      BIGINT      NOT NULL DEFAULT 0  COMMENT '通话总时长（秒）',
  `updated_at`        DATETIME    DEFAULT NULL        COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_usage_tenant_month` (`tenant_id`, `stat_month`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='月度用量与计费';

-- -----------------------------------------------------------------------------
-- 10. fallback_event：降级与熔断记录
--     L3 事件意味着"呼叫转移被关掉、电话已回到门店原号码"，必须留痕可回溯。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `fallback_event` (
  `id`         BIGINT       NOT NULL                  COMMENT '主键',
  `tenant_id`  BIGINT       NOT NULL                  COMMENT '门店',
  `level`      VARCHAR(8)   NOT NULL                  COMMENT 'L2 / L3',
  `dependency` VARCHAR(32)  DEFAULT NULL              COMMENT 'SPEECH / LLM / CALL / SERVICE',
  `reason`     VARCHAR(255) DEFAULT NULL              COMMENT '原因',
  `action`     VARCHAR(128) DEFAULT NULL              COMMENT '采取的动作',
  `created_at` DATETIME     DEFAULT NULL              COMMENT '发生时间',
  PRIMARY KEY (`id`),
  KEY `idx_fallback_tenant_time` (`tenant_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='降级与熔断记录';

-- -----------------------------------------------------------------------------
-- 11. sys_user：账号
--     ★ 刻意不带 tenant_id：一个账号可管多家门店（连锁），
--       授权关系放在 sys_user_tenant。因此本表不参与租户插件过滤，
--       所有查询必须显式带条件。
--     password_hash 为 PBKDF2-HMAC-SHA256，格式 pbkdf2$sha256$轮数$盐$摘要。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_user` (
  `id`                   BIGINT       NOT NULL        COMMENT '主键',
  `username`             VARCHAR(64)  NOT NULL        COMMENT '登录名，建议用手机号',
  `password_hash`        VARCHAR(255) NOT NULL        COMMENT 'PBKDF2 密码摘要',
  `display_name`         VARCHAR(64)  DEFAULT NULL    COMMENT '姓名',
  `phone`                VARCHAR(32)  DEFAULT NULL    COMMENT '手机号',
  `user_type`            VARCHAR(16)  NOT NULL        COMMENT 'PLATFORM / MERCHANT',
  `status`               TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
  `must_change_password` TINYINT      NOT NULL DEFAULT 0 COMMENT '1 首次登录须改密',
  `fail_count`           INT          NOT NULL DEFAULT 0 COMMENT '连续登录失败次数',
  `locked_until`         DATETIME     DEFAULT NULL    COMMENT '锁定截止时间（5 次失败锁 15 分钟）',
  `last_login_at`        DATETIME     DEFAULT NULL    COMMENT '最近登录时间',
  `session_id`           VARCHAR(64)  DEFAULT NULL    COMMENT '当前有效会话号（单点登录，再次登录会覆盖）',
  `created_at`           DATETIME     DEFAULT NULL    COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_user_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='账号';

-- -----------------------------------------------------------------------------
-- 12. sys_user_tenant：账号 → 门店 → 角色的授权关系
--     ★ 连锁场景的关键表，也是越权校验的依据：
--       请求里的 X-Tenant-Id 必须能在这里查到 (user_id, tenant_id) 才放行。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_user_tenant` (
  `id`         BIGINT      NOT NULL                   COMMENT '主键',
  `user_id`    BIGINT      NOT NULL                   COMMENT '账号',
  `tenant_id`  BIGINT      NOT NULL                   COMMENT '门店',
  `role_code`  VARCHAR(32) NOT NULL                   COMMENT '在该门店的角色',
  `doctor_id`  BIGINT      DEFAULT NULL               COMMENT '本门店绑定的医生ID，用于员工岗报表数据范围',
  `status`     TINYINT     NOT NULL DEFAULT 1         COMMENT '1 有效 / 0 撤销',
  `created_at` DATETIME    DEFAULT NULL               COMMENT '授权时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_tenant` (`user_id`, `tenant_id`),
  KEY `idx_user_tenant_user` (`user_id`),
  KEY `idx_user_tenant_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='账号与门店授权';

-- -----------------------------------------------------------------------------
-- 13. sys_role：角色（固定三种，可扩展）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_role` (
  `id`    BIGINT      NOT NULL                        COMMENT '主键',
  `code`  VARCHAR(32) NOT NULL                        COMMENT 'PLATFORM_ADMIN / TENANT_ADMIN / STAFF',
  `name`  VARCHAR(64) NOT NULL                        COMMENT '角色名',
  `scope` VARCHAR(16) NOT NULL                        COMMENT 'PLATFORM / TENANT',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_role_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='角色';

-- -----------------------------------------------------------------------------
-- 14. sys_role_permission：角色 → 权限点
--     权限点编码：merchant:view/manage、store:view/manage、account:view/manage、
--                 call:view、report:view、usage:view、ops:control
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_role_permission` (
  `id`        BIGINT      NOT NULL                    COMMENT '主键',
  `role_code` VARCHAR(32) NOT NULL                    COMMENT '角色',
  `perm_code` VARCHAR(64) NOT NULL                    COMMENT '权限点',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_perm` (`role_code`, `perm_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='角色权限点';

-- -----------------------------------------------------------------------------
-- 15. sys_permission：菜单与权限点
--     ★ 一套编码两处用途：前端用它渲染导航，后端用它做接口鉴权。
--       这样不会出现"菜单看得见但接口 403"的割裂。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_permission` (
  `id`          BIGINT      NOT NULL                COMMENT '主键',
  `code`        VARCHAR(64) NOT NULL                COMMENT '权限点编码，如 merchant:view',
  `name`        VARCHAR(64) NOT NULL                COMMENT '名称',
  `type`        VARCHAR(16) NOT NULL DEFAULT 'MENU' COMMENT 'MENU 菜单 / ACTION 操作',
  `parent_code` VARCHAR(64) DEFAULT NULL            COMMENT '父级编码，空为顶级',
  `path`        VARCHAR(128) DEFAULT NULL           COMMENT '前端路由标识，如 merchants',
  `icon`        VARCHAR(64) DEFAULT NULL            COMMENT '图标标识',
  `sort`        INT         NOT NULL DEFAULT 0      COMMENT '排序，越小越靠前',
  `status`      TINYINT     NOT NULL DEFAULT 1      COMMENT '1 启用 / 0 停用',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_perm_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='菜单与权限点';

-- -----------------------------------------------------------------------------
-- 16. kb_article：本地知识库
--     商户呼入时，结构化数据（价格/排班/门店信息）答不了的问题走这里。
--     ★ 安全规则：答案里出现的金额必须存在于 service_item，否则整条拒绝播报。
--       知识库是运营手写的，最容易与价目表脱节，播错价格前台很难解释。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `kb_article` (
  `id`          BIGINT       NOT NULL               COMMENT '主键',
  `tenant_id`   BIGINT       NOT NULL               COMMENT '门店（租户隔离）',
  `category`    VARCHAR(64)  DEFAULT NULL           COMMENT '分类：价格/就诊须知/医保/术后护理/儿童/其他',
  `question`    VARCHAR(255) NOT NULL               COMMENT '问题（患者会怎么问）',
  `answer`      VARCHAR(2000) NOT NULL              COMMENT '答案（直接念给患者听的话术）',
  `keywords`    VARCHAR(500) DEFAULT NULL           COMMENT '口语别名，逗号分隔',
  `priority`    INT          NOT NULL DEFAULT 0     COMMENT '优先级，同分裁决',
  `status`      TINYINT      NOT NULL DEFAULT 1     COMMENT '1 启用 / 0 停用（停用即彻底不检索）',
  `hit_count`   INT          NOT NULL DEFAULT 0     COMMENT '累计命中次数',
  `last_hit_at` DATETIME     DEFAULT NULL           COMMENT '最近命中时间',
  `source`      VARCHAR(16)  DEFAULT NULL           COMMENT 'CONSOLE / IMPORT',
  `created_by`  VARCHAR(64)  DEFAULT NULL           COMMENT '创建人',
  `created_at`  DATETIME     DEFAULT NULL           COMMENT '创建时间',
  `updated_at`  DATETIME     DEFAULT NULL           COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_kb_tenant_question` (`tenant_id`, `question`),
  KEY `idx_kb_tenant_status` (`tenant_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='本地知识库';

-- -----------------------------------------------------------------------------
-- 17. audit_log：操作审计
--     谁、何时、对谁、做了什么、成败、耗时、IP。
--     ★ tenant_id 可空（平台级动作），因此本表不参与租户插件过滤，
--       查询时按登录主体显式加条件——跨商户可见等于泄露客户名单。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `audit_log` (
  `id`            BIGINT       NOT NULL             COMMENT '主键',
  `tenant_id`     BIGINT       DEFAULT NULL         COMMENT '门店，平台级动作为空',
  `operator_id`   BIGINT       DEFAULT NULL         COMMENT '操作人账号 ID',
  `operator_name` VARCHAR(64)  DEFAULT NULL         COMMENT '操作人登录名（冗余，改名后仍可读）',
  `action`        VARCHAR(64)  NOT NULL             COMMENT '动作编码，如 ACCOUNT_CREATE',
  `target_type`   VARCHAR(32)  DEFAULT NULL         COMMENT '目标类型：ACCOUNT/MERCHANT/KB/ROLE/CALL',
  `target_id`     VARCHAR(64)  DEFAULT NULL         COMMENT '目标 ID',
  `detail`        VARCHAR(1000) DEFAULT NULL        COMMENT '关键参数摘要（已剔除密码类字段）',
  `result`        VARCHAR(16)  DEFAULT NULL         COMMENT 'SUCCESS / FAIL',
  `error_msg`     VARCHAR(500) DEFAULT NULL         COMMENT '失败原因',
  `ip`            VARCHAR(64)  DEFAULT NULL         COMMENT '来源 IP',
  `duration_ms`   INT          DEFAULT NULL         COMMENT '耗时（毫秒）',
  `created_at`    DATETIME     DEFAULT NULL         COMMENT '发生时间',
  PRIMARY KEY (`id`),
  KEY `idx_audit_tenant_time` (`tenant_id`, `created_at`),
  KEY `idx_audit_action_time` (`action`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='操作审计日志';

-- ==================== v6 门诊诊疗闭环（独立设计，按门店隔离） ====================
-- 与 H2 schema.sql 结构一一对应；全部带 tenant_id，由租户插件自动隔离。
-- clinic_patient 与全局表 patient 通过 patient_id 关联：微信身份跨门店、门诊档案按门店。

CREATE TABLE IF NOT EXISTS `clinic_patient` (
  `id`                BIGINT       NOT NULL                COMMENT '主键',
  `tenant_id`         BIGINT       NOT NULL                COMMENT '门店',
  `patient_id`        BIGINT       DEFAULT NULL            COMMENT '关联微信身份 patient.id，可空（现场建档）',
  `chart_no`          VARCHAR(32)  NOT NULL                COMMENT '病历号',
  `name`              VARCHAR(64)  NOT NULL                COMMENT '姓名',
  `phone`             VARCHAR(32)  DEFAULT NULL            COMMENT '联系电话',
  `phone_masked`      VARCHAR(32)  DEFAULT NULL            COMMENT '脱敏手机号',
  `sex`               VARCHAR(8)   DEFAULT NULL            COMMENT '性别',
  `birthday`          DATE         DEFAULT NULL            COMMENT '生日',
  `id_card_masked`    VARCHAR(32)  DEFAULT NULL            COMMENT '脱敏证件号',
  `address`           VARCHAR(255) DEFAULT NULL            COMMENT '地址',
  `allergy_history`   VARCHAR(500) DEFAULT NULL            COMMENT '过敏史',
  `medication_history` VARCHAR(500) DEFAULT NULL           COMMENT '用药史',
  `past_history`      VARCHAR(500) DEFAULT NULL            COMMENT '既往史',
  `source`            VARCHAR(32)  DEFAULT NULL            COMMENT '患者来源',
  `referrer`          VARCHAR(64)  DEFAULT NULL            COMMENT '介绍人',
  `tags`              VARCHAR(255) DEFAULT NULL            COMMENT '标签，逗号分隔',
  `patient_group`     VARCHAR(64)  DEFAULT NULL            COMMENT '患者分组',
  `remark`            VARCHAR(500) DEFAULT NULL            COMMENT '备注',
  `merged_into`       BIGINT       DEFAULT NULL            COMMENT '已合并到的主档 id',
  `deleted`           TINYINT      NOT NULL DEFAULT 0      COMMENT '1 回收站 / 0 正常',
  `status`            TINYINT      NOT NULL DEFAULT 1      COMMENT '1 正常 / 0 归档',
  `created_by`        VARCHAR(64)  DEFAULT NULL,
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cp_chart_no` (`tenant_id`, `chart_no`),
  KEY `idx_cp_tenant_name` (`tenant_id`, `name`),
  KEY `idx_cp_tenant_phone` (`tenant_id`, `phone_masked`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='门诊患者档案';

CREATE TABLE IF NOT EXISTS `clinic_tag` (
  `id`         BIGINT      NOT NULL,
  `tenant_id`  BIGINT      NOT NULL                COMMENT '门店',
  `name`       VARCHAR(32) NOT NULL                COMMENT '标签名',
  `color`      VARCHAR(16) DEFAULT NULL,
  `sort_no`    INT         NOT NULL DEFAULT 0,
  `status`     TINYINT     NOT NULL DEFAULT 1,
  `created_at` DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ct_name` (`tenant_id`, `name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='患者标签字典';

CREATE TABLE IF NOT EXISTS `clinic_visit` (
  `id`                BIGINT      NOT NULL,
  `tenant_id`         BIGINT      NOT NULL                COMMENT '门店',
  `clinic_patient_id` BIGINT      NOT NULL                COMMENT '患者档案',
  `appointment_id`    BIGINT      DEFAULT NULL            COMMENT '来源预约',
  `visit_date`        DATE        NOT NULL                COMMENT '就诊日期',
  `doctor_id`         BIGINT      DEFAULT NULL,
  `doctor_name`       VARCHAR(64) DEFAULT NULL,
  `room`              VARCHAR(32) DEFAULT NULL            COMMENT '诊室',
  `status`            VARCHAR(20) NOT NULL DEFAULT 'WAITING' COMMENT 'WAITING/IN_TREATMENT/DONE/CANCELLED',
  `check_in_at`       DATETIME    DEFAULT NULL,
  `start_at`          DATETIME    DEFAULT NULL,
  `end_at`            DATETIME    DEFAULT NULL,
  `remark`            VARCHAR(255) DEFAULT NULL,
  `created_by`        VARCHAR(64) DEFAULT NULL,
  `created_at`        DATETIME    DEFAULT NULL,
  `updated_at`        DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_cv_tenant_date` (`tenant_id`, `visit_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='就诊/候诊队列';

CREATE TABLE IF NOT EXISTS `medical_record` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL                COMMENT '门店',
  `clinic_patient_id` BIGINT       NOT NULL                COMMENT '患者档案',
  `visit_id`          BIGINT       DEFAULT NULL            COMMENT '关联就诊',
  `record_no`         VARCHAR(32)  NOT NULL                COMMENT '病历号',
  `visit_date`        DATE         DEFAULT NULL,
  `doctor_id`         BIGINT       DEFAULT NULL,
  `doctor_name`       VARCHAR(64)  DEFAULT NULL,
  `chief_complaint`   VARCHAR(500) DEFAULT NULL            COMMENT '主诉',
  `present_illness`   VARCHAR(1000) DEFAULT NULL           COMMENT '现病史',
  `oral_exam`         VARCHAR(1000) DEFAULT NULL           COMMENT '口腔检查',
  `diagnosis`         VARCHAR(500) DEFAULT NULL            COMMENT '诊断',
  `treatment`         VARCHAR(1000) DEFAULT NULL           COMMENT '处置',
  `advice`            VARCHAR(1000) DEFAULT NULL           COMMENT '医嘱',
  `tooth_positions`   VARCHAR(200) DEFAULT NULL            COMMENT '涉及牙位（FDI，逗号分隔，由子表派生）',
  `status`            VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/FINAL/VOID',
  `finalized_at`      DATETIME     DEFAULT NULL,
  `finalized_by`      VARCHAR(64)  DEFAULT NULL,
  `created_by`        VARCHAR(64)  DEFAULT NULL,
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mr_no` (`tenant_id`, `record_no`),
  KEY `idx_mr_tenant_patient` (`tenant_id`, `clinic_patient_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='电子病历';

CREATE TABLE IF NOT EXISTS `medical_record_item` (
  `id`              BIGINT        NOT NULL,
  `tenant_id`       BIGINT        NOT NULL                COMMENT '门店',
  `record_id`       BIGINT        NOT NULL                COMMENT '病历',
  `service_item_id` BIGINT        DEFAULT NULL            COMMENT '关联收费项目',
  `charge_item_id`  BIGINT        DEFAULT NULL            COMMENT '价目 ID，价格快照来源',
  `item_code`       VARCHAR(32)   DEFAULT NULL            COMMENT '价目编码快照',
  `billing_unit`    VARCHAR(16)   DEFAULT NULL            COMMENT '计价单位快照',
  `insurance_type`  VARCHAR(16)   DEFAULT NULL            COMMENT '医保类别快照：甲类/乙类/自费',
  `standard_price`  DECIMAL(10,2) NOT NULL DEFAULT 0      COMMENT '价目标准价快照',
  `item_name`       VARCHAR(128)  NOT NULL                COMMENT '处置/材料名称',
  `quantity`        DECIMAL(10,2) NOT NULL DEFAULT 1,
  `unit_price`      DECIMAL(10,2) NOT NULL DEFAULT 0,
  `amount`          DECIMAL(10,2) NOT NULL DEFAULT 0,
  `remark`          VARCHAR(255)  DEFAULT NULL,
  `created_at`      DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_mri_record` (`record_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='病历处置明细（划价）';

CREATE TABLE IF NOT EXISTS `medical_record_tooth` (
  `id`              BIGINT      NOT NULL,
  `tenant_id`       BIGINT      NOT NULL                COMMENT '门店',
  `record_id`       BIGINT      NOT NULL                COMMENT '病历',
  `tooth_code`      VARCHAR(4)  NOT NULL                COMMENT 'FDI 牙位编码，如 36',
  `tooth_condition` VARCHAR(32) DEFAULT NULL            COMMENT '状况：龋齿/已充填/缺失/冠修复…',
  `note`            VARCHAR(200) DEFAULT NULL           COMMENT '牙位备注',
  `created_at`      DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mrt_record_tooth` (`record_id`, `tooth_code`),
  KEY `idx_mrt_tenant_tooth` (`tenant_id`, `tooth_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='病历牙位（FDI）';

CREATE TABLE IF NOT EXISTS `record_attachment` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL              COMMENT '门店',
  `clinic_patient_id` BIGINT       NOT NULL              COMMENT '患者档案',
  `record_id`         BIGINT       DEFAULT NULL          COMMENT '关联病历，空=仅挂患者档案',
  `category`          VARCHAR(20)  NOT NULL DEFAULT 'OTHER' COMMENT 'XRAY/PANORAMIC/CBCT/PHOTO/OTHER',
  `file_name`         VARCHAR(200) NOT NULL              COMMENT '原始文件名',
  `content_type`      VARCHAR(100) NOT NULL              COMMENT '服务端判定，不采信客户端',
  `size_bytes`        BIGINT       NOT NULL DEFAULT 0,
  `storage_key`       VARCHAR(255) NOT NULL              COMMENT '相对存储根的路径',
  `sha256`            CHAR(64)     DEFAULT NULL          COMMENT '内容摘要，用于完整性校验与去重',
  `uploaded_by`       VARCHAR(64)  DEFAULT NULL,
  `uploaded_at`       DATETIME     DEFAULT NULL,
  `deleted`           TINYINT      NOT NULL DEFAULT 0    COMMENT '软删，医疗留痕不物理删',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ra_storage` (`storage_key`),
  KEY `idx_ra_tenant_patient` (`tenant_id`, `clinic_patient_id`, `deleted`),
  KEY `idx_ra_record` (`record_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='病历影像资料';

CREATE TABLE IF NOT EXISTS `bill` (
  `id`                BIGINT        NOT NULL,
  `tenant_id`         BIGINT        NOT NULL                COMMENT '门店',
  `bill_no`           VARCHAR(32)   NOT NULL                COMMENT '单号',
  `clinic_patient_id` BIGINT        NOT NULL                COMMENT '患者档案',
  `record_id`         BIGINT        DEFAULT NULL            COMMENT '来源病历',
  `total_amount`      DECIMAL(10,2) NOT NULL DEFAULT 0      COMMENT '明细合计',
  `discount_amount`   DECIMAL(10,2) NOT NULL DEFAULT 0      COMMENT '优惠（含代金券与积分）',
  `coupon_discount`   DECIMAL(10,2) NOT NULL DEFAULT 0      COMMENT '其中代金券抵扣',
  `coupon_claim_id`   BIGINT        DEFAULT NULL            COMMENT '使用的券实例',
  `points_used`       INT           NOT NULL DEFAULT 0      COMMENT '抵扣使用的积分',
  `points_discount`   DECIMAL(10,2) NOT NULL DEFAULT 0      COMMENT '其中积分抵扣金额',
  `receivable`        DECIMAL(10,2) NOT NULL DEFAULT 0      COMMENT '应收 = 合计 - 优惠',
  `paid_amount`       DECIMAL(10,2) NOT NULL DEFAULT 0      COMMENT '已收',
  `refunded_amount`   DECIMAL(10,2) NOT NULL DEFAULT 0      COMMENT '已退',
  `status`            VARCHAR(20)   NOT NULL DEFAULT 'UNPAID' COMMENT 'UNPAID/PARTIAL/PAID/REFUNDED/VOID',
  `remark`            VARCHAR(255)  DEFAULT NULL,
  `created_by`        VARCHAR(64)   DEFAULT NULL,
  `created_at`        DATETIME      DEFAULT NULL,
  `updated_at`        DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_bill_no` (`tenant_id`, `bill_no`),
  KEY `idx_bill_tenant_status` (`tenant_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='收费单';

CREATE TABLE IF NOT EXISTS `bill_item` (
  `id`         BIGINT        NOT NULL,
  `tenant_id`  BIGINT        NOT NULL                COMMENT '门店',
  `bill_id`    BIGINT        NOT NULL                COMMENT '收费单',
  `charge_item_id` BIGINT        DEFAULT NULL         COMMENT '价目 ID，价格快照来源',
  `item_code`  VARCHAR(32)   DEFAULT NULL             COMMENT '价目编码快照',
  `category`   VARCHAR(64)   DEFAULT NULL             COMMENT '项目分类快照',
  `billing_unit` VARCHAR(16) DEFAULT NULL             COMMENT '计价单位快照',
  `insurance_type` VARCHAR(16) DEFAULT NULL           COMMENT '医保类别快照',
  `standard_price` DECIMAL(10,2) NOT NULL DEFAULT 0   COMMENT '价目标准价快照',
  `manual_item` TINYINT       NOT NULL DEFAULT 0       COMMENT '1=手工项，未引用价目',
  `item_name`  VARCHAR(128)  NOT NULL,
  `quantity`   DECIMAL(10,2) NOT NULL DEFAULT 1,
  `unit_price` DECIMAL(10,2) NOT NULL DEFAULT 0,
  `amount`     DECIMAL(10,2) NOT NULL DEFAULT 0,
  `source`     VARCHAR(20)   NOT NULL DEFAULT 'MANUAL' COMMENT 'RECORD 由病历划价生成 / MANUAL 手工',
  `created_at` DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_bi_bill` (`bill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='收费单明细';

CREATE TABLE IF NOT EXISTS `payment` (
  `id`          BIGINT        NOT NULL,
  `tenant_id`   BIGINT        NOT NULL                COMMENT '门店',
  `bill_id`     BIGINT        NOT NULL                COMMENT '收费单',
  `direction`   VARCHAR(8)    NOT NULL                COMMENT 'IN 收款 / OUT 退款',
  `amount`      DECIMAL(10,2) NOT NULL,
  `method`      VARCHAR(20)   DEFAULT NULL            COMMENT 'CASH/WECHAT/ALIPAY/CARD/OTHER',
  `trade_no`    VARCHAR(64)   DEFAULT NULL,
  `operator`    VARCHAR(64)   DEFAULT NULL,
  `occurred_at` DATETIME      DEFAULT NULL,
  `remark`      VARCHAR(255)  DEFAULT NULL,
  `created_at`  DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_pay_bill` (`bill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='收退款流水';

-- -----------------------------------------------------------------------------
-- 18. marketing_campaign：门店营销活动（到店礼 / 分享有礼）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `marketing_campaign` (
  `id`               BIGINT       NOT NULL                    COMMENT '主键',
  `tenant_id`        BIGINT       NOT NULL                    COMMENT '门店',
  `code`             VARCHAR(64)  NOT NULL                    COMMENT '门店内唯一活动编码',
  `title`            VARCHAR(128) NOT NULL                    COMMENT '活动标题',
  `subtitle`         VARCHAR(255) DEFAULT NULL                COMMENT '副标题',
  `description`      VARCHAR(1000) DEFAULT NULL               COMMENT '活动说明',
  `reward_type`      VARCHAR(16)  NOT NULL                    COMMENT 'POINTS / COUPON',
  `reward_name`      VARCHAR(64)  NOT NULL                    COMMENT '奖励名称',
  `reward_value`     INT          NOT NULL                    COMMENT '积分数或代金券面额',
  `reward_threshold` VARCHAR(128) DEFAULT NULL                COMMENT '使用门槛',
  `min_spend`        DECIMAL(10,2) NOT NULL DEFAULT 0         COMMENT '最低消费金额',
  `valid_days`       INT           NOT NULL DEFAULT 30        COMMENT '领取后有效天数',
  `total_stock`      INT          NOT NULL DEFAULT 0          COMMENT '总库存',
  `claimed_count`    INT          NOT NULL DEFAULT 0          COMMENT '已领取数',
  `start_at`         DATETIME     DEFAULT NULL                COMMENT '开始时间',
  `end_at`           DATETIME     DEFAULT NULL                COMMENT '结束时间',
  `status`           TINYINT      NOT NULL DEFAULT 1          COMMENT '1 进行中 / 0 下线',
  `created_at`       DATETIME     DEFAULT NULL                COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_campaign_code` (`tenant_id`, `code`),
  KEY `idx_campaign_tenant_status` (`tenant_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='营销活动';

-- -----------------------------------------------------------------------------
-- 19. marketing_claim：营销奖励领取记录
--     ★ (tenant_id, campaign_id, patient_id) 唯一，防重复领取的最后一道闸门。
--       奖励信息冗余存储，活动改名或下线后历史记录仍完整。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `marketing_claim` (
  `id`             BIGINT       NOT NULL                   COMMENT '主键',
  `tenant_id`      BIGINT       NOT NULL                   COMMENT '门店',
  `campaign_id`    BIGINT       DEFAULT NULL               COMMENT '活动；为空表示门店手工发放',
  `patient_id`     BIGINT       NOT NULL                   COMMENT '患者（全局身份）',
  `patient_name`   VARCHAR(64)  DEFAULT NULL               COMMENT '领取人姓名',
  `phone_masked`   VARCHAR(32)  DEFAULT NULL               COMMENT '脱敏手机号',
  `source`         VARCHAR(16)  DEFAULT NULL               COMMENT 'SHARE / STORE / DIRECT',
  `referrer`       VARCHAR(64)  DEFAULT NULL               COMMENT '分享人标识（归因用）',
  `campaign_title` VARCHAR(128) DEFAULT NULL               COMMENT '活动标题（冗余）',
  `store_name`     VARCHAR(128) DEFAULT NULL               COMMENT '门店名称（冗余）',
  `reward_type`    VARCHAR(16)  DEFAULT NULL               COMMENT 'POINTS / COUPON',
  `reward_name`    VARCHAR(64)  DEFAULT NULL               COMMENT '奖励名称',
  `reward_value`   INT          DEFAULT NULL               COMMENT '积分数或面额',
  `reward_unit`    VARCHAR(16)  DEFAULT NULL               COMMENT '积分 / 元',
  `reward_code`    VARCHAR(64)  DEFAULT NULL               COMMENT '权益码',
  `status`         VARCHAR(16)  DEFAULT NULL               COMMENT 'GRANTED / LOCKED / USED / VOID',
  `min_spend`      DECIMAL(10,2) NOT NULL DEFAULT 0        COMMENT '领取时固化的最低消费',
  `valid_from`     DATETIME     DEFAULT NULL               COMMENT '生效时间',
  `valid_to`       DATETIME     DEFAULT NULL               COMMENT '失效时间',
  `bill_id`        BIGINT       DEFAULT NULL               COMMENT '占用或核销的收费单',
  `redeem_amount`  DECIMAL(10,2) DEFAULT NULL              COMMENT '实际抵扣金额',
  `used_by`        VARCHAR(64)  DEFAULT NULL               COMMENT '核销操作人',
  `used_at`        DATETIME     DEFAULT NULL               COMMENT '核销时间',
  `created_at`     DATETIME     DEFAULT NULL               COMMENT '领取时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_campaign_claim` (`tenant_id`, `campaign_id`, `patient_id`),
  UNIQUE KEY `uk_claim_reward_code` (`tenant_id`, `reward_code`),
  KEY `idx_claim_patient_time` (`patient_id`, `created_at`),
  KEY `idx_claim_bill` (`bill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='营销奖励领取记录';

CREATE TABLE IF NOT EXISTS `coupon_redeem_log` (
  `id`              BIGINT        NOT NULL,
  `tenant_id`       BIGINT        NOT NULL                COMMENT '门店',
  `claim_id`        BIGINT        NOT NULL                COMMENT '券实例',
  `bill_id`         BIGINT        DEFAULT NULL            COMMENT '收费单',
  `action`          VARCHAR(16)   NOT NULL                COMMENT 'REDEEM / RELEASE',
  `amount`          DECIMAL(10,2) NOT NULL DEFAULT 0      COMMENT '抵扣金额',
  `operator`        VARCHAR(64)   DEFAULT NULL            COMMENT '操作人',
  `idempotency_key` VARCHAR(128)  NOT NULL                COMMENT '幂等键',
  `remark`          VARCHAR(255)  DEFAULT NULL,
  `created_at`      DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_coupon_log_idem` (`idempotency_key`),
  KEY `idx_coupon_log_claim` (`claim_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='代金券核销记录';

CREATE TABLE IF NOT EXISTS `patient_points` (
  `id`         BIGINT      NOT NULL,
  `tenant_id`  BIGINT      NOT NULL                COMMENT '门店',
  `patient_id` BIGINT      NOT NULL                COMMENT '小程序患者（全局身份）',
  `balance`    INT         NOT NULL DEFAULT 0      COMMENT '当前积分余额',
  `updated_at` DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_points_tenant_patient` (`tenant_id`, `patient_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='门店积分账户';

CREATE TABLE IF NOT EXISTS `points_txn` (
  `id`              BIGINT       NOT NULL,
  `tenant_id`       BIGINT       NOT NULL                COMMENT '门店',
  `patient_id`      BIGINT       NOT NULL                COMMENT '小程序患者',
  `type`            VARCHAR(16)  NOT NULL                COMMENT 'GRANT/SHARE/CAMPAIGN/RELEASE 增加，DEDUCT/REDEEM 减少',
  `amount`          INT          NOT NULL                COMMENT '变动积分（正数）',
  `balance_after`   INT          NOT NULL                COMMENT '变动后余额',
  `bill_id`         BIGINT       DEFAULT NULL            COMMENT '关联收费单',
  `operator`        VARCHAR(64)  DEFAULT NULL            COMMENT '操作人',
  `idempotency_key` VARCHAR(128) NOT NULL                COMMENT '幂等键',
  `remark`          VARCHAR(255) DEFAULT NULL,
  `created_at`      DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_points_txn_idem` (`idempotency_key`),
  KEY `idx_points_txn_patient` (`tenant_id`, `patient_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='积分流水';

-- -----------------------------------------------------------------------------
-- 增量升级（已有数据库执行一次；全新初始化可忽略）
-- 单点登录：同一账号只保留一个有效会话，再次登录会覆盖旧会话号
-- ALTER TABLE `sys_user` ADD COLUMN `session_id` VARCHAR(64) DEFAULT NULL
--   COMMENT '当前有效会话号（单点登录，再次登录会覆盖）' AFTER `last_login_at`;
-- -----------------------------------------------------------------------------

-- -----------------------------------------------------------------------------
-- 20. doctor_shift：医生班次与停诊（v7）
--     ★ (tenant_id, doctor_id, shift_date, start_time) 唯一：同一医生同一时段只有一条班次。
--       status=OFF 表示停诊，已有确认预约的时段不允许直接停诊。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `doctor_shift` (
  `id`           BIGINT       NOT NULL                   COMMENT '主键',
  `tenant_id`    BIGINT       NOT NULL                   COMMENT '门店',
  `doctor_id`    BIGINT       NOT NULL                   COMMENT '医生',
  `doctor_name`  VARCHAR(64)  DEFAULT NULL               COMMENT '医生姓名快照',
  `shift_date`   DATE         NOT NULL                   COMMENT '出诊日期',
  `start_time`   VARCHAR(8)   NOT NULL                   COMMENT '开始 HH:mm',
  `end_time`     VARCHAR(8)   DEFAULT NULL               COMMENT '结束 HH:mm',
  `slot_minutes` INT          NOT NULL DEFAULT 30        COMMENT '号源粒度（分钟）',
  `status`       VARCHAR(16)  NOT NULL DEFAULT 'NORMAL'  COMMENT 'NORMAL 正常 / OFF 停诊',
  `reason`       VARCHAR(255) DEFAULT NULL               COMMENT '停诊或调整原因',
  `created_by`   VARCHAR(64)  DEFAULT NULL               COMMENT '创建人',
  `created_at`   DATETIME     DEFAULT NULL               COMMENT '创建时间',
  `updated_at`   DATETIME     DEFAULT NULL               COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_shift_slot` (`tenant_id`, `doctor_id`, `shift_date`, `start_time`),
  KEY `idx_shift_date` (`tenant_id`, `shift_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='医生排班与停诊';

-- -----------------------------------------------------------------------------
-- 21. appointment_log：预约变更轨迹（v7）
--     改约用"原单置 RESCHEDULED + 新单落库"实现，轨迹写这里，不覆盖历史。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `appointment_log` (
  `id`             BIGINT       NOT NULL               COMMENT '主键',
  `tenant_id`      BIGINT       NOT NULL               COMMENT '门店',
  `appointment_id` BIGINT       NOT NULL               COMMENT '预约单',
  `action`         VARCHAR(20)  NOT NULL               COMMENT 'CREATE/RESCHEDULE/CANCEL/STATUS',
  `from_date`      DATE         DEFAULT NULL           COMMENT '原就诊日期',
  `from_time`      VARCHAR(8)   DEFAULT NULL           COMMENT '原就诊时间',
  `to_date`        DATE         DEFAULT NULL           COMMENT '新就诊日期',
  `to_time`        VARCHAR(8)   DEFAULT NULL           COMMENT '新就诊时间',
  `reason`         VARCHAR(255) DEFAULT NULL           COMMENT '原因',
  `operator`       VARCHAR(64)  DEFAULT NULL           COMMENT '操作人',
  `created_at`     DATETIME     DEFAULT NULL           COMMENT '操作时间',
  PRIMARY KEY (`id`),
  KEY `idx_appt_log` (`appointment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='预约变更轨迹';

-- -----------------------------------------------------------------------------
-- 22. follow_up_rule：按治疗项目生成回访任务的规则（v7）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `follow_up_rule` (
  `id`              BIGINT       NOT NULL               COMMENT '主键',
  `tenant_id`       BIGINT       NOT NULL               COMMENT '门店',
  `project_keyword` VARCHAR(128) NOT NULL               COMMENT '项目名关键字，命中即生成任务',
  `offset_days`     INT          NOT NULL DEFAULT 0     COMMENT '就诊后第几天回访',
  `channel`         VARCHAR(20)  DEFAULT 'PHONE'        COMMENT 'PHONE / AI_CALL / WECHAT',
  `template`        VARCHAR(500) DEFAULT NULL           COMMENT '话术模板',
  `status`          TINYINT      NOT NULL DEFAULT 1     COMMENT '1 启用 / 0 停用',
  `created_at`      DATETIME     DEFAULT NULL           COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fu_rule` (`tenant_id`, `project_keyword`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='回访生成规则';

-- -----------------------------------------------------------------------------
-- 23. follow_up_task：回访任务（v7）
--     ★ source_key 唯一：同一就诊同一规则只生成一次，重复点"生成"不会刷屏。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `follow_up_task` (
  `id`                BIGINT        NOT NULL              COMMENT '主键',
  `tenant_id`         BIGINT        NOT NULL              COMMENT '门店',
  `clinic_patient_id` BIGINT        NOT NULL              COMMENT '患者档案',
  `patient_name`      VARCHAR(64)   DEFAULT NULL          COMMENT '患者姓名快照',
  `phone_masked`      VARCHAR(32)   DEFAULT NULL          COMMENT '脱敏手机号',
  `visit_id`          BIGINT        DEFAULT NULL          COMMENT '来源就诊',
  `project_name`      VARCHAR(128)  DEFAULT NULL          COMMENT '治疗项目',
  `due_date`          DATE          NOT NULL              COMMENT '应回访日期',
  `type`              VARCHAR(20)   DEFAULT 'POSTOP'      COMMENT 'POSTOP / RECALL / PROJECT',
  `channel`           VARCHAR(20)   DEFAULT 'PHONE'       COMMENT 'PHONE / AI_CALL / WECHAT',
  `assignee`          VARCHAR(64)   DEFAULT NULL          COMMENT '负责人',
  `status`            VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / DONE / CANCELLED',
  `result`            VARCHAR(1000) DEFAULT NULL          COMMENT '回访结果',
  `remark`            VARCHAR(500)  DEFAULT NULL          COMMENT '备注',
  `completed_at`      DATETIME      DEFAULT NULL          COMMENT '完成时间',
  `source_key`        VARCHAR(128)  DEFAULT NULL          COMMENT '幂等键：visit + rule',
  `created_by`        VARCHAR(64)   DEFAULT NULL          COMMENT '创建人',
  `created_at`        DATETIME      DEFAULT NULL          COMMENT '创建时间',
  `updated_at`        DATETIME      DEFAULT NULL          COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fu_source` (`tenant_id`, `source_key`),
  KEY `idx_fu_due` (`tenant_id`, `status`, `due_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='回访随访任务';

-- -----------------------------------------------------------------------------
-- 24. patient_account / account_txn：预交款账户与流水（v7）
--     ★ 余额只由流水累加回写，不信任前端传来的 balance。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `patient_account` (
  `id`                BIGINT        NOT NULL            COMMENT '主键',
  `tenant_id`         BIGINT        NOT NULL            COMMENT '门店',
  `clinic_patient_id` BIGINT        NOT NULL            COMMENT '患者档案',
  `balance`           DECIMAL(12,2) NOT NULL DEFAULT 0  COMMENT '当前余额',
  `updated_at`        DATETIME      DEFAULT NULL        COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pa_patient` (`tenant_id`, `clinic_patient_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='患者预交款账户';

CREATE TABLE IF NOT EXISTS `account_txn` (
  `id`                BIGINT        NOT NULL            COMMENT '主键',
  `tenant_id`         BIGINT        NOT NULL            COMMENT '门店',
  `account_id`        BIGINT        NOT NULL            COMMENT '账户',
  `clinic_patient_id` BIGINT        NOT NULL            COMMENT '患者档案',
  `type`              VARCHAR(16)   NOT NULL            COMMENT 'RECHARGE / PAY / REFUND',
  `amount`            DECIMAL(12,2) NOT NULL            COMMENT '金额',
  `balance_after`     DECIMAL(12,2) NOT NULL            COMMENT '变动后余额',
  `bill_id`           BIGINT        DEFAULT NULL        COMMENT '关联账单',
  `method`            VARCHAR(20)   DEFAULT NULL        COMMENT '资金方式',
  `operator`          VARCHAR(64)   DEFAULT NULL        COMMENT '操作人',
  `remark`            VARCHAR(255)  DEFAULT NULL        COMMENT '备注',
  `created_at`        DATETIME      DEFAULT NULL        COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_at_account` (`account_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='预交款流水';

-- -----------------------------------------------------------------------------
-- 25. inventory_item / batch / txn：耗材库房（v7）
--     ★ 出库按效期 FIFO 扣批次，库存不足直接拒绝；盘点差额单独记账。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `inventory_item` (
  `id`           BIGINT        NOT NULL               COMMENT '主键',
  `tenant_id`    BIGINT        NOT NULL               COMMENT '门店',
  `sku`          VARCHAR(64)   NOT NULL               COMMENT '耗材编码',
  `name`         VARCHAR(128)  NOT NULL               COMMENT '耗材名称',
  `category`     VARCHAR(64)   DEFAULT NULL           COMMENT '分类',
  `spec`         VARCHAR(128)  DEFAULT NULL           COMMENT '规格',
  `unit`         VARCHAR(16)   DEFAULT NULL           COMMENT '单位',
  `safety_stock` DECIMAL(12,2) NOT NULL DEFAULT 0     COMMENT '安全库存，低于即预警',
  `status`       TINYINT       NOT NULL DEFAULT 1     COMMENT '1 启用 / 0 停用',
  `created_at`   DATETIME      DEFAULT NULL           COMMENT '创建时间',
  `updated_at`   DATETIME      DEFAULT NULL           COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_inv_sku` (`tenant_id`, `sku`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='耗材档案';

CREATE TABLE IF NOT EXISTS `inventory_batch` (
  `id`          BIGINT        NOT NULL               COMMENT '主键',
  `tenant_id`   BIGINT        NOT NULL               COMMENT '门店',
  `item_id`     BIGINT        NOT NULL               COMMENT '耗材',
  `batch_no`    VARCHAR(64)   NOT NULL               COMMENT '批号',
  `quantity`    DECIMAL(12,2) NOT NULL DEFAULT 0     COMMENT '结存数量',
  `unit_cost`   DECIMAL(12,2) DEFAULT NULL           COMMENT '单位成本',
  `expiry_date` DATE          DEFAULT NULL           COMMENT '有效期至',
  `created_at`  DATETIME      DEFAULT NULL           COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_inv_batch` (`tenant_id`, `item_id`, `batch_no`),
  KEY `idx_inv_batch_exp` (`tenant_id`, `expiry_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='耗材批次与效期';

CREATE TABLE IF NOT EXISTS `inventory_txn` (
  `id`         BIGINT        NOT NULL               COMMENT '主键',
  `tenant_id`  BIGINT        NOT NULL               COMMENT '门店',
  `item_id`    BIGINT        NOT NULL               COMMENT '耗材',
  `batch_id`   BIGINT        DEFAULT NULL           COMMENT '批次',
  `type`       VARCHAR(12)   NOT NULL               COMMENT 'IN 入库 / OUT 领用 / ADJUST 盘点',
  `quantity`   DECIMAL(12,2) NOT NULL               COMMENT '变动数量',
  `before_qty` DECIMAL(12,2) DEFAULT NULL           COMMENT '变动前结存',
  `after_qty`  DECIMAL(12,2) DEFAULT NULL           COMMENT '变动后结存',
  `operator`   VARCHAR(64)   DEFAULT NULL           COMMENT '操作人',
  `remark`     VARCHAR(255)  DEFAULT NULL           COMMENT '备注',
  `created_at` DATETIME      DEFAULT NULL           COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_inv_txn_item` (`item_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='库存出入库流水';

-- -----------------------------------------------------------------------------
-- 38. feedback：使用反馈
--     商户在后台提交问题与建议，平台运营查看后回复。
--     按 tenant_id 隔离，商户只能看本店；平台查询不带门店上下文，可看全部。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `feedback` (
  `id`         BIGINT        NOT NULL                 COMMENT '主键',
  `tenant_id`  BIGINT        NOT NULL                 COMMENT '门店',
  `user_id`    BIGINT        DEFAULT NULL             COMMENT '提交人账号',
  `user_name`  VARCHAR(64)   DEFAULT NULL             COMMENT '提交人展示名（冗余）',
  `category`   VARCHAR(32)   DEFAULT '其他'           COMMENT '功能建议/使用问题/数据错误/其他',
  `content`    VARCHAR(2000) NOT NULL                 COMMENT '反馈内容',
  `contact`    VARCHAR(64)   DEFAULT NULL             COMMENT '可选联系方式',
  `status`     VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待处理 / REPLIED 已回复',
  `reply`      VARCHAR(2000) DEFAULT NULL             COMMENT '运营回复',
  `replied_by` VARCHAR(64)   DEFAULT NULL             COMMENT '回复人',
  `replied_at` DATETIME      DEFAULT NULL             COMMENT '回复时间',
  `created_at` DATETIME      DEFAULT NULL             COMMENT '提交时间',
  `updated_at` DATETIME      DEFAULT NULL             COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_feedback_tenant` (`tenant_id`, `created_at`),
  KEY `idx_feedback_status` (`status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='商户使用反馈';

-- -----------------------------------------------------------------------------
-- 39. treatment_plan：治疗计划主表（种植 / 正畸 / 多阶段疗程）
--     总价由项目明细汇总，已收金额由分期收款核销回写。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `treatment_plan` (
  `id`                BIGINT        NOT NULL,
  `tenant_id`         BIGINT        NOT NULL              COMMENT '门店',
  `clinic_patient_id` BIGINT        NOT NULL              COMMENT '患者档案',
  `plan_no`           VARCHAR(32)   NOT NULL              COMMENT '方案编号，门店内唯一',
  `title`             VARCHAR(128)  NOT NULL              COMMENT '方案名称',
  `diagnosis`         VARCHAR(500)  DEFAULT NULL          COMMENT '诊断 / 方案概述',
  `doctor_id`         BIGINT        DEFAULT NULL,
  `doctor_name`       VARCHAR(64)   DEFAULT NULL,
  `start_date`        DATE          DEFAULT NULL,
  `end_date`          DATE          DEFAULT NULL          COMMENT '预计完成日期',
  `tooth_positions`   VARCHAR(200)  DEFAULT NULL          COMMENT '涉及牙位（FDI），由项目明细派生',
  `status`            VARCHAR(20)   NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/ACTIVE/COMPLETED/CANCELLED',
  `total_amount`      DECIMAL(12,2) NOT NULL DEFAULT 0     COMMENT '项目明细合计，服务端计算',
  `paid_amount`       DECIMAL(12,2) NOT NULL DEFAULT 0     COMMENT '已核销分期合计',
  `remark`            VARCHAR(500)  DEFAULT NULL,
  `created_by`        VARCHAR(64)   DEFAULT NULL,
  `created_at`        DATETIME      DEFAULT NULL,
  `updated_at`        DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tp_no` (`tenant_id`, `plan_no`),
  KEY `idx_tp_tenant_patient` (`tenant_id`, `clinic_patient_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='治疗计划';

-- 40. treatment_plan_stage：阶段（一期手术 / 二期修复 / 每月复诊）
CREATE TABLE IF NOT EXISTS `treatment_plan_stage` (
  `id`           BIGINT       NOT NULL,
  `tenant_id`    BIGINT       NOT NULL,
  `plan_id`      BIGINT       NOT NULL,
  `seq`          INT          NOT NULL                 COMMENT '服务端按提交顺序编号',
  `name`         VARCHAR(128) NOT NULL,
  `planned_date` DATE         DEFAULT NULL,
  `status`       VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/IN_PROGRESS/DONE/SKIPPED',
  `remark`       VARCHAR(255) DEFAULT NULL,
  `completed_at` DATETIME     DEFAULT NULL,
  `created_at`   DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tps_plan_seq` (`plan_id`, `seq`),
  KEY `idx_tps_plan` (`plan_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='治疗计划阶段';

-- 41. treatment_plan_item：阶段内处置项目，可按牙位记录
CREATE TABLE IF NOT EXISTS `treatment_plan_item` (
  `id`         BIGINT        NOT NULL,
  `tenant_id`  BIGINT        NOT NULL,
  `plan_id`    BIGINT        NOT NULL,
  `stage_id`   BIGINT        NOT NULL,
  `item_name`  VARCHAR(128)  NOT NULL,
  `tooth_code` VARCHAR(4)    DEFAULT NULL              COMMENT 'FDI 牙位，可为空表示不针对具体牙',
  `quantity`   DECIMAL(10,2) NOT NULL DEFAULT 1,
  `unit_price` DECIMAL(10,2) NOT NULL DEFAULT 0,
  `amount`     DECIMAL(12,2) NOT NULL DEFAULT 0        COMMENT 'quantity × unit_price，服务端计算',
  `remark`     VARCHAR(255)  DEFAULT NULL,
  `created_at` DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_tpi_plan` (`plan_id`),
  KEY `idx_tpi_tooth` (`tenant_id`, `tooth_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='治疗计划项目';

-- 42. treatment_plan_payment：分期收款计划，核销必须关联真实收费单
CREATE TABLE IF NOT EXISTS `treatment_plan_payment` (
  `id`          BIGINT        NOT NULL,
  `tenant_id`   BIGINT        NOT NULL,
  `plan_id`     BIGINT        NOT NULL,
  `seq`         INT           NOT NULL,
  `name`        VARCHAR(128)  NOT NULL,
  `due_date`    DATE          DEFAULT NULL,
  `amount`      DECIMAL(12,2) NOT NULL DEFAULT 0,
  `status`      VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PAID/WAIVED',
  `paid_amount` DECIMAL(12,2) NOT NULL DEFAULT 0,
  `paid_at`     DATETIME      DEFAULT NULL,
  `bill_id`     BIGINT        DEFAULT NULL              COMMENT '核销到的收费单；退款后解绑重核',
  `remark`      VARCHAR(255)  DEFAULT NULL,
  `created_at`  DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tpp_plan_seq` (`plan_id`, `seq`),
  KEY `idx_tpp_plan` (`plan_id`),
  KEY `idx_tpp_bill` (`tenant_id`, `bill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='治疗计划分期收款';

-- -----------------------------------------------------------------------------
-- v21 分享短链与邀请奖励
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `share_link` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL                COMMENT '门店',
  `patient_id`  BIGINT       NOT NULL                COMMENT '推荐人（小程序患者全局身份）',
  `code`        VARCHAR(16)  NOT NULL                COMMENT '短码，用于 /s/{code} 与小程序码 scene=r={code}',
  `status`      VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
  `visit_count` INT          NOT NULL DEFAULT 0,
  `expire_at`   DATETIME     DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `updated_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_share_link_code` (`code`),
  KEY `idx_share_link_owner` (`tenant_id`, `patient_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='患者分享短链';

CREATE TABLE IF NOT EXISTS `share_reward` (
  `id`          BIGINT      NOT NULL,
  `tenant_id`   BIGINT      NOT NULL                COMMENT '门店',
  `referrer_id` BIGINT      NOT NULL                COMMENT '获得积分的推荐人',
  `invitee_id`  BIGINT      NOT NULL                COMMENT '通过分享进入的好友',
  `link_code`   VARCHAR(16) DEFAULT NULL,
  `points`      INT         NOT NULL,
  `created_at`  DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_share_reward_invitee` (`tenant_id`, `invitee_id`),
  KEY `idx_share_reward_referrer` (`tenant_id`, `referrer_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='分享邀请奖励记录';

-- -----------------------------------------------------------------------------
-- v22 口腔专科检查与知情同意（借鉴单店版 DentOS 的门诊细化设计）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `oral_exam` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL                COMMENT '门店',
  `clinic_patient_id` BIGINT       NOT NULL                COMMENT '门诊档案',
  `exam_date`         DATE         NOT NULL                COMMENT '检查日期',
  `doctor_id`         BIGINT       DEFAULT NULL,
  `doctor_name`       VARCHAR(64)  DEFAULT NULL,
  `health_level`      VARCHAR(16)  NOT NULL                COMMENT '健康/良好/一般/不佳',
  `next_followup`     DATE         DEFAULT NULL,
  `note`              VARCHAR(500) DEFAULT NULL,
  `created_by`        VARCHAR(64)  DEFAULT NULL,
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_oral_exam_patient` (`tenant_id`, `clinic_patient_id`, `exam_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='口腔专科检查主表';

CREATE TABLE IF NOT EXISTS `oral_exam_finding` (
  `id`           BIGINT       NOT NULL,
  `tenant_id`    BIGINT       NOT NULL,
  `exam_id`      BIGINT       NOT NULL,
  `tooth_code`   VARCHAR(4)   NOT NULL                COMMENT 'FDI 牙位，如 36',
  `symptom`      VARCHAR(200) NOT NULL                COMMENT '检查所见',
  `severity`     VARCHAR(16)  DEFAULT NULL            COMMENT '较轻/中等/严重',
  `suggest_time` VARCHAR(64)  DEFAULT NULL,
  `note`         VARCHAR(200) DEFAULT NULL,
  `created_at`   DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_oral_finding_tooth` (`exam_id`, `tooth_code`),
  KEY `idx_oral_finding_tooth` (`tenant_id`, `tooth_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='口腔检查逐牙发现';

CREATE TABLE IF NOT EXISTS `consent_template` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL,
  `code`        VARCHAR(64)  NOT NULL                COMMENT 'BUILTIN_ / CUSTOM_ 前缀',
  `name`        VARCHAR(100) NOT NULL,
  `category`    VARCHAR(32)  NOT NULL,
  `content`     TEXT         NOT NULL,
  `builtin`     INT          NOT NULL DEFAULT 0,
  `sort_no`     INT          NOT NULL DEFAULT 0,
  `status`      INT          NOT NULL DEFAULT 1,
  `created_by`  VARCHAR(64)  DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `updated_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_consent_template_code` (`tenant_id`, `code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='知情同意书模板';

CREATE TABLE IF NOT EXISTS `consent_document` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL,
  `clinic_patient_id` BIGINT       NOT NULL,
  `visit_id`          BIGINT       DEFAULT NULL,
  `template_id`       BIGINT       NOT NULL,
  `template_name`     VARCHAR(100) NOT NULL,
  `content`           TEXT         NOT NULL            COMMENT '签署时模板正文快照',
  `signer`            VARCHAR(64)  NOT NULL,
  `sign_method`       VARCHAR(16)  NOT NULL            COMMENT 'ELECTRONIC/PAPER',
  `signed_at`         DATETIME     NOT NULL,
  `status`            VARCHAR(16)  NOT NULL DEFAULT 'SIGNED',
  `void_reason`       VARCHAR(200) DEFAULT NULL,
  `remark`            VARCHAR(255) DEFAULT NULL,
  `created_by`        VARCHAR(64)  DEFAULT NULL,
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_consent_doc_patient` (`tenant_id`, `clinic_patient_id`, `signed_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='已签署知情同意书';

-- ==================== v25：门店自带大模型凭证与 AI 助理用量 ====================
CREATE TABLE IF NOT EXISTS `tenant_llm_config` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL            COMMENT '门店，受租户插件隔离',
  `provider`    VARCHAR(32)  NOT NULL DEFAULT 'DEEPSEEK',
  `model`       VARCHAR(128) NOT NULL DEFAULT 'deepseek-chat' COMMENT '模型名，门店可选',
  `base_url`    VARCHAR(512) NOT NULL DEFAULT 'https://api.deepseek.com' COMMENT 'OpenAI兼容网关地址',
  `key_cipher`  VARCHAR(512) NOT NULL            COMMENT 'AES-256-GCM 密文，明文永不入库',
  `key_mask`    VARCHAR(64)  NOT NULL            COMMENT '仅用于界面回显的脱敏掩码',
  `status`      TINYINT      NOT NULL DEFAULT 1  COMMENT '1 启用 / 0 停用',
  `created_by`  BIGINT       DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `updated_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_llm_config` (`tenant_id`, `provider`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='门店自带大模型凭证(BYOK)';

CREATE TABLE IF NOT EXISTS `ai_assistant_usage` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL      COMMENT '门店，受租户插件隔离',
  `user_id`           BIGINT       DEFAULT NULL,
  `call_type`         VARCHAR(32)  NOT NULL DEFAULT 'CLASSIFY',
  `status`            VARCHAR(16)  NOT NULL      COMMENT 'SUCCESS/FAIL/FALLBACK',
  `error_code`        VARCHAR(32)  DEFAULT NULL  COMMENT '固定错误码，禁止存错误详情',
  `prompt_tokens`     INT          NOT NULL DEFAULT 0,
  `completion_tokens` INT          NOT NULL DEFAULT 0,
  `latency_ms`        INT          NOT NULL DEFAULT 0,
  `created_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_ai_assistant_usage_tenant_time` (`tenant_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='AI报表助理大模型调用流水';

-- -----------------------------------------------------------------------------
-- v30 影像中心（由智齿云影像模块改造迁移）：检查单 + 阅片标注 + 诊断报告
--     片子文件仍存 record_attachment，这里只存业务索引与结论
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `imaging_study` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL                COMMENT '门店',
  `clinic_patient_id` BIGINT       NOT NULL                COMMENT '门诊档案',
  `record_id`         BIGINT       DEFAULT NULL            COMMENT '关联电子病历，可空',
  `attachment_id`     BIGINT       NOT NULL                COMMENT '片子文件（record_attachment）',
  `image_type`        VARCHAR(20)  NOT NULL DEFAULT 'OTHER' COMMENT 'PANORAMIC/CEPH/INTRAORAL/PERIAPICAL/CBCT/OTHER',
  `shot_date`         DATE         NOT NULL                COMMENT '拍摄日期',
  `body_part`         VARCHAR(64)  DEFAULT NULL            COMMENT '拍摄部位',
  `device`            VARCHAR(64)  DEFAULT NULL            COMMENT '拍摄设备',
  `remark`            VARCHAR(255) DEFAULT NULL,
  `status`            VARCHAR(16)  NOT NULL DEFAULT 'WAITING' COMMENT 'WAITING 待出报告 / REPORTED 已出报告',
  `deleted`           TINYINT      NOT NULL DEFAULT 0      COMMENT '软删',
  `created_by`        VARCHAR(64)  DEFAULT NULL,
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_imaging_study_attachment` (`attachment_id`),
  KEY `idx_imaging_study_patient` (`tenant_id`, `clinic_patient_id`, `shot_date`),
  KEY `idx_imaging_study_status` (`tenant_id`, `status`, `shot_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='影像检查单';

CREATE TABLE IF NOT EXISTS `imaging_annotation` (
  `id`         BIGINT       NOT NULL,
  `tenant_id`  BIGINT       NOT NULL,
  `study_id`   BIGINT       NOT NULL                COMMENT '检查单',
  `anno_type`  VARCHAR(16)  NOT NULL                COMMENT 'TEXT/DISTANCE/RECT',
  `label`      VARCHAR(200) DEFAULT NULL,
  `data_json`  TEXT         NOT NULL                COMMENT '归一化坐标 JSON（0~1）',
  `color`      VARCHAR(16)  DEFAULT NULL,
  `created_by` VARCHAR(64)  DEFAULT NULL,
  `created_at` DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_imaging_anno_study` (`tenant_id`, `study_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='影像阅片标注';

CREATE TABLE IF NOT EXISTS `imaging_report` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL,
  `study_id`          BIGINT       NOT NULL                COMMENT '一份影像一份报告',
  `clinic_patient_id` BIGINT       NOT NULL,
  `findings`          TEXT         DEFAULT NULL            COMMENT '检查所见',
  `conclusion`        TEXT         DEFAULT NULL            COMMENT '诊断意见',
  `suggestion`        TEXT         DEFAULT NULL            COMMENT '处理建议',
  `report_doctor`     VARCHAR(64)  DEFAULT NULL,
  `status`            VARCHAR(16)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT / FINAL',
  `reported_at`       DATETIME     DEFAULT NULL,
  `created_by`        VARCHAR(64)  DEFAULT NULL,
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_imaging_report_study` (`study_id`),
  KEY `idx_imaging_report_patient` (`tenant_id`, `clinic_patient_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='影像诊断报告';

-- 主键按当前最大值递增，避免与老库里已被占用的固定 ID 冲突而被 INSERT IGNORE 静默跳过
SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'imaging:view',   '影像中心',       'MENU',   NULL, 'imaging', 'xray', 95, 1),
(@perm_base + 2, 'imaging:manage', '影像归档与报告', 'ACTION', NULL, NULL, NULL, 218, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'imaging:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'imaging:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'imaging:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'imaging:manage'),
(@role_perm_base + 5, 'STAFF',          'imaging:view');

-- -----------------------------------------------------------------------------
-- v31 技工加工 / 义齿追踪（由智齿云技加工模块改造迁移）：加工厂 + 预设 + 加工单
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `lab_vendor` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL                COMMENT '门店',
  `name`        VARCHAR(64)  NOT NULL                COMMENT '加工厂名称',
  `contact`     VARCHAR(32)  DEFAULT NULL            COMMENT '联系人',
  `phone`       VARCHAR(32)  DEFAULT NULL,
  `address`     VARCHAR(255) DEFAULT NULL,
  `cycle_days`  INT          NOT NULL DEFAULT 7      COMMENT '默认加工周期（天）',
  `status`      TINYINT      NOT NULL DEFAULT 1      COMMENT '1 合作中 / 0 停用',
  `remark`      VARCHAR(255) DEFAULT NULL,
  `created_by`  VARCHAR(64)  DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `updated_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_lab_vendor_name` (`tenant_id`, `name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='技工加工厂';

CREATE TABLE IF NOT EXISTS `denture_preset` (
  `id`         BIGINT      NOT NULL,
  `tenant_id`  BIGINT      NOT NULL,
  `preset_type`  VARCHAR(16) NOT NULL             COMMENT 'PRODUCT / SHADE / STAGE / LAB',
  `preset_value` VARCHAR(64) NOT NULL,
  `sort_no`    INT         NOT NULL DEFAULT 0,
  `builtin`    TINYINT     NOT NULL DEFAULT 0     COMMENT '1 内置 / 0 门店自定义',
  `status`     TINYINT     NOT NULL DEFAULT 1,
  `created_at` DATETIME    DEFAULT NULL,
  `updated_at` DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_denture_preset` (`tenant_id`, `preset_type`, `preset_value`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='义齿加工预设';

CREATE TABLE IF NOT EXISTS `denture_order` (
  `id`                BIGINT        NOT NULL,
  `tenant_id`         BIGINT        NOT NULL,
  `clinic_patient_id` BIGINT        NOT NULL                COMMENT '门诊档案',
  `record_id`         BIGINT        DEFAULT NULL,
  `order_no`          VARCHAR(32)   NOT NULL                COMMENT '加工单号',
  `vendor_id`         BIGINT        DEFAULT NULL,
  `vendor_name`       VARCHAR(64)   DEFAULT NULL            COMMENT '厂名快照',
  `product_type`      VARCHAR(64)   NOT NULL,
  `tooth_codes`       VARCHAR(255)  DEFAULT NULL            COMMENT 'FDI 牙位，逗号分隔',
  `shade`             VARCHAR(32)   DEFAULT NULL,
  `material`          VARCHAR(64)   DEFAULT NULL,
  `quantity`          INT           NOT NULL DEFAULT 1,
  `unit_price`        DECIMAL(10,2) NOT NULL DEFAULT 0,
  `amount`            DECIMAL(10,2) NOT NULL DEFAULT 0      COMMENT '服务端重算 = 单价 × 数量',
  `order_date`        DATE          NOT NULL,
  `expected_date`     DATE          DEFAULT NULL,
  `received_date`     DATE          DEFAULT NULL,
  `try_in_date`       DATE          DEFAULT NULL,
  `completed_date`    DATE          DEFAULT NULL,
  `status`            VARCHAR(16)   NOT NULL DEFAULT 'ORDERED'
                                                           COMMENT 'ORDERED/PROCESSING/QC/SHIPPING/ARRIVED/TRIED/COMPLETED/CANCELLED',
  `deleted`           TINYINT       NOT NULL DEFAULT 0,
  `note`              VARCHAR(500)  DEFAULT NULL,
  `created_by`        VARCHAR(64)   DEFAULT NULL,
  `created_at`        DATETIME      DEFAULT NULL,
  `updated_at`        DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_denture_order_no` (`tenant_id`, `order_no`),
  KEY `idx_denture_order_patient` (`tenant_id`, `clinic_patient_id`, `order_date`),
  KEY `idx_denture_order_status` (`tenant_id`, `status`, `expected_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='义齿/技工加工单';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:denture:view',   '技工加工',     'MENU',   NULL, 'denture', 'lab',   96, 1),
(@perm_base + 2, 'clinic:denture:manage', '加工单与厂商', 'ACTION', NULL, NULL, NULL, 219, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:denture:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:denture:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:denture:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:denture:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:denture:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:denture:manage');

-- -----------------------------------------------------------------------------
-- v32 感控与设备：设备台账 + 维护记录 + 消毒灭菌 + 医疗废物
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `equipment` (
  `id`             BIGINT       NOT NULL,
  `tenant_id`      BIGINT       NOT NULL,
  `name`           VARCHAR(64)  NOT NULL,
  `category`       VARCHAR(32)  DEFAULT NULL,
  `brand`          VARCHAR(64)  DEFAULT NULL,
  `model`          VARCHAR(64)  DEFAULT NULL,
  `serial_no`      VARCHAR(64)  DEFAULT NULL,
  `location`       VARCHAR(64)  DEFAULT NULL,
  `owner`          VARCHAR(32)  DEFAULT NULL,
  `purchase_date`  DATE         DEFAULT NULL,
  `warranty_until` DATE         DEFAULT NULL,
  `status`         VARCHAR(16)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/REPAIR/OFFLINE/SCRAPPED',
  `remark`         VARCHAR(255) DEFAULT NULL,
  `deleted`        TINYINT      NOT NULL DEFAULT 0,
  `created_by`     VARCHAR(64)  DEFAULT NULL,
  `created_at`     DATETIME     DEFAULT NULL,
  `updated_at`     DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_equipment_status` (`tenant_id`, `status`),
  KEY `idx_equipment_warranty` (`tenant_id`, `warranty_until`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='设备台账';

CREATE TABLE IF NOT EXISTS `equipment_maintenance` (
  `id`            BIGINT        NOT NULL,
  `tenant_id`     BIGINT        NOT NULL,
  `equipment_id`  BIGINT        NOT NULL,
  `maint_type`    VARCHAR(16)   NOT NULL COMMENT 'MAINTENANCE/REPAIR/CALIBRATION',
  `done_date`     DATE          NOT NULL,
  `next_due_date` DATE          DEFAULT NULL,
  `cost`          DECIMAL(10,2) NOT NULL DEFAULT 0,
  `vendor`        VARCHAR(64)   DEFAULT NULL,
  `content`       VARCHAR(500)  DEFAULT NULL,
  `result`        VARCHAR(16)   NOT NULL DEFAULT 'OK' COMMENT 'OK/NG',
  `operator`      VARCHAR(32)   DEFAULT NULL,
  `created_at`    DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_maint_equipment` (`tenant_id`, `equipment_id`, `done_date`),
  KEY `idx_maint_due` (`tenant_id`, `next_due_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='设备维护记录';

CREATE TABLE IF NOT EXISTS `disinfection_record` (
  `id`             BIGINT       NOT NULL,
  `tenant_id`      BIGINT       NOT NULL,
  `batch_no`       VARCHAR(32)  NOT NULL,
  `method`         VARCHAR(16)  NOT NULL COMMENT 'STEAM/PLASMA/CHEMICAL/UV',
  `equipment_name` VARCHAR(64)  DEFAULT NULL,
  `started_at`     DATETIME     NOT NULL,
  `ended_at`       DATETIME     DEFAULT NULL,
  `temperature`    DECIMAL(6,2) DEFAULT NULL,
  `duration_min`   INT          DEFAULT NULL,
  `pack_count`     INT          NOT NULL DEFAULT 0,
  `monitor_result` VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PASS/FAIL',
  `operator`       VARCHAR(32)  DEFAULT NULL,
  `reviewer`       VARCHAR(32)  DEFAULT NULL,
  `remark`         VARCHAR(255) DEFAULT NULL,
  `created_by`     VARCHAR(64)  DEFAULT NULL,
  `created_at`     DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_disinfection_batch` (`tenant_id`, `batch_no`),
  KEY `idx_disinfection_time` (`tenant_id`, `started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='消毒灭菌记录';

CREATE TABLE IF NOT EXISTS `medical_waste_record` (
  `id`              BIGINT        NOT NULL,
  `tenant_id`       BIGINT        NOT NULL,
  `record_date`     DATE          NOT NULL,
  `category`        VARCHAR(16)   NOT NULL COMMENT 'INFECTIOUS/INJURIOUS/PATHOLOGICAL/PHARMACEUTICAL/CHEMICAL',
  `weight_kg`       DECIMAL(10,2) NOT NULL DEFAULT 0,
  `bag_count`       INT           NOT NULL DEFAULT 0,
  `box_count`       INT           NOT NULL DEFAULT 0,
  `handover_person` VARCHAR(32)   DEFAULT NULL,
  `receiver_org`    VARCHAR(64)   DEFAULT NULL,
  `manifest_no`     VARCHAR(64)   DEFAULT NULL,
  `disposal_method` VARCHAR(32)   DEFAULT NULL,
  `remark`          VARCHAR(255)  DEFAULT NULL,
  `created_by`      VARCHAR(64)   DEFAULT NULL,
  `created_at`      DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_waste_date` (`tenant_id`, `record_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='医疗废物记录';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:infection:view',   '感控与设备',     'MENU',   NULL, 'infection', 'shield', 97, 1),
(@perm_base + 2, 'clinic:infection:manage', '消毒医废与设备', 'ACTION', NULL, NULL, NULL, 220, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:infection:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:infection:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:infection:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:infection:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:infection:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:infection:manage');

-- -----------------------------------------------------------------------------
-- v33 消息触达：模板 + 发送记录
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `message_template` (
  `id`         BIGINT        NOT NULL,
  `tenant_id`  BIGINT        NOT NULL,
  `scene`      VARCHAR(24)   NOT NULL COMMENT 'APPOINT_REMIND/RECALL/PAYMENT/BIRTHDAY/FOLLOWUP/CUSTOM',
  `channel`    VARCHAR(12)   NOT NULL COMMENT 'SMS/WECHAT/INAPP',
  `title`      VARCHAR(100)  NOT NULL,
  `content`    VARCHAR(1000) NOT NULL COMMENT '支持 {patient} {date} {time}',
  `builtin`    TINYINT       NOT NULL DEFAULT 0,
  `status`     TINYINT       NOT NULL DEFAULT 1,
  `created_at` DATETIME      DEFAULT NULL,
  `updated_at` DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_message_template` (`tenant_id`, `scene`, `channel`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='消息模板';

CREATE TABLE IF NOT EXISTS `message_record` (
  `id`                BIGINT        NOT NULL,
  `tenant_id`         BIGINT        NOT NULL,
  `clinic_patient_id` BIGINT        DEFAULT NULL,
  `patient_name`      VARCHAR(64)   DEFAULT NULL,
  `phone`             VARCHAR(32)   DEFAULT NULL COMMENT '脱敏手机号',
  `channel`           VARCHAR(12)   NOT NULL,
  `scene`             VARCHAR(24)   DEFAULT NULL,
  `template_id`       BIGINT        DEFAULT NULL,
  `title`             VARCHAR(100)  DEFAULT NULL,
  `content`           VARCHAR(1000) NOT NULL,
  `status`            VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SENT/FAILED/READ',
  `remark`            VARCHAR(255)  DEFAULT NULL,
  `batch_no`          VARCHAR(32)   DEFAULT NULL,
  `sent_at`           DATETIME      DEFAULT NULL,
  `read_at`           DATETIME      DEFAULT NULL,
  `created_by`        VARCHAR(64)   DEFAULT NULL,
  `created_at`        DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_message_created` (`tenant_id`, `created_at`),
  KEY `idx_message_status` (`tenant_id`, `status`),
  KEY `idx_message_patient` (`tenant_id`, `clinic_patient_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='消息发送记录';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:message:view',   '消息触达',   'MENU',   NULL, 'message', 'message', 98, 1),
(@perm_base + 2, 'clinic:message:manage', '模板与发送', 'ACTION', NULL, NULL, NULL, 221, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:message:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:message:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:message:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:message:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:message:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:message:manage');

-- -----------------------------------------------------------------------------
-- v34 备份中心：备份配置 + 备份记录
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `backup_config` (
  `id`                  BIGINT       NOT NULL,
  `tenant_id`           BIGINT       NOT NULL,
  `auto_before_restore` TINYINT      NOT NULL DEFAULT 1,
  `auto_backup`         TINYINT      NOT NULL DEFAULT 1,
  `keep_days`           INT          NOT NULL DEFAULT 30,
  `dir`                 VARCHAR(255) DEFAULT NULL,
  `last_backup_at`      DATETIME     DEFAULT NULL,
  `last_backup_by`      VARCHAR(64)  DEFAULT NULL,
  `created_at`          DATETIME     DEFAULT NULL,
  `updated_at`          DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_backup_config` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='备份配置';

CREATE TABLE IF NOT EXISTS `backup_record` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL,
  `backup_no`   VARCHAR(32)  NOT NULL,
  `mode`        VARCHAR(16)  NOT NULL,
  `file_name`   VARCHAR(160) DEFAULT NULL,
  `dir`         VARCHAR(255) DEFAULT NULL,
  `size_bytes`  BIGINT       NOT NULL DEFAULT 0,
  `table_count` INT          NOT NULL DEFAULT 0,
  `row_count`   BIGINT       NOT NULL DEFAULT 0,
  `status`      VARCHAR(16)  NOT NULL,
  `remark`      VARCHAR(255) DEFAULT NULL,
  `created_by`  VARCHAR(64)  DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_backup_created` (`tenant_id`, `created_at`),
  UNIQUE KEY `uk_backup_no` (`tenant_id`, `backup_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='备份记录';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:backup:view',   '备份中心',   'MENU',   NULL, 'backup', 'database', 99, 1),
(@perm_base + 2, 'clinic:backup:manage', '备份与还原', 'ACTION', NULL, NULL, NULL, 222, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:backup:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:backup:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:backup:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:backup:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:backup:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:backup:manage');

-- -----------------------------------------------------------------------------
-- v35 咨询与转介：在线咨询会话 + 消息 + 患者转介
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `consult_session` (
  `id`                   BIGINT        NOT NULL,
  `tenant_id`            BIGINT        NOT NULL,
  `session_no`           VARCHAR(32)   NOT NULL,
  `patient_id`           BIGINT        DEFAULT NULL,
  `patient_name`         VARCHAR(64)   DEFAULT NULL,
  `phone`                VARCHAR(32)   DEFAULT NULL,
  `channel`              VARCHAR(16)   NOT NULL,
  `source`               VARCHAR(24)   DEFAULT NULL,
  `intent_item`          VARCHAR(128)  DEFAULT NULL,
  `content`              VARCHAR(1000) NOT NULL,
  `status`               VARCHAR(16)   NOT NULL DEFAULT 'NEW',
  `assigned_to`          VARCHAR(64)   DEFAULT NULL,
  `first_reply_at`       DATETIME      DEFAULT NULL,
  `converted_patient_id` BIGINT        DEFAULT NULL,
  `converted_at`         DATETIME      DEFAULT NULL,
  `remark`               VARCHAR(255)  DEFAULT NULL,
  `created_by`           VARCHAR(64)   DEFAULT NULL,
  `created_at`           DATETIME      DEFAULT NULL,
  `updated_at`           DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_consult_no` (`tenant_id`, `session_no`),
  KEY `idx_consult_status` (`tenant_id`, `status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='在线咨询会话';

CREATE TABLE IF NOT EXISTS `consult_message` (
  `id`          BIGINT        NOT NULL,
  `tenant_id`   BIGINT        NOT NULL,
  `session_id`  BIGINT        NOT NULL,
  `sender_role` VARCHAR(12)   NOT NULL,
  `content`     VARCHAR(1000) NOT NULL,
  `created_by`  VARCHAR(64)   DEFAULT NULL,
  `created_at`  DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_consult_msg` (`session_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='咨询会话消息';

CREATE TABLE IF NOT EXISTS `patient_referral` (
  `id`                  BIGINT        NOT NULL,
  `tenant_id`           BIGINT        NOT NULL,
  `referral_no`         VARCHAR(32)   NOT NULL,
  `referral_type`       VARCHAR(12)   NOT NULL DEFAULT 'NEW',
  `referrer_patient_id` BIGINT        DEFAULT NULL,
  `referrer_name`       VARCHAR(64)   DEFAULT NULL,
  `referrer_phone`      VARCHAR(32)   DEFAULT NULL,
  `referred_name`       VARCHAR(64)   NOT NULL,
  `referred_phone`      VARCHAR(32)   DEFAULT NULL,
  `referred_patient_id` BIGINT        DEFAULT NULL,
  `status`              VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
  `reward_points`       INT           NOT NULL DEFAULT 0,
  `reward_status`       VARCHAR(12)   NOT NULL DEFAULT 'NONE',
  `reward_granted_at`   DATETIME      DEFAULT NULL,
  `reward_remark`       VARCHAR(255)  DEFAULT NULL,
  `remark`              VARCHAR(255)  DEFAULT NULL,
  `created_by`          VARCHAR(64)   DEFAULT NULL,
  `created_at`          DATETIME      DEFAULT NULL,
  `updated_at`          DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_referral_no` (`tenant_id`, `referral_no`),
  KEY `idx_referral_status` (`tenant_id`, `status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='患者转介';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:consult:view',   '咨询与转介', 'MENU',   NULL, 'consult', 'chat', 100, 1),
(@perm_base + 2, 'clinic:consult:manage', '接待与转介', 'ACTION', NULL, NULL, NULL, 223, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:consult:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:consult:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:consult:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:consult:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:consult:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:consult:manage');

-- -----------------------------------------------------------------------------
-- v36 考勤排班：员工档案 + 排班 + 考勤记录
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `employee` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL,
  `emp_no`      VARCHAR(32)  NOT NULL,
  `name`        VARCHAR(64)  NOT NULL,
  `role`        VARCHAR(32)  DEFAULT NULL,
  `department`  VARCHAR(64)  DEFAULT NULL,
  `doctor_id`   BIGINT       DEFAULT NULL COMMENT '关联医生档案，排班同步医生出诊',
  `phone`       VARCHAR(32)  DEFAULT NULL,
  `status`      VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
  `join_date`   DATE         DEFAULT NULL,
  `remark`      VARCHAR(255) DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `updated_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_employee_no` (`tenant_id`, `emp_no`),
  KEY `idx_employee_status` (`tenant_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='员工档案';

CREATE TABLE IF NOT EXISTS `employee_schedule` (
  `id`          BIGINT       NOT NULL,
  `tenant_id`   BIGINT       NOT NULL,
  `employee_id` BIGINT       NOT NULL,
  `work_date`   DATE         NOT NULL,
  `shift`       VARCHAR(16)  NOT NULL,
  `start_time`  TIME         NOT NULL,
  `end_time`    TIME         NOT NULL,
  `department`  VARCHAR(64)  DEFAULT NULL,
  `remark`      VARCHAR(255) DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `updated_at`  DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_schedule_slot` (`tenant_id`, `employee_id`, `work_date`, `shift`),
  KEY `idx_schedule_date` (`tenant_id`, `work_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='员工排班';

CREATE TABLE IF NOT EXISTS `attendance_record` (
  `id`            BIGINT       NOT NULL,
  `tenant_id`     BIGINT       NOT NULL,
  `employee_id`   BIGINT       NOT NULL,
  `work_date`     DATE         NOT NULL,
  `clock_in`      DATETIME     DEFAULT NULL,
  `clock_out`     DATETIME     DEFAULT NULL,
  `status`        VARCHAR(16)  NOT NULL,
  `late_minutes`  INT          NOT NULL DEFAULT 0,
  `early_minutes` INT          NOT NULL DEFAULT 0,
  `work_minutes`  INT          NOT NULL DEFAULT 0,
  `source`        VARCHAR(12)  NOT NULL DEFAULT 'WEB',
  `remark`        VARCHAR(255) DEFAULT NULL,
  `created_by`    VARCHAR(64)  DEFAULT NULL,
  `created_at`    DATETIME     DEFAULT NULL,
  `updated_at`    DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_attendance_day` (`tenant_id`, `employee_id`, `work_date`),
  KEY `idx_attendance_date` (`tenant_id`, `work_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='考勤记录';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:attendance:view',   '考勤排班', 'MENU',   NULL, 'attendance', 'calendar', 101, 1),
(@perm_base + 2, 'clinic:attendance:manage', '排班与打卡', 'ACTION', NULL, NULL, NULL, 224, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:attendance:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:attendance:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:attendance:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:attendance:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:attendance:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:attendance:manage');

-- -----------------------------------------------------------------------------
-- v37 价目与模板：医保价目 + 收费组合 + 打印/票据模板
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `charge_item` (
  `id`                BIGINT        NOT NULL,
  `tenant_id`         BIGINT        NOT NULL,
  `code`              VARCHAR(32)   NOT NULL,
  `name`              VARCHAR(128)  NOT NULL,
  `category`          VARCHAR(64)   DEFAULT NULL,
  `tech_flag`         VARCHAR(16)   DEFAULT NULL,
  `fee_group`         VARCHAR(32)   DEFAULT NULL,
  `medical_insurance` VARCHAR(16)   DEFAULT NULL,
  `billing_unit`      VARCHAR(16)   DEFAULT NULL,
  `outpatient_price`  DECIMAL(12,2) NOT NULL DEFAULT 0,
  `insurance_price_1` DECIMAL(12,2) NOT NULL DEFAULT 0,
  `insurance_price_2` DECIMAL(12,2) NOT NULL DEFAULT 0,
  `insurance_price_3` DECIMAL(12,2) NOT NULL DEFAULT 0,
  `limit_price`       DECIMAL(12,2) NOT NULL DEFAULT 0,
  `pricing_method`    VARCHAR(32)   DEFAULT NULL,
  `calc_method`       VARCHAR(32)   DEFAULT NULL,
  `pricing_note`      VARCHAR(1000) DEFAULT NULL,
  `service_content`   VARCHAR(1000) DEFAULT NULL,
  `charge_item_type`  VARCHAR(32)   DEFAULT NULL,
  `charge_level`      VARCHAR(16)   DEFAULT NULL,
  `approval_flag`     VARCHAR(32)   DEFAULT NULL,
  `enabled`           TINYINT       NOT NULL DEFAULT 1,
  `created_at`        DATETIME      DEFAULT NULL,
  `updated_at`        DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_charge_code` (`tenant_id`, `code`),
  KEY `idx_charge_category` (`tenant_id`, `category`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='医保价目';

CREATE TABLE IF NOT EXISTS `charge_combo` (
  `id`                   BIGINT        NOT NULL,
  `tenant_id`            BIGINT        NOT NULL,
  `code`                 VARCHAR(32)   DEFAULT NULL,
  `name`                 VARCHAR(128)  NOT NULL,
  `category`             VARCHAR(64)   DEFAULT NULL,
  `remark`               VARCHAR(255)  DEFAULT NULL,
  `items_json`           LONGTEXT,
  `total_tech_fee`       DECIMAL(12,2) NOT NULL DEFAULT 0,
  `total_consumable_fee` DECIMAL(12,2) NOT NULL DEFAULT 0,
  `total_fee`            DECIMAL(12,2) NOT NULL DEFAULT 0,
  `enabled`              TINYINT       NOT NULL DEFAULT 1,
  `created_at`           DATETIME      DEFAULT NULL,
  `updated_at`           DATETIME      DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_combo_category` (`tenant_id`, `category`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='收费组合';

CREATE TABLE IF NOT EXISTS `print_template` (
  `id`                BIGINT       NOT NULL,
  `tenant_id`         BIGINT       NOT NULL,
  `name`              VARCHAR(64)  NOT NULL,
  `template_type`     VARCHAR(24)  NOT NULL,
  `clinic_name`       VARCHAR(128) DEFAULT NULL,
  `tax_no`            VARCHAR(32)  DEFAULT NULL,
  `address`           VARCHAR(255) DEFAULT NULL,
  `phone`             VARCHAR(32)  DEFAULT NULL,
  `logo_url`          VARCHAR(500) DEFAULT NULL,
  `seal_text`         VARCHAR(64)  DEFAULT NULL,
  `header_note`       VARCHAR(255) DEFAULT NULL,
  `footer_text`       VARCHAR(255) DEFAULT NULL,
  `paper_size`        VARCHAR(16)  DEFAULT NULL,
  `font_size`         VARCHAR(16)  DEFAULT NULL,
  `accent_color`      VARCHAR(16)  DEFAULT NULL,
  `show_qr`           TINYINT      NOT NULL DEFAULT 0,
  `show_clinic_info`  TINYINT      NOT NULL DEFAULT 1,
  `show_patient_info` TINYINT      NOT NULL DEFAULT 1,
  `is_default`        TINYINT      NOT NULL DEFAULT 0,
  `enabled`           TINYINT      NOT NULL DEFAULT 1,
  `created_at`        DATETIME     DEFAULT NULL,
  `updated_at`        DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_template_type` (`tenant_id`, `template_type`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='打印与票据模板';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:template:view',   '价目与模板', 'MENU',   NULL, 'template', 'file-text', 102, 1),
(@perm_base + 2, 'clinic:template:manage', '价目与模板维护', 'ACTION', NULL, NULL, NULL, 225, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:template:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:template:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:template:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:template:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:template:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:template:manage');

-- -----------------------------------------------------------------------------
-- v38 语音助手热词
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `hotword` (
  `id`         BIGINT       NOT NULL,
  `tenant_id`  BIGINT       NOT NULL,
  `word`       VARCHAR(64)  NOT NULL,
  `category`   VARCHAR(32)  DEFAULT NULL,
  `sort_no`    INT          NOT NULL DEFAULT 0,
  `builtin`    TINYINT      NOT NULL DEFAULT 0,
  `enabled`    TINYINT      NOT NULL DEFAULT 1,
  `hit_count`  INT          NOT NULL DEFAULT 0,
  `created_at` DATETIME     DEFAULT NULL,
  `updated_at` DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_hotword` (`tenant_id`, `word`),
  KEY `idx_hotword_cat` (`tenant_id`, `category`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='牙科热词';

SET @perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_permission);
INSERT IGNORE INTO sys_permission (id, code, name, type, parent_code, path, icon, sort, status) VALUES
(@perm_base + 1, 'clinic:voice:view',   '语音助手', 'MENU',   NULL, 'voice', 'mic', 103, 1),
(@perm_base + 2, 'clinic:voice:manage', '热词维护', 'ACTION', NULL, NULL, NULL, 226, 1);

SET @role_perm_base = (SELECT COALESCE(MAX(id), 0) FROM sys_role_permission);
INSERT IGNORE INTO sys_role_permission (id, role_code, perm_code) VALUES
(@role_perm_base + 1, 'PLATFORM_ADMIN', 'clinic:voice:view'),
(@role_perm_base + 2, 'PLATFORM_ADMIN', 'clinic:voice:manage'),
(@role_perm_base + 3, 'TENANT_ADMIN',   'clinic:voice:view'),
(@role_perm_base + 4, 'TENANT_ADMIN',   'clinic:voice:manage'),
(@role_perm_base + 5, 'STAFF',          'clinic:voice:view'),
(@role_perm_base + 6, 'STAFF',          'clinic:voice:manage');

SET FOREIGN_KEY_CHECKS = 1;


-- -----------------------------------------------------------------------------
-- v50. ui_pref：账号级界面偏好（教程进度 / 常用收藏 / 最近访问 / 主题密度）
--     按 user_id 一人一条，JSON 整包保存，换设备登录可恢复。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ui_pref` (
  `user_id`    BIGINT      NOT NULL COMMENT '账号ID',
  `prefs_json` MEDIUMTEXT  NOT NULL COMMENT '偏好JSON',
  `updated_at` DATETIME    DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='账号界面偏好';
