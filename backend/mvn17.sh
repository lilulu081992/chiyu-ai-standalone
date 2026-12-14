#!/usr/bin/env bash
# ===== 用 JDK 17 运行 Maven（Git Bash / macOS / Linux）=====
# 本机系统默认 JDK 可能是 1.8，直接跑 mvn 会报 record / switch 表达式语法错误。
# 这个脚本只在当前命令里指定 JDK 17。
#
# 用法：
#   ./mvn17.sh clean test
#   ./mvn17.sh spring-boot:run -Dspring-boot.run.profiles=local

set -euo pipefail

if [ -n "${CHIYU_JDK17:-}" ]; then
  JAVA_HOME="$CHIYU_JDK17"
elif [ -x "$HOME/.jdks/jdk-17.0.2/bin/javac" ]; then
  JAVA_HOME="$HOME/.jdks/jdk-17.0.2"
elif [ -x "/usr/libexec/java_home" ] && /usr/libexec/java_home -v 17 >/dev/null 2>&1; then
  JAVA_HOME="$(/usr/libexec/java_home -v 17)"
else
  echo "[ERROR] 没找到 JDK 17。请安装后设置 CHIYU_JDK17 指向 JDK 17 目录。" >&2
  exit 1
fi

export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

echo "[chiyu] JAVA_HOME=$JAVA_HOME"
java -version 2>&1 | head -1

exec mvn "$@"
