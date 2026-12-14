#!/usr/bin/env bash
# =============================================================================
# 齿语 AI - 每日备份
# =============================================================================
# 备份内容：MySQL 全库 + .env（口令与密钥，丢了等于系统重建）
# 保留策略：默认 7 天，按天删除更早的
#
# 用法：
#   bash deploy/backup.sh                 # 备份到 ./backups
#   BACKUP_DIR=/data/backup bash deploy/backup.sh
#
# 加到 crontab（每天 03:30）：
#   30 3 * * * cd /opt/chiyu-ai/deploy && bash backup.sh >> /var/log/chiyu-backup.log 2>&1
# =============================================================================

set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-./backups}"
KEEP_DAYS="${KEEP_DAYS:-7}"
STAMP=$(date '+%Y%m%d-%H%M%S')
MYSQL_CONTAINER="${MYSQL_CONTAINER:-chiyu-mysql}"

mkdir -p "$BACKUP_DIR"

# 从 .env 取口令，避免把密码写进 crontab
if [ -f .env ]; then
    # shellcheck disable=SC1091
    set -a; . ./.env; set +a
else
    echo "[失败] 当前目录没有 .env，请在 deploy/ 下执行" >&2
    exit 1
fi

DB="${MYSQL_DB:-chiyu_ai}"
ROOT_PW="${MYSQL_ROOT_PASSWORD:?缺少 MYSQL_ROOT_PASSWORD}"

echo "[$(date '+%F %T')] 开始备份 $DB"

# --single-transaction：InnoDB 热备，不锁表，业务不受影响
docker exec "$MYSQL_CONTAINER" \
    mysqldump -uroot -p"$ROOT_PW" \
    --single-transaction --quick --routines --events \
    --default-character-set=utf8mb4 \
    "$DB" | gzip > "$BACKUP_DIR/db-$STAMP.sql.gz"

# 配置也要备：.env 丢了，密钥和口令都没了
tar czf "$BACKUP_DIR/conf-$STAMP.tar.gz" .env docker-compose.yml nginx/chiyu.conf 2>/dev/null || true

DB_SIZE=$(du -h "$BACKUP_DIR/db-$STAMP.sql.gz" | cut -f1)
echo "[$(date '+%F %T')] 完成：db-$STAMP.sql.gz（$DB_SIZE）"

# 清理过期备份
find "$BACKUP_DIR" -name 'db-*.sql.gz' -mtime +"$KEEP_DAYS" -delete 2>/dev/null || true
find "$BACKUP_DIR" -name 'conf-*.tar.gz' -mtime +"$KEEP_DAYS" -delete 2>/dev/null || true

echo "[$(date '+%F %T')] 已保留最近 $KEEP_DAYS 天，目录 $BACKUP_DIR"
