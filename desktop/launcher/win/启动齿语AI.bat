@echo off
chcp 65001 >nul
title 齿语 AI 运营后台
setlocal

set "URL=http://localhost:8088/console.html"
set "HOST=http://localhost:8088"

echo.
echo   齿语 AI 运营后台
echo   ----------------------------------------
echo   正在检查本机服务 %HOST% ...
echo.

curl -s -m 3 -o nul "%HOST%/api/v1/public/health"
if errorlevel 1 (
  echo   [提示] 没有连上本机服务。
  echo.
  echo   请确认：
  echo     1. 齿语 AI 服务已启动（deploy 目录下执行 install.sh，或在 Docker 里看到 4 个容器）
  echo     2. 端口是 8088（可在 deploy\.env.private 里改）
  echo.
  echo   如果服务装在另一台电脑上，请直接访问 http://那台电脑的IP:8088
  echo.
  pause
  exit /b 1
)

echo   服务正常，正在打开浏览器...
start "" "%URL%"
timeout /t 2 >nul
