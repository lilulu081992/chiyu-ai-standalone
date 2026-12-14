@echo off
REM ===== 用 JDK 17 运行 Maven（Windows）=====
REM 本机系统默认 JDK 是 1.8，直接跑 mvn 会因为 record / switch 表达式等语法报错。
REM 这个脚本只在当前窗口临时指定 JDK 17，不影响系统其他项目。
REM
REM 用法：
REM   mvn17.cmd clean test
REM   mvn17.cmd spring-boot:run -Dspring-boot.run.profiles=local

setlocal

if defined CHIYU_JDK17 (
    set "JAVA_HOME=%CHIYU_JDK17%"
) else if exist "%USERPROFILE%\.jdks\jdk-17.0.2\bin\javac.exe" (
    set "JAVA_HOME=%USERPROFILE%\.jdks\jdk-17.0.2"
) else (
    echo [ERROR] 没找到 JDK 17。
    echo 请安装后设置环境变量 CHIYU_JDK17 指向 JDK 17 目录，例如：
    echo   set CHIYU_JDK17=C:\path\to\jdk-17
    exit /b 1
)

set "PATH=%JAVA_HOME%\bin;%PATH%"

echo [chiyu] JAVA_HOME=%JAVA_HOME%
"%JAVA_HOME%\bin\java.exe" -version

call mvn %*
exit /b %ERRORLEVEL%
