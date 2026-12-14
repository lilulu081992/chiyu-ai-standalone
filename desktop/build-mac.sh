#!/usr/bin/env bash
# =============================================================================
# 在 macOS 上构建桌面安装包（dmg + zip，x64 与 arm64）
# -----------------------------------------------------------------------------
# 为什么必须在 macOS 上跑：dmg 需要 hdiutil，签名需要 codesign，
# electron-builder 明确不支持在其他系统上产出 dmg。Windows/Linux 上执行会直接报错。
#
# 前置：Node 20+、Xcode Command Line Tools（xcode-select --install）
# 用法：
#   bash desktop/build-mac.sh            # 未签名，本机可用（首次打开需右键→打开）
#   CSC_LINK=xxx.p12 CSC_KEY_PASSWORD=xx bash desktop/build-mac.sh   # 带签名
# =============================================================================
set -euo pipefail

cd "$(dirname "$0")"

if [ "$(uname -s)" != "Darwin" ]; then
  echo "✗ 当前系统不是 macOS，dmg 只能在 macOS 上构建。" >&2
  echo "  Windows 上请执行：npm run dist:win" >&2
  exit 1
fi

echo "== 安装依赖 =="
npm ci --no-audit --no-fund

echo "== 构建 dmg / zip =="
npm run dist:mac

echo
echo "== 产物 =="
ls -lh release/*.dmg release/*.zip 2>/dev/null || ls -lh release/
echo
echo "未签名的包首次打开会被 Gatekeeper 拦截：右键 → 打开 → 仍要打开。"
echo "若要分发给别人，请配置 CSC_LINK / CSC_KEY_PASSWORD 与 appleId 公证。"
