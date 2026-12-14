#!/usr/bin/env bash
# =============================================================================
# 齿语 AI - 服务器初始化脚本（阿里云 ECS / 轻量应用服务器）
# =============================================================================
# 作用：把一台全新的 Linux 机器准备成能跑本项目 Docker 编排的状态。
#
# 会做这些事（都可重复执行）：
#   1. 校准时区为 Asia/Shanghai
#   2. 安装 Docker 与 compose 插件（使用阿里云镜像源）
#   3. 配置 Docker 日志轮转，避免容器日志把磁盘写满
#   4. 小内存机器加 2G swap（2C2G 跑 MySQL + JVM 必须要有）
#   5. 内核参数微调（swap 倾向、连接队列）
#   6. 放通防火墙 80/443（若启用了 firewalld/ufw）
#
# 不会做的事：
#   · 不改阿里云安全组（在控制台配，见部署指南第 4 节）
#   · 不安装数据库、不启动业务（由 docker compose 负责）
#   · 不动已有业务数据
#
# 用法：以 root 执行
#   bash deploy/init-server.sh
# =============================================================================

set -euo pipefail

log() { echo -e "\n\033[1;36m[$(date '+%H:%M:%S')] $*\033[0m"; }
warn() { echo -e "\033[1;33m[注意] $*\033[0m"; }
die() { echo -e "\033[1;31m[失败] $*\033[0m" >&2; exit 1; }

[ "$(id -u)" -eq 0 ] || die "请用 root 执行（sudo bash deploy/init-server.sh）"

# ---------------------------------------------------------------- 基础环境
log "1/6 校准时区"
timedatectl set-timezone Asia/Shanghai 2>/dev/null || ln -snf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime
date

log "2/6 安装 Docker"
if command -v docker >/dev/null 2>&1; then
    echo "Docker 已安装：$(docker --version)"
else
    # 用阿里云镜像源装，避免国内直连 download.docker.com 超时
    curl -fsSL https://get.docker.com | bash -s docker --mirror Aliyun \
        || die "Docker 安装失败。可改为手动安装后重跑本脚本"
fi

systemctl enable docker >/dev/null 2>&1 || true
systemctl start docker
docker --version

log "3/6 安装 compose 插件"
if docker compose version >/dev/null 2>&1; then
    echo "compose 已可用：$(docker compose version --short 2>/dev/null || echo ok)"
else
    if command -v dnf >/dev/null 2>&1; then
        dnf install -y docker-compose-plugin || true
    elif command -v yum >/dev/null 2>&1; then
        yum install -y docker-compose-plugin || true
    elif command -v apt-get >/dev/null 2>&1; then
        apt-get update -qq && apt-get install -y docker-compose-plugin || true
    fi
    docker compose version >/dev/null 2>&1 \
        || warn "compose 未安装成功，可手动执行 apt/dnf install docker-compose-plugin"
fi

# ---------------------------------------------------------------- Docker 日志轮转
log "4/6 配置 Docker 日志轮转（单文件 20M，最多 3 个）"
mkdir -p /etc/docker
if [ ! -f /etc/docker/daemon.json ]; then
    # 镜像加速地址不写死：通过环境变量 DOCKER_MIRROR 注入（如 https://xxx.mirror.aliyuncs.com）
    # 不设则不加 registry-mirrors，直接走 Docker Hub（阿里云 ECS 出网通常可达）
    if [ -n "${DOCKER_MIRROR:-}" ]; then
        cat > /etc/docker/daemon.json <<JSON
{
  "log-driver": "json-file",
  "log-opts": { "max-size": "20m", "max-file": "3" },
  "registry-mirrors": ["${DOCKER_MIRROR}"]
}
JSON
        echo "已写入 /etc/docker/daemon.json（加速源：${DOCKER_MIRROR}）"
    else
        cat > /etc/docker/daemon.json <<'JSON'
{
  "log-driver": "json-file",
  "log-opts": { "max-size": "20m", "max-file": "3" }
}
JSON
        echo "已写入 /etc/docker/daemon.json（未配置加速源，走 Docker Hub）"
    fi
    systemctl restart docker
else
    warn "/etc/docker/daemon.json 已存在，跳过（如需日志轮转请手动合并 log-opts）"
fi

# ---------------------------------------------------------------- swap
log "5/6 检查内存与 swap"
MEM_MB=$(awk '/MemTotal/{printf "%d", $2/1024}' /proc/meminfo)
SWAP_MB=$(awk '/SwapTotal/{printf "%d", $2/1024}' /proc/meminfo)
echo "内存 ${MEM_MB}MB，swap ${SWAP_MB}MB"
if [ "$SWAP_MB" -lt 1024 ] && [ "$MEM_MB" -le 2600 ]; then
    if [ ! -f /swapfile ]; then
        echo "内存偏小，创建 2G swap（MySQL + JVM 同时跑时能避免 OOM Killer 杀进程）"
        fallocate -l 2G /swapfile || dd if=/dev/zero of=/swapfile bs=1M count=2048 status=none
        chmod 600 /swapfile
        mkswap /swapfile >/dev/null
        swapon /swapfile
        grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
    fi
    sysctl -w vm.swappiness=10 >/dev/null
    grep -q '^vm.swappiness' /etc/sysctl.conf || echo 'vm.swappiness=10' >> /etc/sysctl.conf
else
    echo "内存/swap 充足，跳过"
fi

# 连接队列：并发不高但 Nginx + Docker 默认值偏小
sysctl -w net.core.somaxconn=1024 >/dev/null 2>&1 || true
grep -q '^net.core.somaxconn' /etc/sysctl.conf || echo 'net.core.somaxconn=1024' >> /etc/sysctl.conf

# ---------------------------------------------------------------- 防火墙
log "6/6 检查本机防火墙"
if systemctl is-active --quiet firewalld 2>/dev/null; then
    firewall-cmd --permanent --add-service=http >/dev/null
    firewall-cmd --permanent --add-service=https >/dev/null
    firewall-cmd --reload >/dev/null
    echo "firewalld 已放通 80/443"
elif command -v ufw >/dev/null 2>&1 && ufw status | grep -q active; then
    ufw allow 80/tcp >/dev/null
    ufw allow 443/tcp >/dev/null
    echo "ufw 已放通 80/443"
else
    echo "本机未启用防火墙（阿里云默认由安全组控制）"
fi

# ---------------------------------------------------------------- 收尾
cat <<'DONE'

============================================================
初始化完成。接下来：

1) 把代码传到服务器（任选一种）
     git clone <你的仓库地址> /opt/chiyu-ai
   或在本地打包上传：
     tar czf chiyu-ai.tar.gz chiyu-ai && scp chiyu-ai.tar.gz root@<IP>:/opt/

2) 配置口令
     cd /opt/chiyu-ai/deploy
     cp .env.example .env
     vim .env                 # 改数据库口令与 CHIYU_JWT_SECRET

3) 启动
     docker compose up -d --build
     docker compose ps
     curl http://127.0.0.1/health

4) 浏览器访问
     http://<公网IP>/console.html

⚠ 别忘了在阿里云控制台的安全组放通 80/443，
   否则本机 curl 正常、外部访问不通。
============================================================
DONE
