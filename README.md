# 齿语 AI · 口腔门诊管理系统（单机版）

> 一套可以装在自己电脑或诊所内网服务器上的口腔门诊管理系统。预约排班、电子病历、牙位检查、影像、技工单、收费结算、耗材库存、消息通知、备份还原，一个都不少。数据完全留在自己手里，不经过任何第三方云。

[![License](https://img.shields.io/badge/license-AGPL--3.0-blue.svg)](LICENSE)
[![Java](https://img.shields.io/badge/Java-21-orange.svg)](https://adoptium.net/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1.svg)](https://www.mysql.com/)

---

## 为什么做这个

市面上的口腔 SaaS 大多按门店数 + 年费收费，一家单店一年几千到上万。对很多开在社区里的小诊所来说，功能用不到一半，钱却要照付，而且患者资料都在别人服务器上。

这个项目把同一套系统做成**单机版**：一台普通电脑（或一台 2000 块的迷你主机）跑起来，局域网内几台电脑同时用，数据只在自己硬盘里。装好即用，不需要公网 IP，不需要买域名，断网也能开单。

> 说明：本仓库是单机部署版。作者另有一套多门店 SaaS 版本用于线上运营，两者共享同一套核心代码，本仓库启用了「私有化模式」开关，去掉了商户合同、门店授权、AI 分钟额度这些计费治理逻辑。

---

## 功能特性

### 患者与预约
- 患者档案：基本信息、过敏史、既往史、口腔检查记录、就诊时间线
- 预约排班：日历视图 + 30 分钟粒度时间轴，状态色区分待到店/已到店/已完成/已取消
- 号格日历：按医生放出时段，患者或前台点格建单
- 改约留痕：改约不覆盖原单，全程可追溯
- 月历标数：每天显示预约条数，一眼看出哪天忙

### 诊疗
- 电子病历：主诉、现病史、检查、诊断、处置、医嘱，支持模板
- 口腔检查：牙位图标记（龋齿、充填、缺失、修复、种植等）
- 知情同意书：模板化生成、电子签名留档
- 影像中心：X 光片 / 全景片上传、在线查看、阅片报告、标注与纠错闭环
- 技工单与义齿订单：加工单流转、厂商管理、义齿预设
- 治疗计划：分次治疗、进度跟踪

### 收费与库存
- 价目表强关联：开单必须选价目，价格由服务端下发并落快照，前端改价无效
- 价格快照：历史账单不受后续调价影响，事后可解释「为什么收这个价」
- 收费结算：应收、实收、欠费、退费，多种支付方式
- 会员与积分：储值、积分规则、积分流水
- 耗材库存：SKU、批次、出入库、效期提醒（可绑定到收费项目自动扣减）
- 打印模板：收据、处方、病历、同意书

### 运营
- 消息触达：短信、微信模板消息、站内信，发送记录可查
- 回访与咨询：在线咨询接待、患者转介与奖励
- 考勤排班：打卡记录与医生出诊排班联动
- 感控与设备：消毒记录、医废登记、设备台账与维护提醒
- 数据备份：每日自动备份、一键还原、迁移工具

### AI 能力（可选）
- 语音助手：本地热词 + 规则内核，不依赖外部模型也能用
- 大模型问答：可接任意 OpenAI 兼容接口；不配置时自动降级为 Mock，不影响主流程
- 语音识别与合成：默认 Mock（识别为空、合成无声），配置阿里云凭证后启用

> 所有 AI 能力都是**可选增强**。不配置任何外部服务，系统照样完整可用——这是刻意的设计。

---

## 技术栈

| 层 | 选型 |
|---|---|
| 后端 | Java 21 · Spring Boot 3.3 · Spring Security + JWT |
| 数据库 | MySQL 8.0（innodb，utf8mb4） |
| 前端 | 原生 HTML/CSS/JavaScript（无构建、无框架依赖，改完刷新即生效） |
| 部署 | Docker + Docker Compose（nginx 反代） |
| 存储 | 本地磁盘（可选对象存储 OSS） |

前端刻意不用 Vue/React：诊所环境经常要现场改个字段、加个按钮，原生 JS 让二次开发门槛降到最低，不需要装 Node、不需要等构建。

---

## 快速开始

### 环境要求

- 一台机器：Linux（推荐 Ubuntu 22.04+）或 Windows 10/11（装 Docker Desktop）
- 内存 ≥ 4GB（生产建议 8GB）
- 磁盘 ≥ 20GB
- 已安装 Docker 24+ 与 Docker Compose v2

### 三步启动

```bash
git clone https://gitee.com/<your-name>/chiyu-ai-standalone.git
cd chiyu-ai-standalone/deploy

# 1. 准备配置（把口令改成你自己的，别用示例值）
cp .env.private.example .env
vi .env

# 2. 启动
docker compose -f docker-compose.private.yml up -d

# 3. 看日志确认起来了
docker compose -f docker-compose.private.yml logs -f admin
```

浏览器打开 `http://<服务器IP>:8088` 即可。

### 默认账号

| 账号 | 密码 | 角色 | 说明 |
|---|---|---|---|
| `admin` | `Admin@123` | 平台管理员 | 首次装完用它登录 |
| `13900001111` | `Store@123` | 商户管理员 | 演示门店的店长账号 |

**装完第一件事：改掉这两个密码，并把 `.env` 里的 `CHIYU_JWT_SECRET` 换成自己的随机串。**

### .env 必须改的三项

```ini
MYSQL_PASSWORD=你的数据库口令
MYSQL_ROOT_PASSWORD=你的数据库 root 口令
CHIYU_JWT_SECRET=至少32字节的随机串   # 可用 openssl rand -base64 32 生成
```

其余可留空：留空即关闭对应能力（短信、对象存储、语音、大模型），不影响主流程。

---

## 目录结构

```
chiyu-ai-standalone/
├── backend/                    # Spring Boot 后端
│   ├── chiyu-core/             # 领域模型、仓储、公共能力
│   ├── chiyu-admin/            # 运营后台 API + 静态资源
│   ├── chiyu-patient/          # 患者端 API
│   └── Dockerfile
├── frontend/                   # 运营后台前端（原生 JS）
├── miniapp/                    # 患者端 H5 / 小程序
├── sql/                        # 建表脚本与增量 DDL（v30 ~ v40）
├── deploy/                     # 单机部署编排
│   ├── docker-compose.private.yml
│   ├── .env.private.example
│   ├── nginx/
│   ├── init-server.sh          # 服务器初始化
│   ├── backup-private.sh       # 备份脚本
│   └── cleanup.sh
├── docs/                       # 部署与使用文档
├── desktop/                    # Electron 桌面客户端（默认连本机 8088）
│   ├── main.js / preload.js / settings.html
│   ├── build-mac.sh            # macOS 上构建 dmg
│   ├── launcher/               # 免安装启动器（win / mac）
│   └── package.json            # electron-builder 配置（win / mac / linux）
├── mobile/                     # Capacitor 移动端壳（Android APK）
│   ├── capacitor.config.json
│   ├── build-apk.sh
│   └── www/index.html          # 服务器地址设置页
├── tools/                      # 运维小工具
├── release/                    # 安装包（见 Gitee Release）
├── donate/                     # 打赏
└── LICENSE                     # AGPL-3.0
```

---

## 安装包

不想自己编译的话，到 [Releases](../../releases) 下载现成的安装包：

| 包 | 内容 | 适用 |
|---|---|---|
| `chiyu-ai-standalone-x.y.z.zip` | 后端 jar + 前端文件 + deploy 编排 + 一键脚本 | 直接部署，不含编译环境 |

解压后进入 `deploy/`，按上面的「三步启动」执行即可（脚本会自动加载本地镜像，无需联网构建）。

---

## 客户端（桌面 / 手机）

系统是纯 Web 的，任何浏览器都能用。以下是可选的原生客户端，装不装都不影响使用。

| 平台 | 形态 | 获取方式 |
|---|---|---|
| Windows | 安装包 `ChiyuConsole-Setup-1.0.0.exe`（890KB 单文件） | **已随仓库提供**：见 [release/](release/)，或从 Release 页下载 |
| macOS | `ChiyuConsole-1.0.0-mac-{x64,arm64}.dmg` | **必须在 macOS 上**：`bash desktop/build-mac.sh`，或从 CI 下载 |
| Android | `chiyu-mobile-debug.apk` | `bash mobile/build-apk.sh`（需 Android SDK），或从 CI 下载 |
| 任意 | 免安装启动器 | `desktop/launcher/win`、`desktop/launcher/mac` 里的脚本，双击即用 |

Windows 客户端不是 Electron，而是用 .NET Framework 4.8 + 系统 WebView2 运行时写的原生程序（源码在 `desktop/win/`）。好处是只有 890KB、启动快、不捆绑 100MB 的浏览器内核；代价是依赖 Win10 1903+ 自带的 WebView2 运行时（Win11 与装了新版 Edge 的机器都有，缺失时程序会给出下载链接）。

安装包做了什么：解压到 `%LOCALAPPDATA%\ChiyuConsole\app`，创建桌面与开始菜单快捷方式，卸载时只删程序不动服务器数据，并保留你填过的服务器地址。

三点说明：

1. **dmg 无法在 Windows/Linux 上产出**。dmg 依赖 macOS 的 `hdiutil` 与 `codesign`，electron-builder 会直接拒绝跨平台构建 mac 目标。Windows 上请只跑 `dist:win`。
2. **APK 需要 Android SDK**（JDK 21 + platform-tools + platforms;android-34 + build-tools;34.0.0）。没装的话 `build-apk.sh` 会给出提示。
3. CI 已配好三平台构建：`.github/workflows/build-clients.yml`，手动触发或打 `v*` 标签即可，产物在 Artifacts 里。Gitee 用户可把同一份 YAML 挪到 Gitee Go 使用。

桌面端默认连 `http://localhost:8088`（客户端与服务同机时零配置）；服务在别的机器上时，首次启动连不上会自动跳到设置页，填局域网地址即可。移动端首次启动会让你填服务器地址，填一次就会记住。

---

## 常见问题

**Q：能不能不装 Docker？**

可以。装好 JDK 21 + MySQL 8，导入 `sql/schema-mysql.sql`，用 `java -jar chiyu-admin.jar --spring.profiles.active=prod,private` 启动，前面挂个 nginx 即可。Docker 只是让这件事更省心。

**Q：局域网其他电脑打不开？**

检查服务器防火墙是否放行 8088 端口，以及 `.env` 里的端口有没有改过。

**Q：数据在哪？怎么备份？**

MySQL 数据在 Docker 卷 `chiyu-private-mysql-data` 里，附件在 `deploy/data/uploads`。`deploy/backup-private.sh` 会把两者一起打包，建议加到 crontab 每天跑，并把备份同步到移动硬盘或另一台机器——单机部署最怕的就是硬盘坏。

**Q：怎么升级？**

拉新代码 → `docker compose -f docker-compose.private.yml up -d --build`。增量 DDL 在 `sql/schema-*.sql`，按版本号顺序执行；升级前先跑一次备份脚本。

**Q：能改成多门店吗？**

可以，把 `.env` 里的 `CHIYU_PRIVATE_TENANT_ID` 留空即回到 SaaS 多租户模式，但商户合同、门店授权这些计费模块需要你自己补。

**Q：商用需要授权吗？**

AGPL-3.0：自己诊所内部用，随便用、随便改，不用付钱也不用开源你的改动。但如果你把它改成产品卖给别人、或以网络服务形式对外提供，必须同样以 AGPL-3.0 开源你的修改。

---

## 参与贡献

欢迎提 Issue 和 PR。特别欢迎这几类：

- 真实诊所使用中遇到的流程问题（比功能建议有价值得多）
- 牙位图、病历模板、打印模板的补充
- 部署脚本对不同系统的适配（群晖、树莓派、Windows Server）

提交前请确保：后端能编译（`mvn -pl chiyu-admin -am package -DskipTests`），前端改动在浏览器里实际点过。

---

## 打赏

如果这套系统帮你省了软件年费，或者帮你把诊所的流程理顺了一点，可以请作者喝杯咖啡。完全自愿，不影响任何功能。

<div align="center">
  <img src="donate/wechat.png" width="220" alt="微信收款码">
  &nbsp;&nbsp;&nbsp;&nbsp;
  <img src="donate/alipay.png" width="220" alt="支付宝收款码">
  <br>
  <sub>微信 / 支付宝</sub>
</div>

> 收款码图片放在 `donate/` 目录。暂时显示不出来是正常的——作者还没上传，你可以先 Star 一下。

不打赏也完全没关系。提个有价值的 Issue、把踩过的坑写进文档，同样是帮忙。

---

## 许可证

[GNU Affero General Public License v3.0](LICENSE)

简单说：
- ✅ 自用、商用（自己诊所内部使用）、修改、分发
- ⚠️ 分发或作为网络服务提供时，必须开源你的修改，且同样使用 AGPL-3.0
- ❌ 不能闭源包装成商业产品售卖

---

<div align="center">
  <sub>如果这个项目对你有用，点个 Star 是最好的支持 ⭐</sub>
</div>
