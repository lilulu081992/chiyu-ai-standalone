# v22 改动说明：借鉴 GD·DentOS 的门诊细化能力

> 分支：`master-1210-借鉴`（基于当前工作区基线，未提交 commit）
> 对比对象：`D:/Workspaces/GD-DentOS-main/GD-DentOS-main`（v0.1.7 单店本地版）
> 目标：在不改技术栈（Java 17 / Spring Boot 3.3 / MyBatis-Plus / 原生 JS 后台）和不破坏现有 AI 电话、商户/租户、营销、资金主链路的前提下，补齐真实门诊高频功能。

---

## 1. 对比结论与本次范围

### 1.1 识别出的主要缺口

| 缺口 |  DentOS 的做法 | 本次是否落地 |
|---|---|---|
| 工作台看不到“今天该来但没来的人” | 今日工作聚合候诊队列、KPI、工作检查、待缴费、待回访 | ✅ 本次落地 |
| 预约到店要手动重新选患者 | 患者卡挂号、分诊、预约拖动改约、一键到店 | ✅ 本次落地（一键签到） |
| 病历缺口腔专科检查 | `oral_exams` + `oral_exam_findings`，逐牙记录症状/严重程度/建议时间 | ✅ 本次落地 |
| 知情同意书空白 | 25 套内置模板、电子/纸质签署、预览、作废 | ✅ 本次落地（8 套骨架 + 自定义 + 快照/作废） |
| 椅位/牙椅排班 | 椅位、诊室、牙椅排班视图 | ❌ 后续迭代：涉及排班与预约主表结构改造 |
| 技工单、消毒追溯、种植体批次到患者 | 加工单、器械消毒、送消审核与发放追溯 | ❌ 后续迭代：属于独立业务域，需单独设计 |
| 微信订阅消息、定时补推 | —（DentOS 也不做互联网触达） | ❌ 后续迭代：属于 A 方自身缺口，非本次借鉴范围 |

### 1.2 本次交付的三个闭环

1. **今日预约 → 未到店可见 → 一键签到 → 进入候诊队列**
2. **口腔检查 → 逐牙发现 → 按牙位反查**
3. **同意书模板 → 签署快照 → 作废留痕**

---

## 2. 业务流程与交互细节

### 2.1 今日预约与一键签到

- `WorkbenchService.today()` 在原有 KPI/候诊队列之外，新增 `appointments`：
  - 查询当天 `status=CONFIRMED` 的预约，按时间排序；
  - 关联本店 `clinic_patient`：电话预约无 `patientId` 时，用姓名 + 脱敏手机号兜底匹配；
  - 用 `clinic_visit.appointment_id` 判断是否已到店，输出 `ARRIVED` / `NOT_ARRIVED`；
  - KPI 新增 `todayAppointments`、`notArrived`。
- `POST /api/v1/clinic/workbench/appointments/{id}/check-in`：
  - 校验预约存在且已确认；
  - 校验该预约没有有效到诊记录；
  - 患者与医生从预约带入，复用原 `checkIn()` 的“同患者同日唯一有效队列”保护；
  - 未关联门诊档案时明确报错，不猜患者、不自动建档。
- 前端：`今日工作` 页新增“今日预约”表，未到店且已关联档案的行出现「一键签到」按钮。

### 2.2 口腔专科检查

- 主表 `oral_exam`：一次检查 = 健康等级 + 检查医生 + 下次复查 + 备注。
- 子表 `oral_exam_finding`：一颗牙一行 = 牙位 + 症状 + 严重程度 + 建议时间 + 备注。
- 牙位统一 FDI，复用 `ToothCodes.normalizeOrNull()`，与病历牙位、治疗计划牙位共用一套规则。
- 同一次检查内牙位不可重复；单次最多 52 颗牙；严重程度限定 `较轻/中等/严重`。
- 支持按患者列出、按牙位过滤（例如 `?tooth=36` 回答“36 号牙历次检查”）。
- 前端：`口腔检查` 页选择患者后查看历史；弹窗新增检查，逐牙行动态添加。

### 2.3 知情同意书

- 首次进入模板页或签署时，按当前门店初始化 8 套内置模板（拔牙/种植/根管/正畸/麻醉/修复/影像/通用）；幂等，不覆盖已有模板。
- 门店可新建自定义模板、停用模板；停用不影响历史文书。
- 签署时服务端读取模板正文写入 `consent_document.content`，客户端不能篡改内容。
- 作废只改 `status=VOID` 与原因，不物理删除。
- 前端：`知情同意书` 页分“模板库”与“已签署文书”两区，支持签署、预览、作废。

---

## 3. 数据结构

| 表 | 关键字段 | 设计说明 |
|---|---|---|
| `oral_exam` | `tenant_id`, `clinic_patient_id`, `exam_date`, `health_level`, `next_followup` | 一次检查的结论与健康等级 |
| `oral_exam_finding` | `exam_id`, `tooth_code`, `symptom`, `severity`, `suggest_time` | 逐牙发现；唯一键 `(exam_id, tooth_code)` |
| `consent_template` | `tenant_id`, `code`, `category`, `content`, `builtin`, `status` | 内置模板按租户初始化；唯一键 `(tenant_id, code)` |
| `consent_document` | `clinic_patient_id`, `template_id`, `content`, `signer`, `sign_method`, `status`, `void_reason` | 签署快照 + 作废留痕 |

四张表均带 `tenant_id`，走现有 `TenantLineInnerInterceptor` 自动隔离；没有加入 `GLOBAL_TABLES` 白名单。

---

## 4. 接口清单

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/v1/clinic/workbench` | 增加 `appointments` 与 `kpi.todayAppointments/notArrived` |
| POST | `/api/v1/clinic/workbench/appointments/{id}/check-in` | 预约一键签到 |
| GET | `/api/v1/clinic/oral-exams?patientId=&tooth=` | 口腔检查列表，可按 FDI 牙位过滤 |
| GET | `/api/v1/clinic/oral-exams/{id}` | 检查详情 |
| POST | `/api/v1/clinic/oral-exams?patientId=` | 新增检查 |
| GET | `/api/v1/clinic/consents/templates` | 模板列表（自动初始化内置模板） |
| POST | `/api/v1/clinic/consents/templates` | 新建自定义模板 |
| POST | `/api/v1/clinic/consents/templates/{id}/disable` | 停用模板 |
| GET | `/api/v1/clinic/consents/documents?patientId=` | 已签署文书列表 |
| GET | `/api/v1/clinic/consents/documents/{id}` | 文书详情 |
| POST | `/api/v1/clinic/consents/documents/sign` | 签署（服务端快照正文） |
| POST | `/api/v1/clinic/consents/documents/{id}/void` | 作废（留痕） |

新增权限点：`clinic:oralexam:view/manage`、`clinic:consent:view/manage`，同时写入 H2 演示数据与生产迁移脚本；角色授权：平台/门店管理员可写，员工只读。

---

## 5. 关键决策

1. **只借鉴功能设计，不复制 DentOS 代码**：DentOS 为 AGPL-3.0，闭源 SaaS 直接复用代码/模板会触发开源义务；本次按现有 Java 栈独立实现。
2. **牙位规则只有一份**：继续用 `ToothCodes`，不引入 DentOS 的 Palmer 记法，避免同牙不同写法。
3. **内置模板按租户初始化，不做全局表**：避免为读全局模板把新表加进租户白名单而削弱隔离；新租户首次打开即自动生成。
4. **同意书正文快照**：模板改版不改历史签署内容；作废不删除。
5. **签到不猜患者**：电话预约缺关联档案时明确报错；不自动建档、不覆盖已有到诊记录。
6. **保留 AI 电话与资金真相源**：本次没有给预约加定金、没有改支付/账单，也没有改 `DialogueEngine`。
7. **修复一个既有测试日期抖动**：`OpsFlowTest` 原用“明天”构造排班，周末跑时演示医生不出诊导致失败；改为固定下一个工作日，仅测试代码变更，不影响业务代码。

---

## 6. 验证结果

- `DentalEnhancementsTest`：新增 4 例，覆盖预约签到与重复拦截、口腔检查与 FDI 校验、租户隔离、同意书签署/快照/作废；全部通过。
- 全量后端回归（`mvn clean test`，core + admin + patient）：**254 例通过，0 失败，0 错误**（最终数字以本分支测试报告为准）。
- 前端脚本语法检查：`node --check frontend/assets/js/console.js` 通过。
- 前端资源版本已从 `console.js?v=6.8` 提升到 `v=6.9`，避免强刷缓存前看不到新菜单。

---

## 7. 生产升级步骤

1. 备份数据库。
2. 执行 `sql/schema-oral-exam-consent-v22.sql`（幂等，含建表与权限点；无 DROP、无历史数据 UPDATE）。
3. 重新构建并部署后端；前端随后端静态资源一起发布。
4. 用管理员账号登录确认左侧出现“口腔检查”“知情同意书”菜单；员工账号应只看到菜单、不能写。
5. 首次打开“知情同意书”会自动为当前门店初始化内置模板；请由机构法务审阅后再正式使用。

---

## 8. 未纳入本次改动

- 椅位/牙椅排班与叫号屏
- 技工单/加工单
- 消毒灭菌与器械批次追溯
- 种植体/耗材患者级召回追溯
- 会员次卡语义、回访录音与客户通聚合
- 微信订阅消息与定时补推
- 病历打印导出、商户级多店汇总

这些能力已列入此前的 `齿语AI_vs_GD-DentOS_功能对比与借鉴清单.md`，建议按 P1/P2 继续迭代。
