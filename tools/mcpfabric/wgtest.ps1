# mcpfabric 驱动脚本骨架（docs/实现计划.md §8.3）。
# 用法：
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T0              # T0 冒烟：桥可用 + 模组已加载
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -Role Server -Cmd "/wg version"
# 约定：Server 桥走 command.run（假控制台），Client 桥走 chat.send（真实玩家身份）。

[CmdletBinding()]
param(
    [string]$Root = "",
    [ValidateSet("Server", "Client")][string]$Role = "Server",
    [string]$Cmd,
    [switch]$T0
)

$ErrorActionPreference = "Stop"

if (-not $Root) {
    $scriptDir = $PSScriptRoot
    if (-not $scriptDir) { $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path }
    $Root = (Resolve-Path (Join-Path $scriptDir "..\..")).Path
}

$script:Bridges = @{}
$script:Failures = New-Object System.Collections.Generic.List[string]

function Get-BridgeConfigPath {
    param([string]$BridgeRole)
    $dir = if ($BridgeRole -eq "Server") { "run-server" } else { "run-client" }
    return Join-Path $Root "$dir/config/mcpfabric.config.json"
}

function Get-Bridge {
    param([string]$BridgeRole)
    if ($script:Bridges.ContainsKey($BridgeRole)) {
        return $script:Bridges[$BridgeRole]
    }
    $path = Get-BridgeConfigPath $BridgeRole
    if (-not (Test-Path $path)) {
        throw "Bridge config not found: $path (run tools/mcpfabric/prepare-env.ps1 first)"
    }
    $cfg = Get-Content -Raw -Encoding UTF8 $path | ConvertFrom-Json
    $bridge = [pscustomobject]@{
        Role   = $BridgeRole
        Url    = "http://{0}:{1}" -f $cfg.host, $cfg.port
        Token  = $cfg.token
        Config = $cfg
    }
    $script:Bridges[$BridgeRole] = $bridge
    return $bridge
}

function Init-Bridge {
    param([ValidateSet("Server", "Client")][string]$Role = "Server")
    $bridge = Get-Bridge $Role
    $health = Invoke-RestMethod -Uri "$($bridge.Url)/health" -TimeoutSec 5
    if (-not $health.ok) {
        throw "Bridge $Role at $($bridge.Url) is not healthy"
    }
    $status = Rpc -Method "info.status" -Role $Role
    [pscustomobject]@{ Bridge = $bridge; Health = $health; Status = $status }
}

function Rpc {
    param(
        [Parameter(Mandatory = $true)][string]$Method,
        [hashtable]$Params = @{},
        [ValidateSet("Server", "Client")][string]$Role = "Server"
    )
    $bridge = Get-Bridge $Role
    $headers = @{ Authorization = "Bearer $($bridge.Token)" }
    $body = @{ method = $Method; params = $Params } | ConvertTo-Json -Depth 8 -Compress
    Invoke-RestMethod -Method Post -Uri "$($bridge.Url)/rpc" -Headers $headers -ContentType "application/json" -Body $body -TimeoutSec 30
}

function WgCmd {
    param([Parameter(Mandatory = $true)][string]$Command)
    Rpc -Method "command.run" -Params @{ command = $Command } -Role "Server"
}

function WgMe {
    param([Parameter(Mandatory = $true)][string]$Command)
    if (-not $Command.StartsWith("/")) { $Command = "/$Command" }
    Rpc -Method "chat.send" -Params @{ message = $Command } -Role "Client"
}

function Assert {
    param([bool]$Condition, [string]$Message)
    if ($Condition) {
        Write-Host "PASS  $Message"
    } else {
        Write-Host "FAIL  $Message"
        $script:Failures.Add($Message)
    }
}

function Shot {
    param([string]$Name = "shot")
    # TODO(P5): 截图接口的参数与返回格式在 P5 的 GUI 用例里确认后补全。
    Rpc -Method "vision.screenshot" -Params @{} -Role "Client"
}

function Scene {
    param([string]$Focus = "")
    Rpc -Method "vision.describeScene" -Params @{ focus = $Focus } -Role "Client"
}

function Get-ServerLog {
    param([int]$Tail = 400)
    $path = Join-Path $Root "run-server/logs/latest.log"
    if (-not (Test-Path $path)) { return "" }
    return (Get-Content $path -Tail $Tail -Encoding UTF8 | Out-String)
}

function Invoke-T0 {
    Write-Host "== T0.1 bridge health =="
    $server = Init-Bridge -Role "Server"
    Assert ([bool]$server.Health.ok) "server bridge /health ok"

    Write-Host "== T0.2 mods loaded =="
    $capabilities = @($server.Status.result.capabilities)
    Assert ($capabilities -contains "command") "command capability present"
    $log = Get-ServerLog
    Assert ($log -match "worldguardfabric 1\.0\.0") "worldguardfabric loaded (server log)"
    Assert ($log -match "fastasyncworldedit 7\.4\.5") "fastasyncworldedit loaded (server log)"
    Assert ($log -match "WorldGuardFabric initialized") "WorldGuardFabric initialized (server log)"
    Assert ($log -match "Loaded \d+ translation keys for en_us") "en_us translation keys loaded (server log)"

    if ($script:Failures.Count -gt 0) {
        Write-Host ("T0 failed: {0} assertion(s)" -f $script:Failures.Count)
        exit 1
    }
    Write-Host "T0 passed."
}

if ($T0) {
    Invoke-T0
    exit 0
}

if ($Cmd) {
    if ($Role -eq "Server") {
        WgCmd -Command $Cmd | ConvertTo-Json -Depth 8
    } else {
        WgMe -Command $Cmd | ConvertTo-Json -Depth 8
    }
    exit 0
}

Write-Host "Nothing to do. Pass -T0 or -Cmd <command>."
