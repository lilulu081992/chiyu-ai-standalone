# v26：AI 场景统一模型配置（报表助理 + AI 电话）

## 一、先说清勘察结论

上线前我把系统里所有"看起来像 AI"的场景都追到了代码：

| 场景 | 改造前实际实现 | 是否调用大模型 |
|---|---|---|
| AI 报表助理 | `ClassificationService` → `TenantAwareLlmClient` | ✅ 是（v25 已支持门店 BYOK） |
| AI 电话对话 | `DialogueEngine` 规则驱动；`detectIntent()` 关键词表、`extractSlots()` 正则 | ❌ 否 |
| 知识库问答 | `KbService` 关键词加权检索，明确不用向量 | ❌ 否 |
| 语音 ASR/TTS | `AliyunSpeechProvider`，全局环境变量凭证 | ❌ 否（不是 LLM Key） |
| 呼叫转移 / 短信 | 网关通道 | ❌ 否 |

所以本版按你的决策做了两件事：**把唯一真正调用模型的报表助理升级为可选模型 + 自定义地址**；**给 AI 电话接上模型做意图识别**。知识库与语音保持原样——它们没有模型调用点，强行加配置只会误导使用者。

## 二、你的三项决策对应实现

1. **报表助理 + AI 电话接入模型** —— 两个场景共用一套门店配置，用量按场景分开记。
2. **门店一套、多场景共用** —— `tenant_llm_config` 仍是单条门店记录（tenant_id + provider 唯一），不按场景拆表。
3. **只开放模型名 + Base URL** —— `temperature` 继续固定 0，超时/重试/提示词不开放，避免误配导致分类漂移。

## 三、配置入口与字段

AI 助理抽屉 →「模型设置」（仅 assistant:config，平台/门店管理员）：

- 供应商：DeepSeek / 腾讯混元 / 自定义 OpenAI 兼容网关
- 模型名：选供应商时自动填默认值，也可改（正则 `[A-Za-z0-9._\-:]{1,100}`）
- 接口地址：完整 http(s) URL，正则校验，禁止 userinfo
- API Key：密码框，**留空表示保留原 Key**，改模型/地址无需重填

默认值兼容：

| 供应商 | 模型名 | 地址 |
|---|---|---|
| DEEPSEEK | deepseek-chat | https://api.deepseek.com |
| HUNYUAN | hunyuan | https://api.hunyuan.cloud.tencent.com/v1 |
| CUSTOM | 用户必填 | 用户必填 |

v25 老记录缺 model/base_url 两列时，由 DDL 默认值补齐，行为与改造前一致。

## 四、AI 电话接模型的安全护栏（重点）

这是本版最容易出事的地方，实现上把优先级写死了：

```
用户话术
  ├─ 转人工关键词（转人工/人工/真人/找个人/前台）→ 直接转人工，RULE
  ├─ 急诊关键词（疼/痛/出血/肿/外伤/松动…）→ 直接转人工，RULE
  ├─ 模型分类（仅 PRICE / HOURS_ADDRESS / SCHEDULE / BOOK）→ 采用，LLM
  └─ 模型未配置 / 超时 / 低置信度(<0.75) / 非法标签 → 回落原规则，RULE
```

四条硬约束：

1. **模型无权输出 EMERGENCY / TRANSFER**。`LlmDialogueIntentResolver` 白名单只有 4 个业务意图，模型即使返回"急诊"也被丢弃；安全意图只能由代码关键词守卫产生。
2. **模型不产出任何数字**。价格、排班、医生、门店信息仍由 `answerPrice` / `answerSchedule` / `answerHoursAddress` 查库产出，`DialogueEngine` 从未把模型文本播给患者。
3. **模型失败静默降级**。resolver 任何异常返回 null，直接走原 `detectByRule()`，对话状态机完全不变；core 单独运行时没有 resolver bean 也会自动回落（构造器用 `Optional` 注入）。
4. **原话不进日志**。resolver 捕获解析异常时不打印原始响应，避免患者隐私经日志泄漏。

`DialogueReply.source` 会标记为 `LLM` 便于审计，但只是标记，不改变回复内容生成路径。

## 五、运行时与用量

`TenantAwareLlmClient` 每次调用都从 `TenantContext` 取当前门店的 `ActiveConfig(model/baseUrl/key)`，不再读全局配置。用量流水 `ai_assistant_usage.call_type` 区分：

- `CLASSIFY`：报表智能问数
- `DIALOGUE_INTENT`：AI 电话意图识别

用量弹窗新增场景筛选下拉，统计仍严格限定当前门店（租户插件 + Service 显式条件双保险）。

敏感信息保护沿用 v25 并建立新防线：

- Key 仍只存 AES-256-GCM 密文，主密钥环境变量 `CHIYU_LLM_KEY_SECRET` 未配置时保存接口 503 拒绝
- `AuditAspect` 脱敏黑名单覆盖 `apiKey/api_key/keyCipher/privateKey` 变体
- 客户端日志只有 statusCode / 固定错误码 / 耗时 / token 数，无 Key、无请求头、无响应正文、无异常 message

## 六、文件清单

**配置层**
- `domain/TenantLlmConfig` + H2 `schema.sql` / MySQL `schema-mysql.sql`：新增 model、base_url
- `sql/schema-ai-models-v26.sql`：幂等 ALTER（information_schema 判列）
- `assistant/TenantLlmConfigService`：多模型保存/读取/校验/留空 Key 保留

**调用层**
- `assistant/LlmClient`：新增带 callType 的重载（默认实现兼容旧替身）
- `assistant/TenantAwareLlmClient`：按门店配置运行，按场景记用量
- `assistant/LlmDialogueIntentResolver`：电话意图分类，白名单 + 置信度

**对话层**
- `core/dialogue/DialogueIntentResolver`：SPI（core 不依赖 admin）
- `core/dialogue/DialogueEngine`：Optional 注入 + 硬护栏优先 + 规则降级
- 保留原 9 参构造器，既有单测与调用方零改动

**前端**
- 模型设置弹窗、场景筛选；`console.js?v=7.3`、`console.css?v=5.4`，已同步 static

## 七、上线动作

1. 确认 `CHIYU_LLM_KEY_SECRET` 已设置（沿用 v25）
2. 生产库执行 `sql/schema-ai-models-v26.sql`（幂等）
3. 重启 chiyu-admin（旧 JVM 无法加载新增接口与 resolver）
4. 门店管理员进 AI 助理 →「模型设置」→ 选供应商、确认模型与地址、填 Key（改配置时 Key 可留空）→ 测试连接
5. 观察用量弹窗「AI 电话意图识别」场景：有调用说明模型已生效；一直为 0 说明未配置或全部降级

## 八、明确不做的事

- 知识库、语音 ASR/TTS、呼叫转移、短信没有改成 BYOK——它们要么没有模型调用点，要么不是 LLM 凭证，改了只会制造假配置。
- 不开放 temperature / max_tokens / 超时 / 提示词模板，避免分类漂移和提示注入面扩大。
- 不改 AI 电话的价格/排班来源，模型永远不碰数字。
