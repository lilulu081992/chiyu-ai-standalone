#!/usr/bin/env bash
# ===== 用 JDK 21 运行 Maven（Git Bash / macOS / Linux）=====
# 本机系统默认 JDK 可能是 1.8，直接跑 mvn 会报 record / switch 表达式语法错误。
# 这个脚本只在当前命令里指定 JDK 21，不影响系统其他项目。
# 项目基线为 JDK 21（与部署镜像 maven:3.9-eclipse-temurin-21 一致）。
#
# 用法：
#   ./mvn21.sh clean test
#   ./mvn21.sh spring-boot:run -Dspring-boot.run.profiles=local

set -euo pipefail

pick_jdk() {
  # 1) 显式指定的环境变量（新名优先，兼容旧的 CHIYU_JDK17 写法）
  for v in "${CHIYU_JDK21:-}" "${JAVA21_HOME:-}"; do
    if [ -n "$v" ] && [ -x "$v/bin/javac" ]; then echo "$v"; return 0; fi
  done
  # 2) 本机 ~/.jdks 里任意 21.x 版本（Temurin / Oracle 均可）
  for d in "$HOME"/.jdks/jdk-21* "$HOME"/.jdks/temurin-21*; do
    if [ -x "$d/bin/javac" ]; then echo "$d"; return 0; fi
  done
  # 3) macOS 的 /usr/libexec/java_home
  if [ -x "/usr/libexec/java_home" ] && /usr/libexec/java_home -v 21 >/dev/null 2>&1; then
    /usr/libexec/java_home -v 21; return 0
  fi
  # 4) 兜底：当前 JAVA_HOME 本身就是 21
  if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ] \
     && "$JAVA_HOME/bin/java" -version 2>&1 | grep -q '"21\.'; then
    echo "$JAVA_HOME"; return 0
  fi
  return 1
}

if ! JAVA_HOME="$(pick_jdk)"; then
  echo "[ERROR] 没找到 JDK 21。请安装后设置 CHIYU_JDK21 指向 JDK 21 目录。" >&2
  exit 1
fi

export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

echo "[chiyu] JAVA_HOME=$JAVA_HOME"
java -version 2>&1 | head -1

exec mvn "$@"
