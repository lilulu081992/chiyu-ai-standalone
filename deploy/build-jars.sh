#!/usr/bin/env bash
# =============================================================================
# 生成预构建 jar 到 backend/prebuilt/<模块>/app.jar
# 供 Dockerfile.prebuilt 使用（避免在小内存机器上容器内跑 Maven）
#
# 前置：JDK 21 与 Maven 3.9+
# 用法：bash deploy/build-jars.sh
# =============================================================================
set -euo pipefail

cd "$(dirname "$0")/../backend"

if ! command -v mvn >/dev/null 2>&1; then
  echo "未找到 mvn，请先安装 Maven 3.9+ 与 JDK 21" >&2
  exit 1
fi

echo "== 构建 chiyu-admin / chiyu-patient =="
mvn -B -pl chiyu-admin,chiyu-patient -am package -DskipTests

mkdir -p prebuilt/chiyu-admin prebuilt/chiyu-patient
cp chiyu-admin/target/chiyu-admin-1.0.0.jar   prebuilt/chiyu-admin/app.jar
cp chiyu-patient/target/chiyu-patient-1.0.0.jar prebuilt/chiyu-patient/app.jar

ls -lh prebuilt/chiyu-admin/app.jar prebuilt/chiyu-patient/app.jar
echo "完成。接下来：bash deploy/install.sh"
