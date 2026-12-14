#!/usr/bin/env bash
# =============================================================================
# 齿语 AI 单机版 · 一键安装
# -----------------------------------------------------------------------------
# 做四件事：检查环境 → 准备配置 → 生成/复用 jar → 启动
# 可重复执行：已启动的会重建容器，数据保留在 deploy/data 下
#
# 用法：
#   bash deploy/install.sh              # 交互式，缺配置会提示
#   bash deploy/install.sh --prebuilt   # 强制使用安装包自带 jar
# =============================================================================
set -euo pipefail

cd "$(dirname "$0")"
ROOT=$(cd .. && pwd)
FORCE_PREBUILT=0
[ "${1:-}" = "--prebuilt" ] && FORCE_PREBUILT=1

log() { printf '\n\033[1;36m== %s ==\033[0m\n' "$*"; }
ok()  { printf '  \033[1;32m✓\033[0m %s\n' "$*"; }
die() { printf '\033[1;31m✗ %s\033[0m\n' "$*" >&2; exit 1; }

# --------------------------------------------------------------- 1. 环境检查
log "1/4 环境检查"
command -v docker >/dev/null 2>&1 || die "未安装 Docker，请先安装 Docker 24+"
docker compose version >/dev/null 2>&1 || die "未安装 Docker Compose v2（docker compose 子命令不可用）"
docker info >/dev/null 2>&1 || die "Docker 未启动或当前用户无权限（试试 sudo 或把用户加入 docker 组）"
ok "Docker $(docker version --format '{{.Server.Version}}')"

MEM_MB=$(awk '/MemTotal/{printf "%d", $2/1024}' /proc/meminfo 2>/dev/null || echo 0)
if [ "$MEM_MB" -gt 0 ] && [ "$MEM_MB" -lt 3000 ]; then
  printf '  \033[1;33m!\033[0m 内存仅 %sMB，建议 4GB 以上；若启动失败请改用安装包（--prebuilt）\n' "$MEM_MB"
fi

# --------------------------------------------------------------- 2. 配置文件
log "2/4 准备配置"
if [ ! -f .env.private ]; then
  cp .env.private.example .env.private
  ok "已从示例生成 .env.private"
  echo "  请修改以下三项后重新执行本脚本："
  echo "    MYSQL_PASSWORD / MYSQL_ROOT_PASSWORD / CHIYU_JWT_SECRET"
  # 检测是否仍是示例占位值
  if grep -q '请替换为' .env.private; then
    die "检测到示例占位口令，请先编辑 deploy/.env.private"
  fi
else
  ok "复用已有 .env.private"
fi

# --------------------------------------------------------------- 3. 产物
log "3/4 准备应用产物"
ADMIN_JAR="$ROOT/backend/prebuilt/chiyu-admin/app.jar"
PATIENT_JAR="$ROOT/backend/prebuilt/chiyu-patient/app.jar"
export BACKEND_DOCKERFILE=Dockerfile.prebuilt

if [ -f "$ADMIN_JAR" ] && [ -f "$PATIENT_JAR" ]; then
  ok "使用安装包自带的 jar（无需编译）"
elif [ "$FORCE_PREBUILT" = "1" ]; then
  die "指定了 --prebuilt 但 backend/prebuilt 下没有 jar，请重新下载完整安装包"
else
  echo "  未发现预构建 jar，改用源码本地编译（需要 JDK 21 + Maven）"
  bash "$ROOT/deploy/build-jars.sh"
  export BACKEND_DOCKERFILE=Dockerfile.prebuilt
fi

# --------------------------------------------------------------- 4. 启动
log "4/4 启动服务"
docker compose -f docker-compose.private.yml --env-file .env.private up -d --build

HTTP_PORT=$(grep -E '^PRIVATE_HTTP_PORT=' .env.private | cut -d= -f2)
HTTP_PORT=${HTTP_PORT:-8088}

echo
echo "  等待服务就绪（首次约 1-2 分钟，MySQL 初始化建表）..."
for i in $(seq 1 60); do
  if curl -fsS --max-time 3 "http://127.0.0.1:$HTTP_PORT/api/v1/public/health" 2>/dev/null | grep -q '"db":"UP"'; then
    ok "服务已就绪"
    break
  fi
  sleep 3
done

IP=$(hostname -I 2>/dev/null | awk '{print $1}')
echo
printf '\033[1;32m安装完成\033[0m\n'
echo "  访问地址： http://${IP:-127.0.0.1}:$HTTP_PORT"
echo "  默认账号： admin / Admin@123"
echo "  请立即修改默认密码，并保持 deploy/data 目录参与日常备份"
echo
echo "  常用命令："
echo "    docker compose -f docker-compose.private.yml --env-file .env.private logs -f admin-api"
echo "    docker compose -f docker-compose.private.yml --env-file .env.private ps"
echo "    bash backup-private.sh          # 备份数据库与附件"
