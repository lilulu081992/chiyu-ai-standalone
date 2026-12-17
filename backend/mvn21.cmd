@echo off
REM ===== Run Maven with JDK 21 (Windows) =====
REM The default JDK on this machine is 1.8, so running "mvn" directly fails on
REM records / switch expressions and on the enforcer rule in the parent POM.
REM This script only sets JAVA_HOME for the current window; other projects are
REM not affected. Project baseline is JDK 21 (same as the Docker image).
REM
REM Usage:
REM   mvn21.cmd clean test
REM   mvn21.cmd spring-boot:run -Dspring-boot.run.profiles=local
REM
REM NOTE: keep this file ASCII-only. cmd.exe reads .cmd files in the OEM code
REM page, and UTF-8 Chinese comments can be mis-parsed as commands.
REM
REM Override the location with:  set CHIYU_JDK21=C:/path/to/jdk-21

setlocal

if defined CHIYU_JDK21 (
    set "JAVA_HOME=%CHIYU_JDK21%"
) else if exist "%USERPROFILE%\.jdks\jdk-21\bin\javac.exe" (
    set "JAVA_HOME=%USERPROFILE%\.jdks\jdk-21"
) else (
    echo [ERROR] JDK 21 not found.
    echo Install it, then set CHIYU_JDK21 to the JDK 21 directory, for example:
    echo   set CHIYU_JDK21=C:/Users/idmin/.jdks/jdk-21
    exit /b 1
)

set "PATH=%JAVA_HOME%\bin;%PATH%"

echo [chiyu] JAVA_HOME=%JAVA_HOME%
"%JAVA_HOME%\bin\java.exe" -version

call mvn %*
exit /b %ERRORLEVEL%
