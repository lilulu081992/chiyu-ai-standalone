#!/usr/bin/env bash
# =============================================================================
# 构建 Android APK
# -----------------------------------------------------------------------------
# 前置：
#   1. Node 20+
#   2. JDK 21（Capacitor 6 要求 17+）
#   3. Android SDK：设置 ANDROID_HOME，并安装 platform-tools / platforms;android-34 / build-tools;34.0.0
#      最省事的方式是装 Android Studio，它会一起装好。
#
# 用法：
#   bash mobile/build-apk.sh              # 产出 debug apk，可直接装
#   bash mobile/build-apk.sh release      # 产出未签名 release apk（需自行签名）
# =============================================================================
set -euo pipefail

cd "$(dirname "$0")"
MODE="${1:-debug}"

if [ -z "${ANDROID_HOME:-}" ] && [ -z "${ANDROID_SDK_ROOT:-}" ]; then
  if [ -d "$HOME/Library/Android/sdk" ]; then
    export ANDROID_HOME="$HOME/Library/Android/sdk"
  elif [ -d "$HOME/Android/Sdk" ]; then
    export ANDROID_HOME="$HOME/Android/Sdk"
  else
    echo "✗ 未找到 Android SDK，请安装 Android Studio 或设置 ANDROID_HOME" >&2
    exit 1
  fi
fi
echo "ANDROID_HOME=$ANDROID_HOME"

echo "== 安装依赖 =="
npm install --no-audit --no-fund

if [ ! -d android ]; then
  echo "== 首次生成 Android 工程 =="
  npx cap add android
fi

echo "== 同步 Web 资源 =="
npx cap sync android

echo "== 构建 APK（$MODE）=="
cd android
if [ "$MODE" = "release" ]; then
  ./gradlew assembleRelease
  OUT="app/build/outputs/apk/release/app-release-unsigned.apk"
else
  ./gradlew assembleDebug
  OUT="app/build/outputs/apk/debug/app-debug.apk"
fi

cd ..
if [ -f "android/$OUT" ]; then
  mkdir -p ../release
  cp "android/$OUT" "../release/chiyu-mobile-${MODE}.apk"
  ls -lh "../release/chiyu-mobile-${MODE}.apk"
  echo
  echo "安装：adb install -r ../release/chiyu-mobile-${MODE}.apk"
  echo "分发：release 包需要 apksigner 签名后才能安装到非调试设备。"
else
  echo "✗ 未找到构建产物，请检查上面的 Gradle 日志" >&2
  exit 1
fi
