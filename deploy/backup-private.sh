#!/usr/bin/env bash
# =============================================================================
# 齿语 AI — 单诊所私有化备份（MySQL + 病历影像 + 配置）
# =============================================================================
# 与云端 backup.sh 的差别：额外打包本机影像目录 ./data/uploads。
# 私有化部署没有云盘兜底，影像一旦丢了不可逆，必须纳入备份。
#
# 用法：
#   cd deploy && bash backup-private.sh
#   BACKUP_DIR=/mnt/usb/chiyu-backup bash backup-private.sh   # 备到外接盘
#   KEEP_DAYS=30 bash backup-private.sh                       # 保留 30 天
#
# 加到 crontab（每天 03:30，备到第二块硬盘）：
#   30 3 * * * cd /opt/chiyu-ai/deploy && bash backup-private.sh >> /var/log/chiyu-backup.log 2>&1
# =============================================================================

set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-./backups}"
KEEP_DAYS="${KEEP_DAYS:-7}"
STAMP=$(date '+%Y%m%d-%H%M%S')
MYSQL_CONTAINER="${MYSQL_CONTAINER:-chiyu-private-mysql}"
UPLOADS_DIR="${UPLOADS_DIR:-./data/uploads}"

mkdir -p "$BACKUP_DIR"

if [ -f .env.private ]; then
    # shellcheck disable=SC1091
    set -a; . ./.env.private; set +a
elif [ -f .env ]; then
    # shellcheck disable=SC1091
    set -a; . ./.env; set +a
else
    echo "[失败] 当前目录没有 .env.private 或 .env" >&2
    exit 1
fi

DB="${MYSQL_DB:-chiyu_ai}"
ROOT_PW="${MYSQL_ROOT_PASSWORD:?缺少 MYSQL_ROOT_PASSWORD}"

echo "[$(date '+%F %T')] 开始备份 $DB"

# 1) 数据库：--single-transaction 热备，不锁表
docker exec "$MYSQL_CONTAINER" \
    mysqldump -uroot -p"$ROOT_PW" \
    --single-transaction --quick --routines --events \
    --default-character-set=utf8mb4 \
    "$DB" | gzip > "$BACKUP_DIR/db-$STAMP.sql.gz"

# 2) 病历影像：CBCT/全景片不可逆，必须备份
if [ -d "$UPLOADS_DIR" ]; then
    tar czf "$BACKUP_DIR/uploads-$STAMP.tar.gz" -C "$(dirname "$UPLOADS_DIR")" "$(basename "$UPLOADS_DIR")"
else
    echo "[提示] 影像目录 $UPLOADS_DIR 不存在，跳过影像备份"
fi

# 3) 配置：密钥与口令丢了等于系统重建
tar czf "$BACKUP_DIR/conf-$STAMP.tar.gz" \
    .env.private docker-compose.private.yml nginx/chiyu.conf 2>/dev/null || true

DB_SIZE=$(du -h "$BACKUP_DIR/db-$STAMP.sql.gz" | cut -f1)
echo "[$(date '+%F %T')] 完成：db-$STAMP.sql.gz（$DB_SIZE）"

# 清理过期备份（按前缀分别清理）
find "$BACKUP_DIR" -name 'db-*.sql.gz' -mtime +"$KEEP_DAYS" -delete 2>/dev/null || true
find "$BACKUP_DIR" -name 'uploads-*.tar.gz' -mtime +"$KEEP_DAYS" -delete 2>/dev/null || true
find "$BACKUP_DIR" -name 'conf-*.tar.gz' -mtime +"$KEEP_DAYS" -delete 2>/dev/null || true

echo "[$(date '+%F %T')] 已保留最近 $KEEP_DAYS 天，目录 $BACKUP_DIR"
echo "[重要] 请定期把 $BACKUP_DIR 同步到另一块物理硬盘或异地，本机备份防不了硬盘损坏与勒索病毒"
