#!/usr/bin/env bash
# 部署后清理。40G 盘反复构建镜像很容易被撑满，主要占用是构建缓存与悬空镜像，
# 不是代码快照（代码是逐文件覆盖同步，始终只有一份）。
#
# 用法：bash cleanup.sh            # 常规清理
#       RETAIN_BACKUPS_DAYS=3 bash cleanup.sh
#
# 注意：cleanup 会删掉构建缓存，下次 build 会慢 1~2 分钟；换来的是每次省下 1~3GB。
set -uo pipefail
cd "$(dirname "$0")"

RETAIN_BACKUPS_DAYS=${RETAIN_BACKUPS_DAYS:-7}
CACHE_KEEP_HOURS=${CACHE_KEEP_HOURS:-24}

echo "==> 清理悬空镜像（<none>）"
docker image prune -f 2>&1 | tail -2

echo "==> 清理 ${CACHE_KEEP_HOURS} 小时前的构建缓存"
docker builder prune -f --filter "until=${CACHE_KEEP_HOURS}h" 2>&1 | tail -2

echo "==> 清理 ${RETAIN_BACKUPS_DAYS} 天前的数据库备份"
find backups -type f -mtime +"${RETAIN_BACKUPS_DAYS}" -print -delete 2>/dev/null || true

echo "==> 清理 /tmp 下 7 天前的临时脚本与快照"
find /tmp -maxdepth 1 -name 'chiyu*' -mtime +7 -print -delete 2>/dev/null || true

echo "==> 清理 /opt 下旧安装包（代码已同步到 /opt/chiyu-ai，包本身不再需要）"
find /opt -maxdepth 1 -name 'chiyu-*.tar.gz' -mtime +1 -print -delete 2>/dev/null || true
find /opt -maxdepth 1 -name 'miniapp-h5*.tar.gz' -mtime +1 -print -delete 2>/dev/null || true

echo "==> 清理空的遗留备份目录"
for d in /opt/chiyu-backup /opt/chiyu-backups; do
  [ -d "$d" ] && [ -z "$(ls -A "$d" 2>/dev/null)" ] && rmdir "$d" && echo "已删空目录 $d"
done

echo "==> 当前状态"
df -h / | tail -1
docker images --format '{{.Repository}}:{{.Tag}} {{.Size}}' | head -6
