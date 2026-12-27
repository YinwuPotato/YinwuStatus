# YinwuStatus 构建：单次编译，Paper 1.20.1 / 1.21 / Canvas 26.4.1 通用。
# 用法：.\build.ps1            只出 jar
#       .\build.ps1 -Deploy   出 jar 后复制到各服的 plugins 目录（重启后生效）
param([switch]$Deploy)

$ErrorActionPreference = 'Stop'
$root = if ($env:YINWU_SERVER_ROOT) { $env:YINWU_SERVER_ROOT } else { Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'Yinwu_release' }
$api = Get-ChildItem -LiteralPath (Join-Path $root 'Game\libraries\io\papermc\paper\paper-api\1.20.1-R0.1-SNAPSHOT') -Filter '*.jar' -ErrorAction SilentlyContinue |
    Select-Object -First 1 -ExpandProperty FullName
if (-not $api) { throw "找不到 paper-api-1.20.1：$root" }

$javac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\javac.exe' } else { 'javac.exe' }
if (-not (Test-Path -LiteralPath $javac)) { $javac = (Get-Command javac.exe).Source }
$jarTool = Join-Path (Split-Path $javac) 'jar.exe'

$out = Join-Path $PSScriptRoot 'out'
Remove-Item -LiteralPath $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Path $out | Out-Null
$sources = Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src\main\java') -Recurse -Filter *.java | ForEach-Object FullName

& $javac -encoding UTF-8 --release 17 -proc:none -d $out -cp $api $sources
if ($LASTEXITCODE -ne 0) { throw 'javac 失败' }

$target = Join-Path $PSScriptRoot 'yinwu-status-1.0.2.jar'
& $jarTool --create --file $target -C $out . -C (Join-Path $PSScriptRoot 'src\main\resources') .
if ($LASTEXITCODE -ne 0) { throw 'jar 打包失败' }
Write-Host "[OK] $target"

if ($Deploy) {
    # 只复制到有 server.properties 的 Bukkit 服（Velocity 装不了这个 jar）。
    foreach ($server in Get-ChildItem -LiteralPath $root -Directory) {
        $plugins = Join-Path $server.FullName 'plugins'
        if ((Test-Path -LiteralPath $plugins) -and (Test-Path -LiteralPath (Join-Path $server.FullName 'server.properties'))) {
            # 新旧两个同名插件会让 Bukkit 报重名，先清掉旧版；服没停时删不掉，提示手动处理。
            Get-ChildItem -LiteralPath $plugins -Filter 'yinwu-status-*.jar' |
                Where-Object { $_.Name -ne (Split-Path -Leaf $target) } |
                ForEach-Object {
                    try { Remove-Item -LiteralPath $_.FullName -Force -ErrorAction Stop; Write-Host "     已删除旧版 $($_.Name)" }
                    catch { Write-Host "     [!] $($_.Name) 被占用，停服后手动删" }
                }
            Copy-Item -LiteralPath $target -Destination $plugins -Force
            Write-Host "     已复制到 $plugins"
        }
    }
    Write-Host '重启对应服务端后生效。'
}
