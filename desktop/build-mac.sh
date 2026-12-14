#!/usr/bin/env bash
# =============================================================================
# 在 macOS 上构建「单机版」安装包（.app + dmg）
# -----------------------------------------------------------------------------
# 产物和 Windows 版是同一套思路：自带 Java 运行时 + H2 文件库 + 后端 jar，
# 双击图标即用，没有服务器地址要填，关掉即停，数据留在本机。
#
# 为什么必须在 macOS 上跑：dmg 需要 hdiutil，代码签名需要 codesign，
# 这两样只在 macOS 上存在。Windows 上无法产出 dmg。
#
# 前置：JDK 21+（JAVA_HOME 指向它）、Maven 3.9+、Xcode Command Line Tools
# 用法：
#   bash desktop/build-mac.sh
# 产物：release/ChiyuConsole-1.0.0-mac-<arch>.dmg
# =============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
VERSION="${VERSION:-1.0.0}"
ARCH="$(uname -m)"                    # arm64 / x86_64
WORK="$ROOT/build/mac"
APP="$WORK/齿语AI.app"
DMG_ROOT="$WORK/dmg"
OUT="$ROOT/release/ChiyuConsole-${VERSION}-mac-${ARCH}.dmg"

if [ "$(uname -s)" != "Darwin" ]; then
  echo "✗ 当前不是 macOS，dmg 只能在 macOS 上构建。" >&2
  exit 1
fi

echo "== 1/5 编译后端 =="
cd "$ROOT/backend"
mvn -q -pl chiyu-admin -am package -DskipTests
JAR="$(ls chiyu-admin/target/chiyu-admin-*.jar | grep -v original | head -1)"
echo "   jar: $JAR"

echo "== 2/5 生成精简运行时（jlink）=="
JDK_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 21 2>/dev/null || /usr/libexec/java_home)}"
rm -rf "$WORK/runtime"
"$JDK_HOME/bin/jlink" \
  --add-modules java.base,java.logging,java.sql,java.naming,java.desktop,java.management,java.security.jgss,java.instrument,java.xml,jdk.unsupported,java.net.http,jdk.crypto.ec,jdk.zipfs,jdk.charsets,java.transaction.xa,jdk.management \
  --compress=zip-6 --strip-debug --no-header-files --no-man-pages \
  --output "$WORK/runtime"

echo "== 3/5 组装 .app =="
rm -rf "$APP" "$DMG_ROOT"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources/app" "$APP/Contents/Resources/runtime"
cp "$JAR" "$APP/Contents/Resources/app/chiyu-admin.jar"
cp -R "$WORK/runtime/." "$APP/Contents/Resources/runtime/"

cat > "$APP/Contents/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleName</key><string>齿语AI</string>
  <key>CFBundleDisplayName</key><string>齿语 AI 口腔门诊管理系统</string>
  <key>CFBundleIdentifier</key><string>com.chiyu.console</string>
  <key>CFBundleVersion</key><string>__VERSION__</string>
  <key>CFBundleShortVersionString</key><string>__VERSION__</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleExecutable</key><string>ChiyuConsole</string>
  <key>CFBundleIconFile</key><string>icon</string>
  <key>LSMinimumSystemVersion</key><string>11.0</string>
  <key>NSHighResolutionCapable</key><true/>
  <key>LSApplicationCategoryType</key><string>public.app-category.medical</string>
</dict>
</plist>
PLIST
sed -i '' "s/__VERSION__/$VERSION/g" "$APP/Contents/Info.plist"
[ -f "$ROOT/desktop/build/icon.png" ] && cp "$ROOT/desktop/build/icon.png" "$APP/Contents/Resources/icon.png" || true

# 启动脚本：找空闲端口 → 首次建库 → 起 Java → 健康检查 → 开浏览器
cat > "$APP/Contents/MacOS/ChiyuConsole" <<'LAUNCHER'
#!/bin/bash
set -u
HERE="$(cd "$(dirname "$0")/../Resources" && pwd)"
JAVA="$HERE/runtime/bin/java"
JAR="$HERE/app/chiyu-admin.jar"
DATA="$HOME/Library/Application Support/ChiyuConsole/data"
mkdir -p "$DATA/logs" "$DATA/db" "$DATA/uploads"
LOG="$DATA/logs/launcher.log"
log() { echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*" >> "$LOG"; }

# 单实例
if pgrep -f "chiyu-admin.jar" >/dev/null 2>&1; then
  PORT=$(cat "$DATA/port.txt" 2>/dev/null || echo 18088)
  open "http://127.0.0.1:$PORT/console.html"
  exit 0
fi

# 端口
PORT=18088
while nc -z 127.0.0.1 "$PORT" >/dev/null 2>&1; do PORT=$((PORT+1)); done
echo "$PORT" > "$DATA/port.txt"

# 密钥
if [ ! -s "$DATA/secret.txt" ]; then
  openssl rand -base64 48 > "$DATA/secret.txt"
fi
export CHIYU_JWT_SECRET="$(cat "$DATA/secret.txt")"
# 门店大模型 Key 的 AES 主密钥：单独一个文件，换掉会导致已存 Key 解不开
if [ ! -s "$DATA/llm-secret.txt" ]; then
  openssl rand -base64 48 > "$DATA/llm-secret.txt"
fi
export CHIYU_LLM_KEY_SECRET="$(cat "$DATA/llm-secret.txt")"
export CHIYU_DATA_DIR="$DATA"
export CHIYU_STORAGE_ROOT="$DATA/uploads"
export CHIYU_PRIVATE_TENANT_ID=1001

# 首次才灌种子数据（data.sql 是全量 DELETE+INSERT，之后必须 never）
if [ -f "$DATA/db/chiyu.mv.db" ]; then export CHIYU_SQL_INIT=never; else export CHIYU_SQL_INIT=always; fi

log "启动服务 port=$PORT init=$CHIYU_SQL_INIT"
"$JAVA" -Xms256m -Xmx640m -Xss512k -XX:+UseSerialGC -XX:MaxMetaspaceSize=256m \
  -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai \
  -jar "$JAR" --spring.profiles.active=standalone --server.port="$PORT" >> "$LOG" 2>&1 &
PID=$!

cleanup() { kill "$PID" >/dev/null 2>&1 || true; wait "$PID" 2>/dev/null || true; log "已停止"; }
trap cleanup EXIT INT TERM

for i in $(seq 1 180); do
  if curl -s -m 2 -o /dev/null "http://127.0.0.1:$PORT/api/v1/public/health"; then
    log "服务就绪 (${i}s)"
    open "http://127.0.0.1:$PORT/console.html"
    break
  fi
  kill -0 "$PID" 2>/dev/null || { osascript -e 'display alert "齿语 AI 启动失败" message "请查看日志：~/Library/Application Support/ChiyuConsole/data/logs/launcher.log" as critical'; exit 1; }
  sleep 1
done

# 保持运行：从 Dock 右键退出（或 Cmd-Q）时触发 trap 停止 Java
wait "$PID"
LAUNCHER
chmod +x "$APP/Contents/MacOS/ChiyuConsole"

echo "== 4/5 签名（本机 ad-hoc）=="
codesign --force --deep --sign - "$APP" >/dev/null 2>&1 || echo "   跳过签名（不影响本机使用）"

echo "== 5/5 打包 dmg =="
mkdir -p "$DMG_ROOT" "$(dirname "$OUT")"
cp -R "$APP" "$DMG_ROOT/"
cat > "$DMG_ROOT/使用说明.txt" <<'TXT'
齿语 AI · 口腔门诊管理系统（单机版）

使用方式
  1. 把「齿语AI.app」拖到左侧「应用程序」文件夹
  2. 双击打开：首次会初始化数据库（约 1 分钟），之后约 20 秒
  3. 浏览器自动打开系统界面，直接登录 admin / Admin@123

数据位置
  ~/Library/Application Support/ChiyuConsole/data
  备份就是复制这个目录；换电脑把它拷过去即可继续用

停止服务
  Dock 上右键齿语AI图标 → 退出。或执行：pkill -f chiyu-admin.jar

局域网
  同一网段的手机/电脑访问 http://这台Mac的IP:<端口> 即可，端口见
  ~/Library/Application Support/ChiyuConsole/data/port.txt

首次打开被 Gatekeeper 拦截
  右键「齿语AI.app」→ 打开 → 仍要打开（本包为本地 ad-hoc 签名，未做公证）

常见问题
  启动失败先看 ~/Library/Application Support/ChiyuConsole/data/logs/launcher.log

技术支持
  手机 / 微信：19243092208（同号）
  微信号：chiyu_ai1

许可证 AGPL-3.0
TXT
ln -s /Applications "$DMG_ROOT/Applications"
hdiutil create -volname "齿语AI ${VERSION}" -srcfolder "$DMG_ROOT" -ov -format UDZO "$OUT" >/dev/null

echo
echo "== 完成 =="
ls -lh "$OUT"
echo
echo "Apple Silicon 与 Intel 需分别在对应机器（或 CI 的 macos-13 / macos-14）上各出一次包。"
echo "要对外分发请配置开发者证书并公证，否则用户首次打开会被 Gatekeeper 拦一次。"
