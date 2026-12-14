# AI 报表助理 v25：门店自带大模型 Key（BYOK）与用量统计

> 分支：`master-1210-借鉴`（在 v24 基础上叠加，未提交 commit）
> 全量测试：**279 例通过，0 失败**（原 269 + 新增 10）

## 一、本次解决的四个决策

| 决策 | 落地方式 |
|---|---|
| Key 加密后入库 | AES-256-GCM，主密钥取自环境变量 `CHIYU_LLM_KEY_SECRET`，数据库只存密文与掩码 |
| 门店级，管理员配置 | 新增 `assistant:config` 权限，只授予 TENANT_ADMIN / PLATFORM_ADMIN |
| 无 Key 时规则兜底＋提示 | 固定报表走本地词典并在结果里带 warning；检索类直接提示先配置 Key |
| 统计次数+Token+成败 | 新建 `ai_assistant_usage` 流水，记录 status/errorCode/token/耗时，按门店隔离 |

## 二、必须先做：设置加密主密钥

```bash
# 本地 / IDEA Run Configuration / 生产环境变量，任选其一设置
export CHIYU_LLM_KEY_SECRET='随便一个够长的随机字符串，例如 openssl rand -hex 32'
```

**不设置时**：保存 Key 接口直接返回 503「服务端未配置加密主密钥」，不会降级成明文存储。这是刻意的失败策略。

门店 Key 本身在 AI 助理抽屉 →「Key 设置」里由门店管理员填写，不再用 `DEEPSEEK_API_KEY` 全局变量。旧的 `provider` / `api-key` 配置字段仅保留兼容，已不参与调用判定。

## 三、安全设计（对应你的四条要求）

| 要求 | 实现 |
|---|---|
| Key 不明文展示 | 状态接口只返回掩码 `sk-****************abcd`；输入框 type=password 且永不回填 |
| 不出现在日志 | 客户端只记 statusCode / 固定错误码 / 耗时 / token；异常只记 `getClass().getSimpleName()`，不记 message、header、响应正文 |
| 不出现在错误提示 | 所有错误映射为固定中文文案；格式校验失败只说规则，不回显输入值 |
| 不出现在持久化数据 | `tenant_llm_config.key_cipher` 只存 AES-GCM 密文；`ai_assistant_usage` 只存枚举错误码，无问句原文、无错误详情 |

追加防线：`AuditAspect` 的脱敏黑名单新增 `apiKey / api_key / keyCipher / key_cipher / privateKey` 变体，避免今后有人给别的接口加审计时把凭证写进审计表。

## 四、接口

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/api/v1/assistant/llm-status` | assistant:view | 只读状态与掩码，普通员工可见 |
| GET | `/api/v1/assistant/llm-config` | assistant:config | 同上（管理员入口） |
| PUT | `/api/v1/assistant/llm-config` | assistant:config | body `{apiKey}`，前端+后端双重格式校验，明文加密后落库 |
| DELETE | `/api/v1/assistant/llm-config` | assistant:config | 软停用 |
| POST | `/api/v1/assistant/llm-config/test` | assistant:config | 最小请求连通性测试，只回固定文案 |
| GET | `/api/v1/assistant/usage?month=yyyy-MM` | assistant:view | 本店次数/成败/token/按日趋势 |

**门店隔离**：tenantId 全部来自 `TenantContext`，接口不接受该参数；`ai_assistant_usage` / `tenant_llm_config` 不在 `GLOBAL_TABLES` 白名单，租户插件自动追加条件，Service 再显式写一次 `.eq(tenantId, ...)`。

## 五、行为变化

- **没配 Key**：大模型调用完全禁用（不联网、不记用量）。固定报表仍能查，但结果带黄色提示「未配置门店 API Key，本次使用内置规则匹配」；患者/病历检索报错 40044，明确引导去配置。
- **Key 无效/过期**：客户端映射为 `INVALID_KEY`，分类降级本地词典，用量记 FAIL；测试接口回「API Key 无效或已过期」。
- **调用超时**：8 秒超时降级，记 FAIL/TIMEOUT，不影响报表主流程。
- **用量口径**：`SUCCESS` 表示 HTTP 调用成功拿到响应；模型输出未通过白名单被降级属于业务层判定，调用本身仍记 SUCCESS。统计只覆盖意图分类，不含固定报表查询与本地规则匹配。

## 六、文件清单

**新增后端**
- `assistant/LlmKeyCipher.java`、`TenantLlmConfigService.java`、`TenantAwareLlmClient.java`、`LlmCallResult.java`、`AssistantUsageService.java`
- `api/TenantLlmConfigController.java`、`api/AssistantUsageController.java`
- `domain/TenantLlmConfig.java`、`domain/AiAssistantUsage.java` 及对应 Mapper

**修改后端**
- `LlmClient` 增加带计量的默认方法；`ClassificationService` 改为带状态分类并加 null 防御
- `AssistantService` 无 Key 分支；`ChartResult.withWarning()`
- `AuditAspect` 脱敏黑名单；`Perm.ASSISTANT_CONFIG`
- `application-common.yml` 移除全局 api-key，新增 key-secret
- 删除旧的 `MockLlmClient` / `DeepSeekLlmClient`（双档 provider 已被门店 BYOK 取代）

**表与权限**
- `schema.sql`、`sql/schema-mysql.sql`、`sql/schema-ai-assistant-v25.sql`
- `data.sql`：assistant:config 仅授予 PLATFORM_ADMIN / TENANT_ADMIN

**前端**
- AI 抽屉加「Key 设置」「用量」按钮、未配置黄条、结果告警渲染
- `console.js?v=7.2`、`console.css?v=5.3`，已同步 static

**测试**
- `AssistantKeySecurityTest`（4 例）、`AssistantKeyScopeTest`（6 例）
- 修正 `AssistantSearchScopeTest` 的 mock 写法以适配带计量接口

全量测试 **279 例通过，0 失败**（原 269 + 新增 10）。

## 七、上线动作

1. 设置 `CHIYU_LLM_KEY_SECRET`
2. 生产库执行 `sql/schema-ai-assistant-v25.sql`（幂等）
3. 重启 chiyu-admin（当前 8080 仍是旧 JVM，新接口未加载）
4. 门店管理员进 AI 助理 → Key 设置 → 填写并「测试连接」→ 抽屉黄条消失即生效
