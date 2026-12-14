#!/bin/bash
# 齿语 AI 运营后台 · macOS 轻量启动器
# 双击运行：检查本机服务后打开默认浏览器。首次运行需在「终端」里执行一次
#   chmod +x "启动齿语AI.command"
# 若窗口提示无法打开，右键 → 打开。

HOST="http://localhost:8088"
URL="$HOST/console.html"

if curl -s -m 3 -o /dev/null "$HOST/api/v1/public/health"; then
  open "$URL"
else
  osascript -e 'display alert "没有连上本机服务" message "请先启动齿语 AI 服务（deploy 目录执行 install.sh）。\n如果服务在另一台电脑上，请直接访问 http://那台电脑的IP:8088" as warning'
  exit 1
fi
