# AI 报表助理 v24 改动说明（接入 DeepSeek + 检索通道）

## 一、本次目标

用户在 v23（本地语义词典、3 个报表）基础上提出：
1. 接入真实大模型（选定 DeepSeek）；
2. 报表扩充（医生业绩、客单价、复诊率、欠费）；
3. 新增患者/病历自然语言检索；
4. **硬约束：检索只能看当前门店数据，医生只看本人患者**。

## 二、核心设计：大模型只做分类，不碰数据与数字

沿用并强化 v23 的安全边界。DeepSeek 的唯一职责是把用户问句分类成 `{kind, metric, year, chart, searchType, keyword, confidence}`：
- 不输出 SQL、表名、字段名；
- 不产出任何数字、金额、百分比；
- 不回灌患者数据（检索结果由后端查库直返）。

模型输出必须经过 `ClassificationService` 的**白名单 + 置信度校验**（`confidence >= 0.6`、metric 必须在注册表内、searchType 只能是 PATIENT/RECORD），任何一项不合规即返回 null，自动降级到本地语义词典。接口层面（`LlmClient`）刻意不提供任何工具调用/函数调用能力，从结构上杜绝"模型去查库"。

## 三、DeepSeek 接入（provider 双档）

配置（`application-common.yml` 的 `chiyu.assistant.llm`）：
- `mock`（默认，local profile）：`MockLlmClient` 不可用，意图走本地词典，**无 Key 开箱即跑**；
- `http`：`DeepSeekLlmClient` 走 OpenAI 兼容 `/chat/completions`，Java 17 原生 HttpClient，无三方依赖。

凭证只从环境变量取，不入库、不写死：
| 变量 | 说明 | 默认 |
|---|---|---|
| `DEEPSEEK_API_KEY` | API Key（必填，http 档） | 空 |
| `DEEPSEEK_BASE_URL` | 网关地址 | https://api.deepseek.com |
| `DEEPSEEK_MODEL` | 模型 | deepseek-chat |
| `CHIYU_LLM_PROVIDER` | mock/http | mock |
| `DEEPSEEK_TIMEOUT_MS` | 超时 | 8000 |

**生产启用方式**：`CHIYU_LLM_PROVIDER=http` + `DEEPSEEK_API_KEY=sk-xxx`。未配 Key 时即使设了 http 也不会生效（`httpEnabled()` 要求两者都满足），自动保持 mock 降级，不会因缺凭证导致启动失败。

## 四、新增/修改文件清单

### 后端新增
- `assistant/LlmProperties.java`：配置属性
- `assistant/LlmClient.java`：客户端抽象
- `assistant/MockLlmClient.java`：本地档
- `assistant/DeepSeekLlmClient.java`：DeepSeek HTTP 实现
- `assistant/ClassificationService.java`：分类中枢 + 白名单校验 + system prompt
- `assistant/AssistantSearchService.java`：患者/病历检索（门店硬隔离）

### 后端修改
- `dto/AssistantCommands.java`：新增 Classification / SearchHit / SearchResult
- `assistant/AssistantService.java`：新增 `ask()` 统一路由，抽 `executeReport()`，引导问法扩充
- `assistant/MetricRegistry.java`：注册 4 个新指标
- `ops/FinanceService.java`：新增 4 个指标方法 + 修复 3 个 bug（见下）
- `api/AssistantController.java`：新增 `POST /api/v1/assistant/ask`
- `auth/Perm.java`：新增 `assistant:search`
- `application-common.yml`：LLM 配置块
- `data.sql`：assistant:search 权限种子（role_permission ID 用 9350-9352，避开已占用的 9330-9348）

### 前端修改（frontend/，编译自动同步 static/）
- `assets/js/console.js`：改调 `/ask`，新增检索结果列表渲染，表格列兼容新指标
- `assets/css/console.css`：检索列表样式
- `console.html`：版本号 js v7.1 / css v5.2

### SQL 迁移
- `sql/schema-ai-assistant-v24.sql`：MySQL 幂等脚本（仅权限种子，无新表/字段）

## 五、报表扩充与 bug 修复

新增 4 个指标（均带 caliber 口径说明、OWN 范围收窄）：
- `doctor.performance` 医生业绩排行（bar）
- `customer.price` 客单价趋势（line，复用 monthlyNet 口径）
- `revisit.rate` 复诊率趋势（line，当月到店≥2 次占比）
- `receivable.outstanding` 欠费明细（table）

修复 v23 遗留的三个数据准确性问题：
1. **患者来源金额跨年串数据**：原账单查询无年份过滤，往年到店患者的历史应收被算进本年。现限定统计年份内账单，且金额统一走 Payment（IN 加 / OUT 退），与实收趋势同源。
2. **退款口径**：`monthlyNet` 原用 `else` 把所有非 IN 方向当退款，未知 direction 会被静默冲减收入。现只认明确的 OUT。
3. **账单数与金额月份错位**：在 caliber 中明确"账单数按开单月、金额按收款月，跨月可能错位"，避免误读。

## 六、门店/医生隔离（硬约束的实现）

检索通道三道防线：
1. `TenantLineInnerInterceptor` 自动给带 tenant_id 的表追加条件；
2. `AssistantSearchService` 每条查询显式 `.eq(tenantId, TenantContext.require())` 双保险；
3. scope 只从 `DataScopeResolver` 按登录态推导，不接受任何前端入参；OWN 时患者/病历必须在该医生名下有记录才可见（另查 `sys_user_tenant.doctor_id` 并校验医生属于当前门店）。

**注意**：现有 `ClinicPatientController.list` 仍是门店级隔离（医生可查全店患者档案），本次只强化了 AI 助理检索通道，未改动既有患者管理接口。

## 七、测试与验证

- 新增 `AssistantLlmTest`（6 例）：白名单拒绝未知指标、低置信度拒绝、UNKNOWN/乱码拒绝、代码围栏 JSON 兼容；
- 新增 `AssistantSearchScopeTest`（2 例）：跨店搜不到患者、本店可搜到；用 MockBean 固定分类结果绕过词典降级，真正走检索通道；
- **全量回归：269 例通过，0 失败，0 错误**（原 261 + 新增 8）。

## 八、待用户操作

1. **重启 chiyu-admin**：当前 8080  JVM 是旧代码，`/ask` 返回 404，静态前端已是 v7.1。重启后新接口生效。
2. **启用真实 AI**：设环境变量 `CHIYU_LLM_PROVIDER=http` 和 `DEEPSEEK_API_KEY=sk-xxx` 再启动。未设则保持本地词典，报表功能正常但问法受限。

## 九、已知边界

- 患者问句按用户决策**原样发送** DeepSeek；生产合规需自行评估（可后续加本地脱敏）。
- 检索结果最多返回 20 条，按相关性/时间排序。
- 平台管理员（PLATFORM_ADMIN）作用范围也是"当前门店 ALL"，不做跨店汇总。
