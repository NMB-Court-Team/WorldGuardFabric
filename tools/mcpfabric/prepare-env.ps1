# 准备 mcpfabric 测试环境（docs/实现计划.md §8.2）。
# 用法：powershell -NoProfile -File tools/mcpfabric/prepare-env.ps1 [-Root <项目根目录>] [-ServerPort 25599] [-ClientPort 25601]
# 已存在的文件不会被覆盖；token 只在本地 run-* 目录生成，不进入版本库。

[CmdletBinding()]
param(
    [string]$Root = "",
    [int]$ServerPort = 25599,
    [int]$ClientPort = 25601
)

$ErrorActionPreference = "Stop"

if (-not $Root) {
    $scriptDir = $PSScriptRoot
    if (-not $scriptDir) { $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path }
    $Root = (Resolve-Path (Join-Path $scriptDir "..\..")).Path
}

function Write-TextNoBom {
    param([string]$Path, [string]$Content)
    $dir = Split-Path -Parent $Path
    if ($dir -and -not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    [System.IO.File]::WriteAllText($Path, $Content, (New-Object System.Text.UTF8Encoding($false)))
}

function Write-IfMissing {
    param([string]$Path, [string]$Content)
    if (Test-Path $Path) {
        Write-Host "keep  $Path"
        return
    }
    Write-TextNoBom -Path $Path -Content $Content
    Write-Host "write $Path"
}

function New-Token {
    $bytes = New-Object byte[] 16
    $rng = New-Object System.Security.Cryptography.RNGCryptoServiceProvider
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    ($bytes | ForEach-Object { $_.ToString("x2") }) -join ""
}

function Write-BridgeConfig {
    param([string]$Path, [int]$Port, [bool]$UiControl)
    if (Test-Path $Path) {
        Write-Host "keep  $Path"
        return
    }
    $config = [ordered]@{
        host                = "127.0.0.1"
        port                = $Port
        token               = (New-Token)
        requireAuth         = $true
        callTimeoutMs       = 15000
        enableWorldWrite    = $true
        enableCommands      = $true
        enablePlayerControl = $true
        enableVision        = $true
        enableUiControl     = $UiControl
    }
    $dir = Split-Path -Parent $Path
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    Write-TextNoBom -Path $Path -Content ($config | ConvertTo-Json -Depth 4)
    Write-Host "write $Path"
}

$serverDir = Join-Path $Root "run-server"
$clientDir = Join-Path $Root "run-client"

Write-IfMissing (Join-Path $serverDir "eula.txt") "eula=true`n"
Write-IfMissing (Join-Path $serverDir "server.properties") @"
online-mode=false
spawn-protection=0
op-permission-level=2
level-seed=wgfabric
difficulty=normal
view-distance=6
simulation-distance=6
max-players=4
enable-command-block=false
motd=WorldGuardFabric dev server
"@
Write-IfMissing (Join-Path $clientDir "options.txt") @"
lang:en_us
pauseOnLostFocus:false
guiScale:3
renderDistance:8
onboardAccessibility:false
"@

Write-BridgeConfig (Join-Path $serverDir "config/mcpfabric.config.json") $ServerPort $false
Write-BridgeConfig (Join-Path $clientDir "config/mcpfabric.config.json") $ClientPort $true

foreach ($dir in @((Join-Path $Root "run-client/mods"), (Join-Path $Root "run-server/mods"))) {
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    Write-Host "mods  $dir"
}

Write-Host "Environment prepared. Start the server with: .\gradlew.bat runServer"
