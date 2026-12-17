# 本地 MySQL 环境说明

更新于 2026-12-08 · 解决 `Table 'mysql.proc' doesn't exist` / `user.MYD not found` 那组报错

## 一、故障是什么

你遇到的四条报错其实是**两件事**：

| 报错 | 真实含义 |
|---|---|
| `Table 'mysql.proc' doesn't exist` | 工具在反向解析（Introspect）表结构时要读 `mysql.proc`，而这台实例的系统库里没有这张表 |
| `File '.\mysql\user.MYD' not found` | 服务端连 `mysql.user` 的 MyISAM 数据文件都找不到 → **系统权限表整个缺失** |
| `File '.\mysql\procs_priv.MYD' not found` | 同上 |

我核对了当时在跑的那个实例（`D:\WorkSpace\mysql-5.7.44-winx64`，服务名 `MySql57`）：

- `data\mysql` 里**只剩 15 个 InnoDB 系统表**（`help_*`、`time_zone_*`、`plugin` 等）
- **18 个 MyISAM 核心权限表一个都没有**：`user`、`db`、`proc`、`tables_priv`、`columns_priv`、`procs_priv`、`host`
- 它的启动参数指向的 `my.ini` **文件已经不存在**
- 而且它在 **3307** 端口，不是 3306

结论：**这份数据目录是残缺的**，不是工具或驱动的问题。这种状态没法靠改配置修回来——`mysql` 系统库缺了 `user` 表，连认证都没法做。

## 二、现在用的是什么

机器上还有一份完整干净的数据目录，我确认过 `D:\WorkSpace\mysql57clean\mysql-5.7.44-winx64\data\mysql` 有 **75 个文件、18 个核心权限表齐全**。

它原本起不来，原因是 `my.ini` 写坏了——少了换行，`[client]` 段被拼进了值里：

```ini
default-storage-engine=INNODB[client]
port=3307[mysql]
```

我另写了一份正确的 `my-3306.ini`，用它启动：

| 项 | 值 |
|---|---|
| 版本 | MySQL 5.7.44 |
| 端口 | **3306** |
| 安装目录 | `D:\WorkSpace\mysql57clean\mysql-5.7.44-winx64` |
| 数据目录 | 同上 `\data` |
| 配置文件 | 同上 `\my-3306.ini` |
| 账号 / 密码 | `root` / `root` |
| 业务库 | **`chiyu_ai`**（下划线） |

已建 14 张表并导入演示数据，实测通过：

```
登录 admin/Admin@123 → 200，可见 3 家门店
商户列表 → 2 家（MY-0001 服务中、MY-0002 还剩 23 天到期）
门店 1001 → 齿语口腔（国贸店），公布号 010-88880001
价目表 → 5 项，6800/12800/1200 中文正常
```

## 三、怎么用

**启动**：双击 `D:\WorkSpace\mysql57clean\mysql-5.7.44-winx64\start-mysql-3306.cmd`
（窗口关掉就停；前台带日志，出问题能直接看到）

**停止**：双击 `stop-mysql-3306.cmd`

**IDEA / Workbench / Navicat 连接参数**

```
Host: 127.0.0.1    Port: 3306
User: root         Password: root
Database: chiyu_ai
```

连上后 Introspect 不会再报错——`mysql.proc` 在这份实例里是存在的。

**后端连 MySQL 启动**

```bash
cd chiyu-ai/backend
export MYSQL_HOST=127.0.0.1 MYSQL_PORT=3306 MYSQL_DB=chiyu_ai MYSQL_USER=root MYSQL_PASSWORD=root
./mvn21.sh spring-boot:run -Dspring-boot.run.profiles=mysql
```

`application-mysql.yml` 的默认值就是 `localhost:3306 / root / root / chiyu_ai`，所以本机不配环境变量也能起。

## 四、还有两件事需要你决定（都要管理员权限，我没有）

### 1. 那个坏掉的 `MySql57` 服务还在 3307 端口跑着

它不会影响 3306，但会**误导工具**——如果哪天有人连 3307，又会看到同样的报错。建议让它改为指向干净的这份，或者干脆停掉。

以**管理员**身份开一个命令提示符，执行：

```cmd
REM 先停掉旧的（它指向残缺的 data 目录）
sc stop MySql57
sc config MySql57 binPath= "\"D:\WorkSpace\mysql57clean\mysql-5.7.44-winx64\bin\mysqld.exe\" --defaults-file=\"D:\WorkSpace\mysql57clean\mysql-5.7.44-winx64\my-3306.ini\""
sc start MySql57
```

这样做之后，**开机自动启动** MySQL，不用每次双击脚本。

> 注意 `binPath=` 后面必须有空格，`sc` 的语法就是这样，少了会报错。

### 2. 那两份残缺的数据目录可以清理

- `D:\WorkSpace\mysql-5.7.44-winx64\data`（缺系统表，`chiyu-ai` 库还在里面，是带横线的库名）
- `D:\WorkSpace\mysql-5.7.41-winx64\Data1`（12 个文件，也是残的）

建议先压缩备份再删，不要直接删——万一里面有你自己建过的东西。

## 五、几个提醒

1. **库名别再带横线**。旧实例里有个 `chiyu@002dai` 目录，那是 `chiyu-ai`（带 `-`）被 MySQL 转义后的名字。带横线的库名每条 SQL 都要加反引号，应用配置里也会踩坑。**统一用 `chiyu_ai`**。
2. **root/root 只适合本机开发**。要对外暴露必须先改密码，并且新建专用账号（只授权 `chiyu_ai`），不要用 root 跑应用。
3. **`data-demo.sql` 开头是 DELETE**，只能在演示库执行，别在真实数据上跑。
4. 表结构改动后，记得同步更新 `sql/schema-mysql.sql`——那份是生产参考口径。
