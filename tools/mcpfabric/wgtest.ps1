# mcpfabric 驱动脚本（docs/实现计划.md §8.3）。
# 用法：
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T0              # T0 冒烟：桥可用 + 模组已加载
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T1              # T1 命令与补全
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T2              # T2 区域生命周期与文件同构
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T1x             # T1 补充用例（别名/词法/配置默认值）
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T2x             # T2 补充用例（redefine/select/teleport/成员/分页/父子/save-load）
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T3              # T3 保护矩阵（build/权限节点/伤害/箱子/爆炸/活塞/FAWE 守卫）
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -Role Server -Cmd "/wg version"
# 约定：Server 桥走 command.run（假控制台），Client 桥走 chat.send（真实玩家身份）。
# 前置：服务端与客户端都已在运行，客户端玩家已 op 到权限等级 2。

[CmdletBinding()]
param(
    [string]$Root = "",
    [ValidateSet("Server", "Client")][string]$Role = "Server",
    [string]$Cmd,
    [switch]$T0,
    [switch]$T1,
    [switch]$T2,
    [switch]$T1x,
    [switch]$T2x,
    [switch]$T3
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

function Get-Chat {
    param([int]$Limit = 30)
    $response = Rpc -Method "chat.getRecent" -Params @{ limit = $Limit } -Role "Client"
    return @($response.result.messages)
}

function Test-PlayerOnline {
    $players = (Rpc -Method "players.list" -Params @{} -Role "Server").result.players
    return (@($players | Where-Object { $_.name -eq "DevPlayer" }).Count -gt 0)
}

function Require-PlayerOnline {
    param([string]$Label)
    if (Test-PlayerOnline) { return $true }
    Write-Host "FAIL  $Label 需要 DevPlayer 在线，但客户端未连接"
    $script:Failures.Add("$Label 需要 DevPlayer 在线")
    return $false
}


function Wait-Chat {
    param([string]$Pattern, [int]$TimeoutSec = 5, [int]$TailCount = 30)
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    do {
        $messages = Get-Chat -Limit 30
        $recent = @($messages) | Select-Object -Last $TailCount
        $joined = ($recent | ForEach-Object { $_.data.text }) -join "`n"
        if ($joined -match $Pattern) { return $true }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    return $false
}

function Me-Command {
    param([Parameter(Mandatory = $true)][string]$Command)
    WgMe -Command $Command | Out-Null
}

function New-ChatMarker {
    return "wgf-marker-" + [guid]::NewGuid().ToString("N").Substring(0, 8)
}

function Send-ChatMarker {
    param([Parameter(Mandatory = $true)][string]$Marker)
    WgCmd -Command "say $Marker" | Out-Null
    Start-Sleep -Milliseconds 400
}

function Wait-ChatAfterMarker {
    param(
        [Parameter(Mandatory = $true)][string]$Marker,
        [Parameter(Mandatory = $true)][string]$Pattern,
        [int]$TimeoutSec = 6
    )
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    do {
        $messages = @(Get-Chat -Limit 40)
        $markerIndex = -1
        for ($i = 0; $i -lt $messages.Count; $i++) {
            if ($messages[$i].data.text -match [regex]::Escape($Marker)) { $markerIndex = $i }
        }
        if ($markerIndex -ge 0) {
            for ($j = $markerIndex + 1; $j -lt $messages.Count; $j++) {
                if ($messages[$j].data.text -match $Pattern) { return $true }
            }
        }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    return $false
}

function Suggest {
    param([Parameter(Mandatory = $true)][string]$Line)
    $response = WgCmd -Command "/wgdebug suggest $Line"
    # 汇成单个字符串，方便用 -match 做布尔断言。
    $joined = (@($response.result.output) -join "`n")
    return $joined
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

function Invoke-T1 {
    if (-not (Require-PlayerOnline "T1")) { return }
    Write-Host "== T1.1 /wg version =="
    Me-Command "/wg version"
    Assert (Wait-Chat -Pattern "WorldGuard") "T1.1 /wg version prints the version banner"

    Write-Host "== T1.2 missing sub-command =="
    Me-Command "/rg"
    Assert (Wait-Chat -Pattern "Sub-command required") "T1.2 /rg reports a missing sub-command"

    Write-Host "== T1.3 sub-command completion =="
    $subcommands = Suggest "rg |"
    Assert ($subcommands -match "CAND \d+ \d+ define ") "T1.3 rg completion offers define"
    Assert ($subcommands -match "CAND \d+ \d+ claim ") "T1.3 rg completion offers claim"
    Assert ($subcommands -match "CAND \d+ \d+ addmember ") "T1.3 rg completion offers addmember"

    Write-Host "== T1.4 prefix filtering =="
    $prefix = Suggest "rg mig|"
    Assert ($prefix -match "migratedb") "T1.4 prefix completion matches migratedb"
    Assert (-not ($prefix -match "CAND \d+ \d+ define ")) "T1.4 prefix completion excludes define"

    Write-Host "== T1.5 flag value completion =="
    $flagValues = Suggest "rg flag __global__ pvp |"
    Assert ($flagValues -match "CAND \d+ \d+ allow ") "T1.5 state flag completion offers allow"
    Assert ($flagValues -match "CAND \d+ \d+ deny ") "T1.5 state flag completion offers deny"
    Assert ($flagValues -match "CAND \d+ \d+ none ") "T1.5 state flag completion offers none"

    Write-Host "== T1.6 flag name completion =="
    $flagNames = Suggest "rg flag __global__ -|"
    Assert ($flagNames -match "-w") "T1.6 flag completion offers -w"

    Write-Host "== T1.7 usage error =="
    Me-Command "/rg define"
    Assert (Wait-Chat -Pattern "Usage:|usage:|/[Rr]g ") "T1.7 /rg define without arguments prints usage"

    Write-Host "== T1.8 flag value round-trip =="
    Me-Command "/rg flag __global__ pvp allow"
    Assert (Wait-Chat -Pattern "Region flag pvp set on '__global__' to 'ALLOW'" -TailCount 6) "T1.8 pvp accepts allow"
    Me-Command "/rg info __global__"
    Assert (Wait-Chat -Pattern "pvp: ALLOW" -TailCount 8) "T1.8 /rg info reports the new flag value"
    Me-Command "/rg flag __global__ pvp"
    Assert (Wait-Chat -Pattern "Region flag pvp removed from '__global__'" -TailCount 6) "T1.8 省略值清除 flag"
    Me-Command "/rg info __global__"
    Assert (Wait-Chat -Pattern "Flags: \(none\)" -TailCount 8) "T1.8 清除后 info 不再列出 flag"

    Write-Host "== T1.9 permission fallback =="
    if (-not (Require-PlayerOnline "T1.9")) { return }
    Set-Corner -Number 1 -X 300 -Z 300
    Set-Corner -Number 2 -X 302 -Z 302
    # 非 OP 玩家受服务端命令限流约束（每条命令计数 +20、每 tick -1，默认阈值 200；OP 只是跳过踢人判定，计数照旧），超限会被踢；先静默让计数衰减。
    Write-Host "       等待 12 秒让命令限流计数衰减"
    Start-Sleep -Seconds 12
    WgCmd -Command "deop DevPlayer" | Out-Null
    Start-Sleep -Milliseconds 500
    Me-Command "/rg define permdenytest"
    Assert (Wait-Chat -Pattern "You do not have permission" -TailCount 6) "T1.9 non-operator is denied"
    WgCmd -Command "op DevPlayer" | Out-Null
    Start-Sleep -Milliseconds 500
    Me-Command "/rg define permallowtest"
    Assert (Wait-Chat -Pattern "A new region has been made named 'permallowtest'" -TailCount 6) "T1.9 operator is allowed"
    Me-Command "/rg remove permallowtest"
    Assert (Wait-Chat -Pattern "Successfully removed" -TailCount 6) "T1.9 cleanup removes the test region"
}

function Get-RegionsFile {
    param([string]$World = "world")
    return Join-Path $Root "run-server/config/worldguard/worlds/$World/regions.yml"
}

function Invoke-T2 {
    if (-not (Require-PlayerOnline "T2")) { return }
    Write-Host "== T2.1 create a region from a WorldEdit selection =="
    New-RegionFromSelection -MinX 100 -MinZ 100 -MaxX 110 -MaxZ 110 -Id "wgt2"
    Assert (Wait-Chat -Pattern "A new region has been made named 'wgt2'" -TailCount 6) "T2.1 /rg define creates the region"

    Write-Host "== T2.2 region info =="
    Me-Command "/rg info wgt2"
    Assert (Wait-Chat -Pattern "Region: wgt2") "T2.2 /rg info reports the region"
    Assert (Wait-Chat -Pattern "Bounds: \(100, 64, 100\)") "T2.2 /rg info reports the bounds"

    Write-Host "== T2.3 flags and priority =="
    Me-Command "/rg flag wgt2 pvp deny"
    Assert (Wait-Chat -Pattern "Region flag pvp set on 'wgt2' to 'DENY'") "T2.3 flag pvp denied on the region"
    Me-Command "/rg setpriority wgt2 3"
    Assert (Wait-Chat -Pattern "Priority of 'wgt2' set to 3") "T2.3 priority updated"
    Me-Command "/rg addowner wgt2 DevPlayer"
    Assert (Wait-Chat -Pattern "updated with new owners") "T2.3 owner added"

    Write-Host "== T2.4 persistence =="
    Me-Command "/rg save"
    Assert (Wait-Chat -Pattern "Saving region data") "T2.4 /rg save reports saving"
    Start-Sleep -Milliseconds 800
    $regionsFile = Get-RegionsFile
    Assert (Test-Path $regionsFile) "T2.4 regions.yml exists"
    $yaml = Get-Content -Raw -Encoding UTF8 $regionsFile
    Assert ($yaml -match "(?m)^\s+wgt2:") "T2.4 regions.yml contains wgt2"
    Assert ($yaml -match "flags: \{pvp: deny\}") "T2.4 regions.yml stores the pvp flag"
    Assert ($yaml -match "(?m)^\s+priority: 3$") "T2.4 regions.yml stores the priority"
    Assert ($yaml -match "unique-ids: \[[0-9a-f-]+\]") "T2.4 regions.yml stores the owner UUID"

    Write-Host "== T2.5 reload and remove =="
    Me-Command "/rg remove wgt2"
    Assert (Wait-Chat -Pattern "Successfully removed wgt2") "T2.5 /rg remove deletes the region"
    Me-Command "/rg save"
    Start-Sleep -Milliseconds 800
    $yamlAfter = Get-Content -Raw -Encoding UTF8 $regionsFile
    Assert (-not ($yamlAfter -match "(?m)^\s+wgt2:")) "T2.5 regions.yml no longer contains wgt2"
}

function Invoke-T1x {
    if (-not (Require-PlayerOnline "T1x")) { return }
    Write-Host "== T1x.1 根命令别名 =="
    Me-Command "/region info __global__"
    Assert (Wait-Chat -Pattern "Region: __global__" -TailCount 6) "T1x.1 /region 别名可用"
    Me-Command "/regions info __global__"
    Assert (Wait-Chat -Pattern "Region: __global__" -TailCount 6) "T1x.1 /regions 别名可用"

    Write-Host "== T1x.2 调试命令占位 =="
    Me-Command "/wg debug testbreak DevPlayer"
    Assert (Wait-Chat -Pattern "Debug event commands are not available on the Fabric platform yet\." -TailCount 6) "T1x.2 /wg debug testbreak 报告 P4 占位"

    Write-Host "== T1x.3 值含空格 =="
    Me-Command "/rg flag __global__ greeting hello world"
    Assert (Wait-Chat -Pattern "to 'hello world'\." -TailCount 6) "T1x.3 greeting 接受含空格的值"
    Me-Command "/rg info __global__"
    Assert (Wait-Chat -Pattern "greeting: hello world" -TailCount 8) "T1x.3 /rg info 回显含空格的值"
    Me-Command "/rg flag __global__ greeting"
    Assert (Wait-Chat -Pattern "removed from '__global__'" -TailCount 6) "T1x.3 省略值清除 greeting"

    Write-Host "== T1x.4 -- 终止 flag 解析 =="
    Me-Command "/rg flag __global__ greeting -- hello"
    Assert (Wait-Chat -Pattern "to '-- hello'\." -TailCount 6) "T1x.4 -- 之后的值保留原文（含 -- 本身）"
    Me-Command "/rg flag __global__ greeting"
    Assert (Wait-Chat -Pattern "removed from '__global__'" -TailCount 6) "T1x.4 清理 greeting"

    Write-Host "== T1x.5 -g 人群 flag =="
    Me-Command "/rg flag __global__ build -g members deny"
    Assert (Wait-Chat -Pattern "build set on '__global__' to 'DENY'" -TailCount 6) "T1x.5 -g members 生效"
    Me-Command "/rg info __global__"
    Assert (Wait-Chat -Pattern "build -g MEMBERS: DENY" -TailCount 8) "T1x.5 /rg info 回显 build 与人群"
    Me-Command "/rg flag __global__ build"
    Assert (Wait-Chat -Pattern "removed from '__global__'" -TailCount 6) "T1x.5 清理 build"

    Write-Host "== T1x.6 未闭合引号的词法边界 =="
    $quoted = Suggest 'rg info "__global__|'
    Assert ($quoted -match "awaiting=REGION_OR_GLOBAL") "T1x.6 未闭合引号仍识别为区域参数"
    Assert ($quoted -match "__global__") "T1x.6 未闭合引号内给出区域候选"
    $broken = WgCmd -Command 'rg info "__global__'
    $brokenOutput = (@($broken.result.output) -join "`n")
    Assert ([bool]$broken.result.success -and ($brokenOutput -match "Please specify the world")) "T1x.6 未闭合引号按单 token 解析（控制台缺 -w 时报错）"
    Me-Command "/wg version"
    Assert (Wait-Chat -Pattern "WorldGuard" -TailCount 6) "T1x.6 之后服务仍正常响应"

    Write-Host "== T1x.7 配置文件键与默认值 =="
    $configDir = Join-Path $Root "run-server/config/worldguard"
    $configText = Get-Content -Raw -Encoding UTF8 (Join-Path $configDir "config.yml")
    Assert ($configText -match "max-claim-volume: 30000") "T1x.7 主配置含 max-claim-volume 默认 30000"
    Assert ($configText -match "wand: minecraft:leather") "T1x.7 主配置含区域棒默认 minecraft:leather"
    Assert ($configText -match "(?m)^build-permission-nodes:") "T1x.7 主配置含 build-permission-nodes 段"
    Assert ($configText -match "dsn: jdbc:postgresql://localhost/minecraft") "T1x.7 黑名单数据库默认 DSN 为 PostgreSQL"
    $worldConfig = Get-Content -Raw -Encoding UTF8 (Join-Path $configDir "worlds/world/config.yml")
    Assert ($worldConfig -match "titles-always-use-default-times: true") "T1x.7 世界配置含 titles-always-use-default-times"
    Assert (Test-Path (Join-Path $configDir "worlds/world_nether/config.yml")) "T1x.7 下界维度有独立配置"
    Assert (Test-Path (Join-Path $configDir "worlds/world_the_end/config.yml")) "T1x.7 末地维度有独立配置"
}

function Move-Player {
    param([int]$X, [int]$Y = 64, [int]$Z, [int]$TimeoutSec = 6)
    WgCmd -Command "tp DevPlayer $X $Y $Z" | Out-Null
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    do {
        $players = (Rpc -Method "players.list" -Params @{} -Role "Server").result.players
        $me = @($players) | Where-Object { $_.name -eq "DevPlayer" } | Select-Object -First 1
        if ($me -and ([math]::Abs([double]$me.x - $X) -lt 1.0) -and ([math]::Abs([double]$me.z - $Z) -lt 1.0)) {
            return $true
        }
        Start-Sleep -Milliseconds 200
    } while ((Get-Date) -lt $deadline)
    return $false
}

function Set-Corner {
    param([ValidateSet(1, 2)][int]$Number, [int]$X, [int]$Z)
    if (-not (Move-Player -X $X -Z $Z)) {
        Write-Host "        warning: player did not reach $X,$Z in time"
    }
    Me-Command "//pos$Number"
    # 等 WorldEdit 确认选区坐标，避免后续命令用上旧选区。
    [void](Wait-Chat -Pattern "\($X, \d+, $Z\)" -TailCount 4 -TimeoutSec 4)
}

function New-RegionFromSelection {
    param(
        [int]$MinX, [int]$MinZ, [int]$MaxX, [int]$MaxZ,
        [string]$Id
    )
    Set-Corner -Number 1 -X $MinX -Z $MinZ
    Set-Corner -Number 2 -X $MaxX -Z $MaxZ
    Me-Command "/rg define $Id"
}

function Invoke-T2x {
    if (-not (Require-PlayerOnline "T2x")) { return }
    Write-Host "== T2x.1 redefine 形状复制 =="
    New-RegionFromSelection -MinX 200 -MinZ 200 -MaxX 210 -MaxZ 210 -Id "wgtx"
    Assert (Wait-Chat -Pattern "A new region has been made named 'wgtx'" -TailCount 6) "T2x.1 建立 wgtx"
    Set-Corner -Number 1 -X 200 -Z 200
    Set-Corner -Number 2 -X 220 -Z 220
    Me-Command "/rg redefine wgtx"
    Assert (Wait-Chat -Pattern "has been updated with a new area" -TailCount 6) "T2x.1 redefine 更新区域"
    Me-Command "/rg info wgtx"
    Assert (Wait-Chat -Pattern "Bounds: \(200, 64, 200\) -> \(220, 64, 220\)" -TailCount 8) "T2x.1 边界变为 200..220"

    Write-Host "== T2x.2 select 恢复选区 =="
    Me-Command "/rg select wgtx"
    Assert (Wait-Chat -Pattern "Region selected as cuboid" -TailCount 6) "T2x.2 /rg select 恢复选区"

    Write-Host "== T2x.3 teleport 缺省与设置后 =="
    Me-Command "/rg teleport wgtx"
    Assert (Wait-Chat -Pattern "no teleport point associated" -TailCount 6) "T2x.3 无 teleport flag 时报错"
    Me-Command "/rg flag wgtx teleport here"
    Assert (Wait-Chat -Pattern "teleport set on 'wgtx'" -TailCount 6) "T2x.3 设置 teleport 位置"
    Me-Command "/rg teleport wgtx"
    Assert (Wait-Chat -Pattern "Teleported you to the region 'wgtx'\." -TailCount 6) "T2x.3 /rg teleport 成功并提示"

    Write-Host "== T2x.4 成员与所有者增删 =="
    Me-Command "/rg addmember wgtx DevPlayer"
    Assert (Wait-Chat -Pattern "updated with new members" -TailCount 6) "T2x.4 addmember"
    Me-Command "/rg removemember wgtx DevPlayer"
    Assert (Wait-Chat -Pattern "updated with members removed" -TailCount 6) "T2x.4 removemember"
    Me-Command "/rg addowner wgtx DevPlayer"
    Assert (Wait-Chat -Pattern "updated with new owners" -TailCount 6) "T2x.4 addowner"
    Me-Command "/rg removeowner wgtx -a"
    Assert (Wait-Chat -Pattern "updated with owners removed" -TailCount 6) "T2x.4 removeowner -a"
    Me-Command "/rg info wgtx"
    Assert (Wait-Chat -Pattern "Owners: \(none\)" -TailCount 8) "T2x.4 owners 已清空"

    Write-Host "== T2x.5 list 过滤与分页 =="
    Me-Command "/rg list"
    Assert (Wait-Chat -Pattern "wgtx" -TailCount 8) "T2x.5 /rg list 列出 wgtx"
    Me-Command "/rg list -i wgtx"
    Assert (Wait-Chat -Pattern "wgtx" -TailCount 8) "T2x.5 /rg list -i 过滤命中"
    Me-Command "/rg select wgtx"
    Start-Sleep -Milliseconds 400
    Me-Command "/rg list -s"
    Assert (Wait-Chat -Pattern "wgtx" -TailCount 8) "T2x.5 /rg list -s 按选区过滤"
    # 造 11 个 global 区域凑出第 2 页（列表每页 10 条，__global__ 被排除）
    for ($i = 1; $i -le 11; $i++) {
        WgCmd -Command ("rg define -g -w world wgpage{0:D2}" -f $i) | Out-Null
    }
    Start-Sleep -Milliseconds 600
    Me-Command "/rg list"
    Assert (Wait-Chat -Pattern "Page 1 of 2" -TailCount 10) "T2x.5 第 1 页页脚显示 Page 1 of 2"
    Me-Command "/rg list 2"
    Assert (Wait-Chat -Pattern "Page 2 of 2" -TailCount 10) "T2x.5 第 2 页页脚显示 Page 2 of 2"
    for ($i = 1; $i -le 11; $i++) {
        WgCmd -Command ("rg remove -w world wgpage{0:D2}" -f $i) | Out-Null
    }
    Start-Sleep -Milliseconds 600

    Write-Host "== T2x.6 setparent 与 remove -f =="
    New-RegionFromSelection -MinX 205 -MinZ 205 -MaxX 208 -MaxZ 208 -Id "wgtxchild" | Out-Null
    Assert (Wait-Chat -Pattern "A new region has been made named 'wgtxchild'" -TailCount 6) "T2x.6 建立子区域"
    Me-Command "/rg setparent wgtxchild wgtx"
    Assert (Wait-Chat -Pattern "Inheritance set for region 'wgtxchild'\." -TailCount 8) "T2x.6 setparent 生效"
    Me-Command "/rg remove wgtx"
    Assert (Wait-Chat -Pattern "has child regions" -TailCount 6) "T2x.6 有子区域时拒绝删除"
    Me-Command "/rg remove wgtx -f"
    Assert (Wait-Chat -Pattern "Successfully removed" -TailCount 6) "T2x.6 remove -f 删除父与子"

    Write-Host "== T2x.7 按世界 load/save =="
    Me-Command "/rg save -w world"
    Assert (Wait-Chat -Pattern "Saving region data for 'world'" -TailCount 6) "T2x.7 /rg save -w 成功"
    Me-Command "/rg load -w world"
    Assert (Wait-Chat -Pattern "Loaded region data for 'world'" -TailCount 6) "T2x.7 /rg load -w 成功"
    $log = Get-ServerLog
    Assert (-not ($log -match "Failed to save the region data")) "T2x.7 服务端日志无保存失败"
    $regionsFile = Get-RegionsFile
    $yaml = Get-Content -Raw -Encoding UTF8 $regionsFile
    Assert (-not ($yaml -match "(?m)^\s+wgtx:")) "T2x.7 清理后 regions.yml 不含 wgtx"
}

function Get-Block {
    param([int]$X, [int]$Y, [int]$Z)
    return (Rpc -Method "world.getBlock" -Params @{ x = $X; y = $Y; z = $Z } -Role "Server").result.id
}

function Set-Block {
    param([int]$X, [int]$Y, [int]$Z, [string]$Id)
    WgCmd -Command ("setblock {0} {1} {2} {3}" -f $X, $Y, $Z, $Id) | Out-Null
}

function Clear-Box {
    param([int]$X1, [int]$Y1, [int]$Z1, [int]$X2, [int]$Y2, [int]$Z2)
    WgCmd -Command ("fill {0} {1} {2} {3} {4} {5} air" -f $X1, $Y1, $Z1, $X2, $Y2, $Z2) | Out-Null
}

function Wait-Block {
    param([int]$X, [int]$Y, [int]$Z, [string]$Expected, [int]$TimeoutSec = 6)
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    do {
        if ((Get-Block -X $X -Y $Y -Z $Z) -eq $Expected) { return $true }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    return $false
}

function Get-BypassState {
    # 读取聊天里最后一条 bypass 提示；只能在 Set-Bypass 刚执行完时信任。
    $messages = @(Get-Chat -Limit 20)
    for ($i = $messages.Count - 1; $i -ge 0; $i--) {
        $text = $messages[$i].data.text
        if ($text -match "bypassing region protection") {
            return (-not ($text -match "no longer"))
        }
    }
    return $null
}
function Get-BypassStateAfterToggle {
    # 发送一次 toggle 并只读取标记之后的新消息，返回切换后的 bypass 状态。
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    Me-Command "/rg toggle-bypass"
    Start-Sleep -Milliseconds 900
    $messages = @(Get-Chat -Limit 20)
    $index = -1
    for ($i = 0; $i -lt $messages.Count; $i++) {
        if ($messages[$i].data.text -match [regex]::Escape($marker)) { $index = $i; break }
    }
    if ($index -lt 0) { return $null }
    for ($i = $index + 1; $i -lt $messages.Count; $i++) {
        $text = $messages[$i].data.text
        if ($text -match "bypassing region protection") {
            return (-not ($text -match "no longer"))
        }
    }
    return $null
}

function Set-Bypass {
    param([bool]$Enabled)
    # 用「切换后读取新消息」的方式闭环校验，最多切换 3 次。
    for ($attempt = 0; $attempt -lt 3; $attempt++) {
        $state = Get-BypassStateAfterToggle
        if ($null -eq $state) {
            Write-Host "        WARN 无法读取 bypass 状态，重试"
            continue
        }
        if ($state -eq $Enabled) { return }
    }
    Write-Host "        WARN 无法把 bypass 置为 $Enabled"
}
function Break-BlockInstant {
    param([int]$X, [int]$Y, [int]$Z)
    Rpc -Method "interact.breakBlock" -Params @{ x = $X; y = $Y; z = $Z; mode = "instant" } -Role "Client" | Out-Null
}

function Use-Block {
    param([int]$X, [int]$Y, [int]$Z, [string]$Face = "up")
    Rpc -Method "interact.placeBlock" -Params @{ x = $X; y = $Y; z = $Z; face = $Face } -Role "Client" | Out-Null
}

function Find-EntityUuid {
    param([string]$Type, [int]$X, [int]$Y, [int]$Z, [int]$Radius = 4)
    $params = @{
        center         = @{ x = $X + 0.5; y = $Y; z = $Z + 0.5 }
        radius         = $Radius
        types          = @($Type)
        includePlayers = $false
    }
    $response = Rpc -Method "entities.query" -Params $params -Role "Server"
    $hit = @($response.result.entities) | Select-Object -First 1
    if ($hit) { return $hit.uuid }
    return $null
}

function Reset-Region {
    param([string]$Id)
    WgCmd -Command "rg remove -w world $Id" | Out-Null
    Start-Sleep -Milliseconds 400
    New-RegionFromSelection -MinX 206 -MinZ 206 -MaxX 212 -MaxZ 212 -Id $Id
    Start-Sleep -Milliseconds 400
}

function Invoke-T3 {
    if (-not (Require-PlayerOnline "T3")) { return }

    Write-Host "== T3 准备：清理场地并重建 wgt3 =="
    Clear-Box -X1 202 -Y1 64 -Z1 206 -X2 214 -Y2 66 -Z2 212
    Reset-Region -Id "wgt3"
    Assert (Wait-Chat -Pattern "NOW PROTECTED" -TailCount 8) "T3.0 区域 wgt3 已重建"

    Write-Host "== T3.1 build flag：非成员拒绝、成员放行 =="
    Set-Bypass -Enabled $false
    Assert ((Get-BypassState) -eq $false) "T3.1 bypass 已关闭"
    Set-Block -X 209 -Y 64 -Z 209 -Id "minecraft:stone"
    Move-Player -X 208 -Y 64 -Z 209 | Out-Null
    Break-BlockInstant -X 209 -Y 64 -Z 209
    Assert (Wait-Block -X 209 -Y 64 -Z 209 -Expected "minecraft:stone" -TimeoutSec 3) "T3.1 非成员无法破坏区域方块"
    Assert (Wait-Chat -Pattern "can't break that block here" -TailCount 12) "T3.1 收到破坏拒绝提示"
    Me-Command "/rg addmember wgt3 DevPlayer"
    Assert (Wait-Chat -Pattern "updated with new members" -TailCount 12) "T3.1 将玩家加入成员"
    Break-BlockInstant -X 209 -Y 64 -Z 209
    Assert (Wait-Block -X 209 -Y 64 -Z 209 -Expected "minecraft:air" -TimeoutSec 8) "T3.1 成员可破坏区域方块"
    Me-Command "/rg removemember wgt3 DevPlayer"
    Assert (Wait-Chat -Pattern "updated with members removed" -TailCount 12) "T3.1 移除成员"

    Write-Host "== T3.2 建造权限节点（build-permission-nodes） =="
    # 该开关属于全局 config.yml，世界配置里没有这一段。
    $globalConfigPath = Join-Path $Root "run-server/config/worldguard/config.yml"
    $yaml = Get-Content -Raw -Encoding UTF8 $globalConfigPath
    $patched = $yaml -replace "(?m)(build-permission-nodes:\s*\r?\n\s+enable:\s*)false", '${1}true'
    [System.IO.File]::WriteAllText($globalConfigPath, $patched, (New-Object System.Text.UTF8Encoding($false)))
    $reload = WgCmd -Command "wg reload"
    Assert ((($reload.result.output) -join "`n") -match "WorldGuard configuration reloaded") "T3.2 重载配置生效"
    # 让命令限流计数衰减，再降权测试，避免被踢出。
    Start-Sleep -Seconds 12
    WgCmd -Command "deop DevPlayer" | Out-Null
    Set-Block -X 300 -Y 64 -Z 300 -Id "minecraft:stone"
    Move-Player -X 299 -Y 64 -Z 300 | Out-Null
    Break-BlockInstant -X 300 -Y 64 -Z 300
    Assert (Wait-Block -X 300 -Y 64 -Z 300 -Expected "minecraft:stone" -TimeoutSec 3) "T3.2 无权限玩家不能破坏方块"
    WgCmd -Command "op DevPlayer" | Out-Null
    Start-Sleep -Seconds 1
    Break-BlockInstant -X 300 -Y 64 -Z 300
    Assert (Wait-Block -X 300 -Y 64 -Z 300 -Expected "minecraft:air" -TimeoutSec 8) "T3.2 OP 拥有建造权限后可破坏"
    $restored = $patched -replace "(?m)(build-permission-nodes:\s*\r?\n\s+enable:\s*)true", '${1}false'
    [System.IO.File]::WriteAllText($globalConfigPath, $restored, (New-Object System.Text.UTF8Encoding($false)))
    WgCmd -Command "wg reload" | Out-Null

    Write-Host "== T3.3 damage-animals flag =="
    Set-Bypass -Enabled $false
    Assert ((Get-BypassState) -eq $false) "T3.3 bypass 已关闭"
    # 区域内的伤害判定同样以 BUILD 为前提，先把玩家设为成员，才能单独观察 damage-animals 的效果。
    Me-Command "/rg addmember wgt3 DevPlayer"
    Assert (Wait-Chat -Pattern "updated with new members" -TailCount 12) "T3.3 先将玩家加入成员"
    WgCmd -Command "kill @e[type=minecraft:cow]" | Out-Null
    WgCmd -Command "kill @e[type=minecraft:pig]" | Out-Null
    Start-Sleep -Milliseconds 300
    # 牛会被挤下台阶落到 y=61 而离开只有一层的区域，因此垫一块地板并关掉 AI。
    Set-Block -X 209 -Y 63 -Z 209 -Id "minecraft:stone" | Out-Null
    WgCmd -Command "summon minecraft:cow 209.5 64 209.5 {NoAI:1b}" | Out-Null
    Start-Sleep -Milliseconds 800
    $cow = Find-EntityUuid -Type "minecraft:cow" -X 209 -Y 64 -Z 209
    Assert ([bool]$cow) "T3.3 生成测试牛"
    if ($cow) {
        Move-Player -X 208 -Y 64 -Z 209 | Out-Null
        Rpc -Method "control.lookAt" -Params @{ x = 209.5; y = 64.8; z = 209.5 } -Role "Client" | Out-Null
        $before = (Rpc -Method "entities.get" -Params @{ uuid = $cow } -Role "Server").result.health
        Rpc -Method "interact.attackEntity" -Params @{ uuid = $cow } -Role "Client" | Out-Null
        Start-Sleep -Milliseconds 900
        $after = (Rpc -Method "entities.get" -Params @{ uuid = $cow } -Role "Server").result.health
        Assert ($after -lt $before) "T3.3 默认允许伤害动物（$before -> $after）"
        $marker = New-ChatMarker
        Send-ChatMarker -Marker $marker
        Me-Command "/rg flag wgt3 damage-animals deny"
        Assert (Wait-ChatAfterMarker -Marker $marker -Pattern "damage-animals set on 'wgt3'") "T3.3 设置 damage-animals deny"
        $infoMarker = New-ChatMarker
        Send-ChatMarker -Marker $infoMarker
        Me-Command "/rg info wgt3"
        Assert (Wait-ChatAfterMarker -Marker $infoMarker -Pattern "damage-animals: DENY") "T3.3 区域信息确认 damage-animals 为 DENY"
        $before2 = (Rpc -Method "entities.get" -Params @{ uuid = $cow } -Role "Server").result.health
        $attackMarker = New-ChatMarker
        Send-ChatMarker -Marker $attackMarker
        Rpc -Method "interact.attackEntity" -Params @{ uuid = $cow } -Role "Client" | Out-Null
        Assert (Wait-ChatAfterMarker -Marker $attackMarker -Pattern "can't harm that here") "T3.3 攻击收到 damage-animals 拒绝提示"
        Start-Sleep -Milliseconds 600
        $after2 = (Rpc -Method "entities.get" -Params @{ uuid = $cow } -Role "Server").result.health
        Assert ($after2 -eq $before2) "T3.3 deny 后伤害被拦截（$before2 -> $after2）"
        Me-Command "/rg flag wgt3 damage-animals"
        Start-Sleep -Milliseconds 400
        Rpc -Method "entities.remove" -Params @{ uuid = $cow } -Role "Server" | Out-Null
    }
    Me-Command "/rg removemember wgt3 DevPlayer"
    Assert (Wait-Chat -Pattern "updated with members removed" -TailCount 12) "T3.3 移除成员"
    Move-Player -X 208 -Y 64 -Z 209 | Out-Null

    Write-Host "== T3.4 use/interact：箱子访问 =="
    # 打开容器同样要求 BUILD，先加成员，再单独观察 chest-access 的效果。
    Me-Command "/rg addmember wgt3 DevPlayer"
    Assert (Wait-Chat -Pattern "updated with new members" -TailCount 12) "T3.4 先将玩家加入成员"
    Me-Command "/rg flag wgt3 chest-access deny"
    Assert (Wait-Chat -Pattern "chest-access set on 'wgt3' to 'DENY'" -TailCount 12) "T3.4 设置 chest-access deny"
    Set-Block -X 209 -Y 64 -Z 209 -Id "minecraft:chest"
    Move-Player -X 208 -Y 64 -Z 209 | Out-Null
    Rpc -Method "control.lookAt" -Params @{ x = 209.5; y = 64.5; z = 209.5 } -Role "Client" | Out-Null
    Start-Sleep -Milliseconds 500
    $chestMarker = New-ChatMarker
    Send-ChatMarker -Marker $chestMarker
    Use-Block -X 209 -Y 64 -Z 209 -Face "up"
    Assert (Wait-ChatAfterMarker -Marker $chestMarker -Pattern "can't open that") "T3.4 chest-access deny 时拒绝打开箱子"
    Me-Command "/rg flag wgt3 chest-access allow"
    Assert (Wait-Chat -Pattern "chest-access set on 'wgt3' to 'ALLOW'" -TailCount 12) "T3.4 设置 chest-access allow"
    Use-Block -X 209 -Y 64 -Z 209 -Face "up"
    Start-Sleep -Milliseconds 900
    $container = (Rpc -Method "container.state" -Params @{} -Role "Client").result
    Assert ($container.open -eq $true) "T3.4 allow 后可打开箱子界面"
    Rpc -Method "container.close" -Params @{} -Role "Client" | Out-Null
    Me-Command "/rg flag wgt3 chest-access"
    Start-Sleep -Milliseconds 300
    Me-Command "/rg removemember wgt3 DevPlayer"
    Assert (Wait-Chat -Pattern "updated with members removed" -TailCount 12) "T3.4 移除成员"

    Write-Host "== T3.5 爆炸按 tnt 标记 =="
    Clear-Box -X1 206 -Y1 64 -Z1 206 -X2 212 -Y2 66 -Z2 212
    Set-Block -X 209 -Y 64 -Z 209 -Id "minecraft:stone"
    WgCmd -Command "summon minecraft:tnt 209.5 65 209.5 {fuse:20}" | Out-Null
    Start-Sleep -Seconds 6
    Assert ((Get-Block -X 209 -Y 64 -Z 209) -eq "minecraft:stone") "T3.5 默认拦截 TNT 爆炸"
    Me-Command "/rg flag wgt3 tnt allow"
    Assert (Wait-Chat -Pattern "tnt set on 'wgt3' to 'ALLOW'" -TailCount 6) "T3.5 设置 tnt allow"
    Set-Block -X 209 -Y 64 -Z 209 -Id "minecraft:stone"
    WgCmd -Command "summon minecraft:tnt 209.5 65 209.5 {fuse:20}" | Out-Null
    Assert (Wait-Block -X 209 -Y 64 -Z 209 -Expected "minecraft:air" -TimeoutSec 10) "T3.5 tnt allow 后爆炸破坏方块"
    Me-Command "/rg flag wgt3 tnt"
    Start-Sleep -Milliseconds 400

    Write-Host "== T3.6 活塞 =="
    Clear-Box -X1 202 -Y1 64 -Z1 208 -X2 206 -Y2 65 -Z2 210
    Set-Block -X 204 -Y 64 -Z 209 -Id "minecraft:piston[facing=east]"
    Set-Block -X 205 -Y 64 -Z 209 -Id "minecraft:stone"
    Me-Command "/rg flag wgt3 pistons deny"
    Assert (Wait-Chat -Pattern "pistons set on 'wgt3'" -TailCount 6) "T3.6 设置 pistons deny"
    Set-Block -X 203 -Y 64 -Z 209 -Id "minecraft:redstone_block"
    Start-Sleep -Seconds 2
    Assert ((Get-Block -X 206 -Y 64 -Z 209) -eq "minecraft:air") "T3.6 pistons deny 阻止把方块推入区域"
    Assert ((Get-Block -X 205 -Y 64 -Z 209) -eq "minecraft:stone") "T3.6 被推方块停在原处"
    Set-Block -X 203 -Y 64 -Z 209 -Id "minecraft:air"
    Me-Command "/rg flag wgt3 pistons"
    Start-Sleep -Milliseconds 400

    Write-Host "== T3.8 FAWE 区域守卫 =="
    Set-Bypass -Enabled $true
    Clear-Box -X1 206 -Y1 64 -Z1 206 -X2 212 -Y2 64 -Z2 212
    Move-Player -X 208 -Y 64 -Z 209 | Out-Null
    Set-Corner -Number 1 -X 206 -Z 206
    Set-Corner -Number 2 -X 212 -Z 212
    Me-Command "//set stone"
    Assert (Wait-Block -X 209 -Y 64 -Z 209 -Expected "minecraft:stone" -TimeoutSec 10) "T3.8 bypass 打开时 //set 生效"
    Set-Bypass -Enabled $false
    Clear-Box -X1 206 -Y1 64 -Z1 206 -X2 212 -Y2 64 -Z2 212
    Me-Command "//set stone"
    Start-Sleep -Seconds 4
    Assert ((Get-Block -X 209 -Y 64 -Z 209) -eq "minecraft:air") "T3.8 bypass 关闭时 //set 被守卫拦截"
    Me-Command "//copy"
    Assert (Wait-Chat -Pattern "已影响" -TailCount 8) "T3.8 //copy 不受守卫影响"
    Set-Bypass -Enabled $true

    Write-Host "== T3 清理 =="
    Clear-Box -X1 202 -Y1 64 -Z1 206 -X2 214 -Y2 66 -Z2 212
    WgCmd -Command "rg remove -w world wgt3" | Out-Null
    Start-Sleep -Milliseconds 500
}

function Report-Result {
    param([string]$Stage)
    if ($script:Failures.Count -gt 0) {
        Write-Host ("{0} failed: {1} assertion(s)" -f $Stage, $script:Failures.Count)
        foreach ($failure in $script:Failures) { Write-Host "  - $failure" }
        exit 1
    }
    Write-Host "$Stage passed."
}

if ($T0) {
    Invoke-T0
    exit 0
}

if ($T1) {
    Invoke-T1
    Report-Result "T1"
    exit 0
}

if ($T2) {
    Invoke-T2
    Report-Result "T2"
    exit 0
}

if ($T1x) {
    Invoke-T1x
    Report-Result "T1x"
    exit 0
}

if ($T2x) {
    Invoke-T2x
    Report-Result "T2x"
    exit 0
}

if ($T3) {
    Invoke-T3
    Report-Result "T3"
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

Write-Host "Nothing to do. Pass -T0, -T1, -T2, -T1x, -T2x or -Cmd <command>."
