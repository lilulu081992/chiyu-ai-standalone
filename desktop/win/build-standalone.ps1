<#
  构建 Windows 单机版（便携目录 + zip）

  产物 = 三样东西拼在一起：
    1. ChiyuConsole.exe   .NET + WebView2 原生窗口，负责起服务、等就绪、嵌网页
    2. runtime\           jlink 裁出来的精简 Java 运行时（不需要用户装 JDK）
    3. app\chiyu-admin.jar 后端，standalone profile 连 H2 文件库

  用法：
    powershell -ExecutionPolicy Bypass -File desktop\win\build-standalone.ps1
    powershell ... -File ... -SkipMaven      # 复用已有的 jar
    powershell ... -File ... -SkipJlink      # 复用已有的 runtime

  前提：JDK 21+（JAVA_HOME 或 PATH 里有 java）、Maven、Windows 自带的 .NET Framework csc。
#>
param(
    [string]$Version = "1.0.0",
    [switch]$SkipMaven,
    [switch]$SkipJlink,
    [string]$WebView2Version = "1.0.2903.40"
)

$ErrorActionPreference = 'Stop'

$Root    = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$Backend = Join-Path $Root 'backend'
$OutDir  = Join-Path $Root "build\win\ChiyuConsole-$Version"
$ZipPath = Join-Path $Root "release\ChiyuConsole-Standalone-$Version-win-x64.zip"
$Cache   = Join-Path $Root 'build\cache'

function Step($msg) { Write-Host "== $msg" -ForegroundColor Cyan }

# ---------------------------------------------------------------- 1. 后端 jar
Step "1/6 编译后端"
if ($SkipMaven) {
    Write-Host "   跳过（-SkipMaven）"
} else {
    Push-Location $Backend
    try { & mvn -q -pl chiyu-admin -am package -DskipTests; if ($LASTEXITCODE -ne 0) { throw "mvn 失败" } }
    finally { Pop-Location }
}
$Jar = Get-ChildItem (Join-Path $Backend 'chiyu-admin\target') -Filter 'chiyu-admin-*.jar' |
       Where-Object { $_.Name -notmatch 'original' } | Select-Object -First 1
if (-not $Jar) { throw "没找到 chiyu-admin jar，请先执行 mvn package" }
Write-Host "   $($Jar.Name)  $([math]::Round($Jar.Length/1MB,1))MB"

# ---------------------------------------------------------------- 2. 精简 JRE
Step "2/6 生成精简运行时（jlink）"
$Runtime = Join-Path $OutDir 'runtime'
if ($SkipJlink -and (Test-Path (Join-Path $Runtime 'bin\java.exe'))) {
    Write-Host "   跳过（-SkipJlink）"
} else {
    $javaExe = (Get-Command java.exe -ErrorAction SilentlyContinue).Source
    if (-not $javaExe) { throw "PATH 里没有 java，请设置 JAVA_HOME 或安装 JDK 21+" }
    $jlink = Join-Path (Split-Path $javaExe) 'jlink.exe'
    if (-not (Test-Path $jlink)) { throw "没找到 jlink：$jlink（需要 JDK 而不是 JRE）" }

    # jlink 要求输出目录不存在，自己会建
    if (Test-Path $Runtime) { Remove-Item -LiteralPath $Runtime -Recurse -Force }

    $modules = 'java.base,java.logging,java.sql,java.naming,java.desktop,java.management,java.security.jgss,java.instrument,java.xml,jdk.unsupported,java.net.http,jdk.crypto.ec,jdk.zipfs,jdk.charsets,java.transaction.xa,jdk.management'
    & $jlink --add-modules $modules --compress=zip-6 --strip-debug --no-header-files --no-man-pages --output $Runtime
    if ($LASTEXITCODE -ne 0) { throw "jlink 失败" }
    $mb = [math]::Round(((Get-ChildItem $Runtime -Recurse -File | Measure-Object Length -Sum).Sum / 1MB), 1)
    Write-Host "   runtime  $mb`MB"
}

# ---------------------------------------------------------------- 3. WebView2 SDK
Step "3/6 准备 WebView2 SDK"
$Wv2Dir = Join-Path $Cache "webview2-$WebView2Version"
$coreDll = Join-Path $Wv2Dir 'lib\net462\Microsoft.Web.WebView2.Core.dll'
if (-not (Test-Path $coreDll)) {
    New-Item -ItemType Directory -Path $Cache -Force | Out-Null
    $nupkg = Join-Path $Cache "webview2-$WebView2Version.zip"
    Write-Host "   下载 Microsoft.Web.WebView2 $WebView2Version（约 8MB）"
    Invoke-WebRequest -Uri "https://www.nuget.org/api/v2/package/Microsoft.Web.WebView2/$WebView2Version" -OutFile $nupkg
    Expand-Archive -LiteralPath $nupkg -DestinationPath $Wv2Dir -Force
}
Write-Host "   $Wv2Dir"

# ---------------------------------------------------------------- 4. 编译外壳
Step "4/6 编译 ChiyuConsole.exe"
New-Item -ItemType Directory -Path $OutDir -Force | Out-Null
$csc = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
if (-not (Test-Path $csc)) { throw "没找到 .NET Framework 编译器：$csc" }

$exe = Join-Path $OutDir 'ChiyuConsole.exe'
# 图标源文件放在 desktop\win\icon.ico（受版本管理），build\ 下的产物不入库
$icon = Join-Path $PSScriptRoot 'icon.ico'
if (-not (Test-Path $icon)) { $icon = Join-Path $PSScriptRoot 'build\icon.ico' }
$cscArgs = @(
    '/nologo', '/target:winexe', '/platform:x64', '/optimize+', '/codepage:65001',
    "/out:$exe",
    '/r:System.dll', '/r:System.Core.dll', '/r:System.Drawing.dll', '/r:System.Windows.Forms.dll',
    "/r:$(Join-Path $Wv2Dir 'lib\net462\Microsoft.Web.WebView2.Core.dll')",
    "/r:$(Join-Path $Wv2Dir 'lib\net462\Microsoft.Web.WebView2.WinForms.dll')",
    (Join-Path $PSScriptRoot 'Program.cs')
)
if (Test-Path $icon) { $cscArgs = @("/win32icon:$icon") + $cscArgs }
& $csc @cscArgs
if ($LASTEXITCODE -ne 0) { throw "csc 编译失败" }
Write-Host "   ChiyuConsole.exe  $([math]::Round((Get-Item $exe).Length/1KB,1))KB"

# ---------------------------------------------------------------- 5. 组装
Step "5/6 组装便携目录"
Copy-Item (Join-Path $Wv2Dir 'lib\net462\Microsoft.Web.WebView2.Core.dll') $OutDir -Force
Copy-Item (Join-Path $Wv2Dir 'lib\net462\Microsoft.Web.WebView2.WinForms.dll') $OutDir -Force
Copy-Item (Join-Path $Wv2Dir 'runtimes\win-x64\native\WebView2Loader.dll') $OutDir -Force
New-Item -ItemType Directory -Path (Join-Path $OutDir 'app') -Force | Out-Null
Copy-Item $Jar.FullName (Join-Path $OutDir 'app\chiyu-admin.jar') -Force

$readme = @"
齿语 AI · 口腔门诊管理系统（Windows 单机版 v$Version）

一、怎么用
  1. 解压到任意目录（不要放在 C:\Program Files 下，那里没有写权限）
  2. 双击 ChiyuConsole.exe
  3. 首次启动会建库并灌入演示数据，约 1 分钟；之后每次约 20 秒
  4. 窗口打开后直接用 admin / Admin@123 登录

  不需要装 Java、不需要装 MySQL、不需要联网，也没有任何服务器地址要填。
  程序自带运行时和数据库，整套系统就在这一台电脑上跑。

二、数据在哪
  %LOCALAPPDATA%\ChiyuConsole\data
    db\chiyu.mv.db     全部业务数据
    uploads\           影像与附件
    logs\              启动与服务日志
  备份 = 复制整个 data 目录；换电脑时把它拷过去即可继续用。

三、关闭
  直接关窗口，Java 进程会一起退出，不留后台服务。
  菜单「服务 → 重启服务」可原地重启后端。

四、局域网多机使用（前台电脑 + 医生电脑）
  1. 主机这台保持窗口开着
  2. 其他电脑浏览器访问 http://主机的IP:18088
  3. Windows 防火墙首次会弹询问，选「允许专用网络」

五、环境要求
  Windows 10 1809 及以上 / Windows 11，64 位
  需要 WebView2 运行时：Win11 自带；Win10 一般随 Edge 已装。
  若提示缺少 WebView2，装一次微软官方运行时即可（约 2MB）。

六、常见问题
  · 窗口空白/打不开：看 logs\launcher.log
  · 端口被占：程序会自动往后找空闲端口，实际端口见 logs\launcher.log
  · 想彻底重置：删掉 data 目录，下次启动会重新建库

七、技术支持
  手机 / 微信：19243092208（同号）
  微信号：chiyu_ai1
  加微信请说明来意（如「齿语 AI 部署」）

许可证 AGPL-3.0
"@
Set-Content -LiteralPath (Join-Path $OutDir '使用说明.txt') -Value $readme -Encoding UTF8

# ---------------------------------------------------------------- 6. 打包
Step "6/6 打 zip"
New-Item -ItemType Directory -Path (Split-Path $ZipPath) -Force | Out-Null
if (Test-Path $ZipPath) { Remove-Item -LiteralPath $ZipPath -Force }
# 刚复制完的文件可能被杀毒软件短暂占用，压缩失败就等一下重试
for ($i = 1; $i -le 3; $i++) {
    try {
        Compress-Archive -Path (Join-Path $OutDir '*') -DestinationPath $ZipPath -CompressionLevel Optimal
        break
    } catch {
        if ($i -eq 3) { throw }
        Write-Host "   文件被占用，2 秒后重试（第 $i 次）"
        Start-Sleep -Seconds 2
    }
}

$size = [math]::Round((Get-Item $ZipPath).Length / 1MB, 1)
$files = (Get-ChildItem $OutDir -Recurse -File).Count
Write-Host ""
Write-Host "完成：$ZipPath" -ForegroundColor Green
Write-Host "       $size`MB / $files 个文件"
Write-Host "       目录版：$OutDir"
