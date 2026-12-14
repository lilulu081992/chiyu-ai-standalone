# v23 AI 报表助理改动说明

> 分支：`master-1210-借鉴`。基于 `AI报表助理_详细设计方案.md`（工作区）实现 P0，改动留在工作区未提交。

## 一、本次落地的能力

右上角"AI 助理"抽屉，用一句话查三类数据：

| 问法示例 | 指标 | 图表 |
|---|---|---|
| 今年每个月的实收趋势做个折线图 | `income.monthly` | 折线图 + 切表看数 |
| 今年患者都是从哪儿来的，画个饼图 | `patient.source` | 饼图 + 切表看数 |
| 有哪些快过期的耗材 | `inventory.expiry` | 表格（过期红 / 临期黄） |

关键设计：**AI 只输出意图标签，数字一律由 Java 方法按统一口径计算**。本项目无 LLM 客户端、无图表库，所以 P0 用语义词典 + 手写 SVG，零新增依赖；后续接 LLM 只需替换 `IntentResolver`，下游不动。

## 二、改动范围

### 后端（新增）
| 文件 | 作用 |
|---|---|
| `chiyu-core/dto/AssistantCommands.java` | 统一契约：`QueryCommand`（不收 tenantId/doctorId）、`QueryScope`、`Intent`、`ChartResult`（labels/series/rows 同源 + caliber 口径） |
| `chiyu-admin/assistant/IntentResolver.java` | 语义词典，纯内存匹配，只产出枚举标签，不查库不拼 SQL |
| `chiyu-admin/assistant/MetricRegistry.java` | 指标注册表：metric → 执行函数 + 权限点 + 允许图表 |
| `chiyu-admin/assistant/DataScopeResolver.java` | 数据范围：tenant 取 `TenantContext`、doctor 取 `sys_user_tenant`，STAFF 未绑定明确拒绝 |
| `chiyu-admin/assistant/AssistantService.java` | 编排：解析 → 存在性 → 指标级权限 → 数据范围 → 执行 |
| `chiyu-admin/api/AssistantController.java` | `POST /api/v1/assistant/query`、`GET /suggestions` |
| `sql/schema-ai-assistant-v23.sql` | 幂等迁移：医生绑定列 + 权限种子 |

### 后端（修改）
| 文件 | 改动 |
|---|---|
| `FinanceService.java` | 新增 `monthlyNet(year, scope)`、`sourceMix(year, scope, valueMode)` |
| `InventoryService.java` | 新增 `expiring(days, scope)` |
| `Perm.java` | 新增 `ASSISTANT_VIEW = "assistant:view"` |
| `SysUserTenant.java` | 新增 `doctorId` 字段 |
| `schema.sql` / `schema-mysql.sql` | `sys_user_tenant` 加 `doctor_id` 列 |
| `data.sql` | 三个角色授予 `assistant:view` |

### 前端
| 文件 | 改动 |
|---|---|
| `console.html` | 顶部栏加"AI 助理"按钮（按 `assistant:view` 显隐）、新增抽屉 DOM、脚本版本 v7.0、CSS v5.1 |
| `assets/js/console.js` | 抽屉交互、引导问法、提交问句、手写 SVG 折线/饼图、表格切换、临期标红 |
| `assets/css/console.css` | 抽屉与图表样式 |

已同步前端源码到 `backend/chiyu-admin/src/main/resources/static/` 三文件，逐文件 `cmp` 一致。

## 三、关键决策（与方案一致）

1. **医生绑定放 `sys_user_tenant`，不放 `sys_user`**：账号是跨店全局的、医生是门店内的，放全局表会让多店账号串医生。绑定后还校验医生属于当前门店。
2. **权限两层**：入口 `assistant:view` 只管打开面板；具体指标按 `ops:finance:view` / `report:view` / `ops:inventory:view` 在 Service 内动态校验，避免"有入口就能看所有报表"。
3. **数据范围服务端强制**：接口不接收 `tenantId`/`doctorId`；`QueryScope` 由登录态推导；OWN 过滤在 Mapper 查询条件里完成，不在结果里裁表格。
4. **修了两个口径坑**：`sourceMix` 只统计期间内到店患者（不复用 `overview()` 的全量 sourceCounts）；实收统一按 `Payment` 流水（收款−退款，不含预交款充值）。
5. **Text2SQL 明确不做**：LLM 即便接入也只输出枚举标签，杜绝提示词注入拖库。

## 四、数据隔离核查结论

现有三道防线（JWT 登录态 → TenantContext → TenantLine 插件自动加 `tenant_id`）未改动。AI 报表解析层不查库、不拼 SQL，不新增泄露通道。专项核查见方案文档第 12 节，8 个风险点均已封堵。

## 五、验证结果

- 新增 `AssistantReportTest` 7 例：数据范围、月度口径、OWN 过滤、来源期间过滤、效期分级、意图解析未命中、医生范围排除。
- 全量后端回归：**261 例通过，0 失败，0 错误，0 跳过**（40 个测试套件；v22 基线 254 + 本次 7）。
- `node --check frontend/assets/js/console.js` 通过。
- 前端源码与 static 副本逐文件一致。

## 六、生效方式（重要）

- 静态页面（HTML/JS/CSS）已实时生效：8080 返回 `console.js?v=7.0`、`console.css?v=5.1`，抽屉 DOM 已加载。
- **后端新增 Controller 需重启应用**：运行中的 IDEA 进程是旧 JVM，静态资源会实时读 `target/classes`，但新编译的 Java 类不会热加载。实测 `/api/v1/assistant/query` 在旧进程返回 404，`/api/v1/public/health` 正常。重启 chiyu-admin 后新接口即注册。
- 生产升级：先执行 `sql/schema-ai-assistant-v23.sql`，再重新打包部署后端与前端。

## 七、待办（不属本次 P0）

- LLM 意图分类接入（需 API Key 与超时降级）；
- `assistant_query_log` 问法审计与高频看板；
- 异步/缓存场景下的租户上下文传递；
- 全院跨店汇总（商户级模型）。
