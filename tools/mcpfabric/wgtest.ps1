# mcpfabric 驱动脚本（docs/实现计划.md §8.3）。
# 用法：
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T0              # T0 冒烟：桥可用 + 模组已加载
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T1              # T1 命令与补全
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T2              # T2 区域生命周期与文件同构
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T1x             # T1 补充用例（别名/词法/配置默认值）
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T2x             # T2 补充用例（redefine/select/teleport/成员/分页/父子/save-load）
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T3              # T3 保护矩阵（build/权限节点/伤害/箱子/爆炸/活塞/FAWE 守卫）
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T3w             # T3 世界规则（火焰/液体/天气/落叶/草）
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T3s             # T3 会话（entry/exit/greeting/farewell/notify/会话 flag）
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T4              # T4 杂项（黑名单/箱子/区域棒/根命令与 /wg 杂项/补全输出）
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T5              # T5 客户端 GUI（/wggui、列表、页签、flag 选择器、权限）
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
    [switch]$T3,
    [switch]$T3w,
    [switch]$T3s,
    [switch]$T4,
    [switch]$T5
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
    # 截图以 base64 返回；落盘到 .tmp/<Name>.png，便于之后用 read_image 核对。
    param([string]$Name = "shot")
    $result = (Rpc -Method "vision.screenshot" -Params @{} -Role "Client").result
    if (-not $result.base64) {
        Write-Host "WARN 截图没有返回 base64，跳过落盘（$Name）"
        return
    }
    $dir = Join-Path $Root ".tmp"
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir | Out-Null }
    $path = Join-Path $dir "$Name.png"
    [System.IO.File]::WriteAllBytes($path, [Convert]::FromBase64String($result.base64))
    Write-Host "SHOT  $path ($($result.width)x$($result.height))"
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

function Reset-TestState {
    # 每个用例段开头把玩家与环境恢复到确定状态：清残留区域、清状态效果、回生存、晴天、清掉落物。
    # 历史测试留下的重叠区域会让区域内的 BUILD 判定整体变成拒绝，必须清掉。
    foreach ($id in @("wgt2","wgt3","wgt4","wgt5","wgt6","wgt7","wgt8","wgt9","wgt10","wgt11","wgtx","wgtxchild","manualtest","dbg1","dbg2","shutdown_persist","persistent_test")) {
        $null = WgCmd -Command "rg remove -w world $id"
    }
    $null = WgCmd -Command "effect clear DevPlayer"
    $null = WgCmd -Command "gamemode survival DevPlayer"
    $null = WgCmd -Command "weather clear"
    $null = WgCmd -Command "kill @e[type=minecraft:item]"
    $null = WgCmd -Command "kill @e[type=minecraft:cow]"
    $null = WgCmd -Command "kill @e[type=minecraft:pig]"
    Start-Sleep -Milliseconds 800
}

function Invoke-T2 {
    if (-not (Require-PlayerOnline "T2")) { return }
    Reset-TestState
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

    Write-Host "== T1x.2 调试命令 =="
    WgCmd -Command "tp DevPlayer 400 64 400" | Out-Null
    Set-Block -X 400 -Y 64 -Z 402 -Id "minecraft:stone"
    Rpc -Method "control.lookAt" -Params @{ x = 400.5; y = 64.5; z = 402.5 } -Role "Client" | Out-Null
    Start-Sleep -Milliseconds 600
    $debugMarker = New-ChatMarker
    Send-ChatMarker -Marker $debugMarker
    Me-Command "/wg debug testbreak DevPlayer"
    Assert (Wait-ChatAfterMarker -Marker $debugMarker -Pattern "Testing BLOCK BREAK") "T1x.2 /wg debug testbreak 执行一次破坏测试"
    WgCmd -Command "setblock 400 64 402 minecraft:air" | Out-Null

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
    param([ValidateSet(1, 2)][int]$Number, [int]$X, [int]$Z, [switch]$Fixed)
    if ($Fixed) {
        # 目标区块刚加载时 tp 与落点查询会竞速，固定高度直接 tp 再等一会儿更稳。
        Teleport-Player -X $X -Y 64 -Z $Z
    } elseif (-not (Move-Player -X $X -Z $Z)) {
        Write-Host "        warning: player did not reach $X,$Z in time"
    }
    Me-Command "//pos$Number"
    # 等 WorldEdit 确认选区坐标，避免后续命令用上旧选区。
    [void](Wait-Chat -Pattern "\($X, \d+, $Z\)" -TailCount 4 -TimeoutSec 4)
}

function New-RegionFromSelection {
    param(
        [int]$MinX, [int]$MinZ, [int]$MaxX, [int]$MaxZ,
        [string]$Id,
        [switch]$ExpandVertically,
        [switch]$Fixed
    )
    Set-Corner -Number 1 -X $MinX -Z $MinZ -Fixed:$Fixed
    Set-Corner -Number 2 -X $MaxX -Z $MaxZ -Fixed:$Fixed
    if ($ExpandVertically) {
        # 玩家落点高度随地形漂移，保护类用例的区域必须沿整列展开，否则 y=64 的方块可能落在区域外。
        Me-Command "//expand vert"
        [void](Wait-Chat -Pattern "expanded|Extended|扩展|扩大" -TailCount 4 -TimeoutSec 4)
    }
    Me-Command "/rg define $Id"
}

function Invoke-T2x {
    if (-not (Require-PlayerOnline "T2x")) { return }
    Reset-TestState
    # 先加载区块并在 y=63 铺平台，否则玩家落点 y 会漂移，redefine 后的边界 y 不再是 64。
    WgCmd -Command "forceload add 196 196 224 224" | Out-Null
    WgCmd -Command "fill 196 63 196 224 63 224 minecraft:stone" | Out-Null
    Start-Sleep -Milliseconds 500
    Write-Host "== T2x.1 redefine 形状复制 =="
    New-RegionFromSelection -MinX 200 -MinZ 200 -MaxX 210 -MaxZ 210 -Id "wgtx" -Fixed
    Assert (Wait-Chat -Pattern "A new region has been made named 'wgtx'" -TailCount 6) "T2x.1 建立 wgtx"
    Set-Corner -Number 1 -X 200 -Z 200 -Fixed
    Set-Corner -Number 2 -X 220 -Z 220 -Fixed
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
        if ($state -eq $Enabled) { Start-Sleep -Seconds 3; return }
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
    New-RegionFromSelection -MinX 206 -MinZ 206 -MaxX 212 -MaxZ 212 -Id $Id -ExpandVertically
    Start-Sleep -Milliseconds 400
}

function Protect-TestPlayer {
    # 测试场地可能在水下（T3.8 的 (300,80,300) 一带是海洋），给玩家生存能力，避免死亡后
    # 客户端停在死亡界面、传送与交互全部失效。
    WgCmd -Command "effect give DevPlayer minecraft:water_breathing 1200 0 true" | Out-Null
    WgCmd -Command "effect give DevPlayer minecraft:resistance 1200 4 true" | Out-Null
    WgCmd -Command "heal DevPlayer" | Out-Null
}

function Ensure-PlayerRespawned {
    $screen = (Rpc -Method "screen.get" -Params @{} -Role "Client").result
    if ($screen.screen -eq "death") {
        WgCmd -Command "effect give DevPlayer minecraft:water_breathing 1200 0 true" | Out-Null
        [void](Rpc -Method "ui.click" -Params @{ widget = 0 } -Role "Client")
        Start-Sleep -Seconds 3
    }
}
function Invoke-T3 {
    if (-not (Require-PlayerOnline "T3")) { return }
    Reset-TestState
    Ensure-PlayerRespawned
    Protect-TestPlayer

    # 创造模式的瞬间破坏能稳定触发 PlayerBlockBreakEvents；生存模式的 instant 破坏不会真正发包。
    WgCmd -Command "gamemode creative DevPlayer" | Out-Null
    # 清空主手：皮革是区域棒，会让右键走区域棒逻辑而不是被测交互。
    WgCmd -Command "item replace entity DevPlayer hotbar.0 with minecraft:air" | Out-Null
    [void](Rpc -Method "inventory.selectHotbar" -Params @{ slot = 0 } -Role "Client")
    Start-Sleep -Milliseconds 600

    Write-Host "== T3 准备：清理场地并重建 wgt3 =="
    # T2x 会把人带到别处，测试区的区块可能已卸载；fill/define 都需要区块已加载。
    WgCmd -Command "forceload add 200 200 220 220" | Out-Null
    # 历史用例会在 206..212 挖出深坑，先补一层地板，否则玩家会掉到 y=58 够不到 y=64 的方块。
    WgCmd -Command "fill 202 63 206 214 63 212 minecraft:stone" | Out-Null
    Clear-Box -X1 202 -Y1 64 -Z1 206 -X2 214 -Y2 66 -Z2 212
    Reset-Region -Id "wgt3"
    Me-Command "/rg info wgt3 -w world"
    Assert (Wait-Chat -Pattern "Region: wgt3" -TailCount 10) "T3.0 区域 wgt3 已重建"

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
    # 上一次被拒绝的破坏会让客户端以为方块已消失，先由服务端重新放置并等客户端同步。
    Rpc -Method "interact.stopBreaking" -Params @{} -Role "Client" | Out-Null
    Set-Block -X 209 -Y 64 -Z 209 -Id "minecraft:stone"
    Move-Player -X 208 -Y 64 -Z 209 | Out-Null
    Start-Sleep -Milliseconds 900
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
        # damage-animals 默认 DENY，但首次攻击可能受客户端预测影响；直接分别验证 allow 与 deny。
        Me-Command "/rg flag wgt3 damage-animals allow"
        Assert (Wait-Chat -Pattern "damage-animals set on 'wgt3' to 'ALLOW'" -TailCount 12) "T3.3 设置 damage-animals allow"
        Rpc -Method "control.lookAt" -Params @{ x = 209.5; y = 64.8; z = 209.5 } -Role "Client" | Out-Null
        $before = (Rpc -Method "entities.get" -Params @{ uuid = $cow } -Role "Server").result.health
        Rpc -Method "interact.attackEntity" -Params @{ uuid = $cow } -Role "Client" | Out-Null
        Start-Sleep -Milliseconds 900
        $after = (Rpc -Method "entities.get" -Params @{ uuid = $cow } -Role "Server").result.health
        Assert ($after -lt $before) "T3.3 damage-animals allow 时伤害生效（$before -> $after）"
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
    # 玩家站在爆心旁边会被炸死，先给抗性并在用例后治疗。
    WgCmd -Command "effect give DevPlayer minecraft:resistance 30 4 true" | Out-Null
    Set-Block -X 209 -Y 64 -Z 209 -Id "minecraft:stone"
    WgCmd -Command "summon minecraft:tnt 209.5 65 209.5 {fuse:20}" | Out-Null
    Start-Sleep -Seconds 6
    Assert ((Get-Block -X 209 -Y 64 -Z 209) -eq "minecraft:stone") "T3.5 默认拦截 TNT 爆炸"
    Me-Command "/rg flag wgt3 tnt allow"
    Assert (Wait-Chat -Pattern "tnt set on 'wgt3' to 'ALLOW'" -TailCount 6) "T3.5 设置 tnt allow"
    Set-Block -X 209 -Y 64 -Z 209 -Id "minecraft:stone"
    WgCmd -Command "summon minecraft:tnt 209.5 65 209.5 {fuse:20}" | Out-Null
    Assert (Wait-Block -X 209 -Y 64 -Z 209 -Expected "minecraft:air" -TimeoutSec 10) "T3.5 tnt allow 后爆炸破坏方块"
    WgCmd -Command "heal DevPlayer" | Out-Null
    WgCmd -Command "effect clear DevPlayer" | Out-Null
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

function Get-WorldConfigPath {
    return (Join-Path $Root "run-server/config/worldguard/worlds/world/config.yml")
}

function Set-WorldConfigText {
    param([string]$Text)
    [System.IO.File]::WriteAllText((Get-WorldConfigPath), $Text, (New-Object System.Text.UTF8Encoding($false)))
}

function Get-Weather {
    return (Rpc -Method "world.getTimeAndWeather" -Params @{} -Role "Server").result
}

function Wait-Weather {
    param(
        [bool]$Raining,
        [bool]$Thundering,
        [int]$TimeoutSec = 8
    )
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    do {
        $weather = Get-Weather
        if ($weather.raining -eq $Raining -and $weather.thundering -eq $Thundering) { return $true }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    return $false
}

function Invoke-T3w {
    if (-not (Require-PlayerOnline "T3w")) { return }
    Reset-TestState
    Ensure-PlayerRespawned
    Protect-TestPlayer

    # 火焰/点火/液体用例依赖生存模式的交互路径。
    WgCmd -Command "gamemode survival DevPlayer" | Out-Null
    Start-Sleep -Milliseconds 600

    $configPath = Get-WorldConfigPath
    $originalConfig = Get-Content -Raw -Encoding UTF8 $configPath
    $originalRandomTick = ((Rpc -Method "command.run" -Params @{ command = "gamerule randomTickSpeed" } -Role "Server").result.output -join "`n")

    Write-Host "== T3w 准备：清理场地并重建 wgt7 =="
    WgCmd -Command "forceload add 394 394 414 410" | Out-Null
    Clear-Box -X1 396 -Y1 62 -Z1 396 -X2 412 -Y2 67 -Z2 408
    Clear-Box -X1 396 -Y1 63 -Z1 396 -X2 412 -Y2 63 -Z2 408
    WgCmd -Command "fill 396 63 396 412 63 408 minecraft:stone" | Out-Null
    Move-Player -X 400 -Y 64 -Z 400 | Out-Null
    Set-Corner -Number 1 -X 400 -Z 400
    Set-Corner -Number 2 -X 406 -Z 406
    Me-Command "//expand vert"
    [void](Wait-Chat -Pattern "expanded|Extended|扩展|扩大" -TailCount 4 -TimeoutSec 4)
    Me-Command "/rg define wgt7"
    Me-Command "/rg info wgt7 -w world"
    Assert (Wait-Chat -Pattern "Region: wgt7" -TailCount 10) "T3w.0 区域 wgt7 已建立"
    Set-Bypass -Enabled $false
    Me-Command "/rg addmember wgt7 DevPlayer"
    Assert (Wait-Chat -Pattern "updated with new members" -TailCount 12) "T3w.0 将玩家加入成员"
    $null = (Rpc -Method "command.run" -Params @{ command = "gamerule randomTickSpeed 100" } -Role "Server")

    # 下雨会按原版行为直接浇灭火焰，不受 fire-spread 控制，先清天气保证用例可复现。
    WgCmd -Command "weather clear" | Out-Null
    Start-Sleep -Milliseconds 600
    Write-Host "== T3.7 火焰：fire-spread / lighter / lava-fire =="
    Me-Command "/rg flag wgt7 fire-spread deny"
    Assert (Wait-Chat -Pattern "fire-spread set on 'wgt7' to 'DENY'" -TailCount 8) "T3.7 设置 fire-spread deny"
    Set-Block -X 402 -Y 64 -Z 401 -Id "minecraft:oak_planks"
    # 火需要下方的支撑方块，否则会立刻消失。
    Set-Block -X 401 -Y 63 -Z 401 -Id "minecraft:stone"
    Set-Block -X 401 -Y 64 -Z 401 -Id "minecraft:fire"
    Start-Sleep -Seconds 10
    Assert ((Get-Block -X 402 -Y 64 -Z 401) -eq "minecraft:oak_planks") "T3.7 fire-spread deny 时木板不被烧毁"
    Assert ((Get-Block -X 401 -Y 64 -Z 401) -eq "minecraft:fire") "T3.7 fire-spread deny 时火焰不熄灭"

    Me-Command "/rg flag wgt7 lava-fire deny"
    Assert (Wait-Chat -Pattern "lava-fire set on 'wgt7' to 'DENY'" -TailCount 8) "T3.7 设置 lava-fire deny"
    Set-Block -X 403 -Y 64 -Z 401 -Id "minecraft:oak_planks"
    Set-Block -X 404 -Y 64 -Z 401 -Id "minecraft:lava"
    Start-Sleep -Seconds 8
    Assert ((Get-Block -X 403 -Y 64 -Z 401) -eq "minecraft:oak_planks") "T3.7 lava-fire deny 时岩浆不点燃木板"

    Me-Command "/rg flag wgt7 lighter deny"
    Assert (Wait-Chat -Pattern "lighter set on 'wgt7' to 'DENY'" -TailCount 8) "T3.7 设置 lighter deny"
    # 用 item replace 精确放到主手第一格：give 可能落到别的槽位，导致右键不是打火石。
    WgCmd -Command "item replace entity DevPlayer hotbar.0 with minecraft:flint_and_steel" | Out-Null
    Start-Sleep -Milliseconds 600
    Rpc -Method "inventory.selectHotbar" -Params @{ slot = 0 } -Role "Client" | Out-Null
    Start-Sleep -Milliseconds 400
    Set-Block -X 405 -Y 64 -Z 401 -Id "minecraft:stone"
    Move-Player -X 404 -Y 64 -Z 401 | Out-Null
    Rpc -Method "control.lookAt" -Params @{ x = 405.5; y = 64.5; z = 401.5 } -Role "Client" | Out-Null
    Start-Sleep -Milliseconds 500
    Use-Block -X 405 -Y 64 -Z 401 -Face "up"
    Start-Sleep -Seconds 2
    $lighterDenied = Get-Block -X 405 -Y 65 -Z 401
    Assert ($lighterDenied -eq "minecraft:air") "T3.7 lighter deny 时点火失败（实际 $lighterDenied）"
    Set-Block -X 409 -Y 64 -Z 401 -Id "minecraft:stone"
    Move-Player -X 408 -Y 64 -Z 401 | Out-Null
    Rpc -Method "control.lookAt" -Params @{ x = 409.5; y = 64.5; z = 401.5 } -Role "Client" | Out-Null
    Start-Sleep -Milliseconds 500
    Use-Block -X 409 -Y 64 -Z 401 -Face "up"
    Start-Sleep -Seconds 2
    Assert ((Get-Block -X 409 -Y 65 -Z 401) -eq "minecraft:fire") "T3.7 区域外点火成功（对照）"

    Write-Host "== T3.11 世界规则：天气与生长 =="
    Set-WorldConfigText -Text @"
regions:
    titles-always-use-default-times: true
    protect-against-liquid-flow: true
weather:
    always-raining: true
"@
    $null = (Rpc -Method "command.run" -Params @{ command = "wg reload" } -Role "Server")
    Start-Sleep -Seconds 1
    Assert (Wait-Weather -Raining $true -Thundering $false -TimeoutSec 8) "T3.11 always-raining 生效"

    Set-WorldConfigText -Text @"
regions:
    titles-always-use-default-times: true
    protect-against-liquid-flow: true
weather:
    always-thundering: true
"@
    $null = (Rpc -Method "command.run" -Params @{ command = "wg reload" } -Role "Server")
    Start-Sleep -Seconds 1
    Assert (Wait-Weather -Raining $true -Thundering $true -TimeoutSec 8) "T3.11 always-thundering 生效"

    Set-WorldConfigText -Text @"
regions:
    titles-always-use-default-times: true
    protect-against-liquid-flow: true
weather:
    disable-weather: true
"@
    $null = (Rpc -Method "command.run" -Params @{ command = "wg reload" } -Role "Server")
    $null = (Rpc -Method "command.run" -Params @{ command = "weather rain" } -Role "Server")
    Assert (Wait-Weather -Raining $false -Thundering $false -TimeoutSec 8) "T3.11 disable-weather 时下雨被压回晴天"

    Set-WorldConfigText -Text @"
regions:
    titles-always-use-default-times: true
    protect-against-liquid-flow: true
dynamics:
    disable-leaf-decay: true
"@
    $null = (Rpc -Method "command.run" -Params @{ command = "wg reload" } -Role "Server")
    WgCmd -Command "setblock 401 64 405 minecraft:oak_leaves[persistent=false,distance=7]" | Out-Null
    Start-Sleep -Seconds 10
    Assert ((Get-Block -X 401 -Y 64 -Z 405) -eq "minecraft:oak_leaves") "T3.11 disable-leaf-decay 时树叶不凋零"

    Set-WorldConfigText -Text @"
regions:
    titles-always-use-default-times: true
    protect-against-liquid-flow: true
dynamics:
    disable-grass-growth: true
    disable-leaf-decay: true
"@
    $null = (Rpc -Method "command.run" -Params @{ command = "wg reload" } -Role "Server")
    Set-Block -X 402 -Y 64 -Z 405 -Id "minecraft:grass_block"
    Set-Block -X 403 -Y 64 -Z 405 -Id "minecraft:dirt"
    Start-Sleep -Seconds 12
    Assert ((Get-Block -X 403 -Y 64 -Z 405) -eq "minecraft:dirt") "T3.11 disable-grass-growth 时泥土不长草"

    Write-Host "== T3.12 液体与雪冰：water-flow / lava-flow =="
    Clear-Box -X1 400 -Y1 64 -Z1 400 -X2 406 -Y2 66 -Z2 406
    WgCmd -Command "setblock 402 64 403 minecraft:water" | Out-Null
    Start-Sleep -Seconds 4
    $waterControl = Get-Block -X 403 -Y 64 -Z 403
    Assert ($waterControl -eq "minecraft:water") "T3.12 默认配置下水流会扩散（对照，实际 $waterControl）"
    Me-Command "/rg flag wgt7 water-flow deny"
    Assert (Wait-Chat -Pattern "water-flow set on 'wgt7' to 'DENY'" -TailCount 8) "T3.12 设置 water-flow deny"
    Clear-Box -X1 402 -Y1 64 -Z1 403 -X2 406 -Y2 64 -Z2 406
    WgCmd -Command "setblock 402 64 403 minecraft:water" | Out-Null
    Start-Sleep -Seconds 4
    $waterDenied = Get-Block -X 403 -Y 64 -Z 403
    Assert ($waterDenied -eq "minecraft:air") "T3.12 water-flow deny 时水不扩散（实际 $waterDenied）"

    Me-Command "/rg flag wgt7 lava-flow deny"
    Assert (Wait-Chat -Pattern "lava-flow set on 'wgt7' to 'DENY'" -TailCount 8) "T3.12 设置 lava-flow deny"
    WgCmd -Command "setblock 402 64 404 minecraft:lava" | Out-Null
    Start-Sleep -Seconds 4
    Assert ((Get-Block -X 403 -Y 64 -Z 404) -eq "minecraft:air") "T3.12 lava-flow deny 时岩浆不扩散"

    Write-Host "== T3w 清理 =="
    Set-WorldConfigText -Text $originalConfig
    $null = (Rpc -Method "command.run" -Params @{ command = "wg reload" } -Role "Server")
    if ($originalRandomTick -match "randomTickSpeed is currently set to: (\d+)") {
        $null = (Rpc -Method "command.run" -Params @{ command = ("gamerule randomTickSpeed " + $Matches[1]) } -Role "Server")
    } else {
        $null = (Rpc -Method "command.run" -Params @{ command = "gamerule randomTickSpeed 3" } -Role "Server")
    }
    WgCmd -Command "kill @e[type=minecraft:cow]" | Out-Null
    Clear-Box -X1 396 -Y1 62 -Z1 396 -X2 412 -Y2 67 -Z2 408
    Clear-Box -X1 396 -Y1 63 -Z1 396 -X2 412 -Y2 63 -Z2 408
    WgCmd -Command "rg remove -w world wgt7" | Out-Null
    Move-Player -X 400 -Y 64 -Z 400 | Out-Null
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

function Get-PlayerState {
    return (Rpc -Method "player.getState" -Params @{} -Role "Client").result
}

function Teleport-Player {
    param([int]$X, [int]$Y = 64, [int]$Z)
    WgCmd -Command ("tp DevPlayer {0} {1} {2}" -f $X, $Y, $Z) | Out-Null
    Start-Sleep -Milliseconds 900
}

function Ensure-BypassOff {
    # 用行为探测 bypass：在区域内以非成员身份尝试破坏石头，破坏了说明 bypass 开着。
    param([int]$X = 407, [int]$Y = 64, [int]$Z = 404)
    for ($attempt = 0; $attempt -lt 4; $attempt++) {
        Set-Block -X $X -Y $Y -Z $Z -Id "minecraft:stone"
        Start-Sleep -Milliseconds 250
        Break-BlockInstant -X $X -Y $Y -Z $Z
        Start-Sleep -Milliseconds 1300
        if ((Get-Block -X $X -Y $Y -Z $Z) -eq "minecraft:stone") {
            Set-Block -X $X -Y $Y -Z $Z -Id "minecraft:air"
            return $true
        }
        Me-Command "/rg toggle-bypass" | Out-Null
        Start-Sleep -Milliseconds 900
    }
    Set-Block -X $X -Y $Y -Z $Z -Id "minecraft:air"
    Write-Host "        WARN 无法确认 bypass 已关闭"
    return $false
}

function Invoke-T3s {
    if (-not (Require-PlayerOnline "T3s")) { return }
    Reset-TestState
    Ensure-PlayerRespawned
    Protect-TestPlayer
    Write-Host "== T3.9 会话通知：entry / exit / greeting / farewell / notify =="
    WgCmd -Command "rg remove -w world wgt8" | Out-Null
    WgCmd -Command "gamemode survival DevPlayer" | Out-Null
    WgCmd -Command "effect clear DevPlayer" | Out-Null
    WgCmd -Command "rg remove -w world wgt10" | Out-Null
    # 铺一块石头平台，避免玩家/动物在测试中下落离开区域。
    WgCmd -Command "forceload add 394 396 412 408" | Out-Null
    WgCmd -Command "fill 394 63 396 412 63 408 minecraft:stone" | Out-Null
    WgCmd -Command "fill 394 64 396 412 70 408 minecraft:air" | Out-Null
    WgCmd -Command "forceload add 396 396 412 412" | Out-Null
    # 区域在 y 方向上跨 55..70，避免玩家走动/下落时掉出只有一层厚的区域。
    Teleport-Player -X 400 -Y 55 -Z 400
    Me-Command "//pos1" | Out-Null
    Start-Sleep -Milliseconds 400
    Teleport-Player -X 410 -Y 70 -Z 405
    Me-Command "//pos2" | Out-Null
    Start-Sleep -Milliseconds 400
    Me-Command "/rg define wgt8"
    Me-Command "/rg info wgt8 -w world"
    Assert (Wait-Chat -Pattern "Region: wgt8" -TailCount 10) "T3s.0 区域 wgt8 已建立"
    Set-Bypass -Enabled $false

    Me-Command "/rg flag wgt8 entry deny"
    Assert (Wait-Chat -Pattern "entry set on 'wgt8' to 'DENY'" -TailCount 8) "T3.9 设置 entry deny"
    Teleport-Player -X 396 -Y 64 -Z 403
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    Teleport-Player -X 405 -Y 64 -Z 403
    Start-Sleep -Milliseconds 1500
    $state = Get-PlayerState
    Write-Host "        entry deny 后位置 x=$($state.x)"
    Assert (Wait-ChatAfterMarker -Marker $marker -Pattern "not permitted to enter this area") "T3.9 entry deny 提示"
    Assert ($state.x -lt 400) "T3.9 entry deny 阻止进入（实际 x=$($state.x)）"

    Me-Command "/rg flag wgt8 entry allow"
    Me-Command "/rg flag wgt8 greeting Welcome to wgt8"
    Assert (Wait-Chat -Pattern "greeting set on 'wgt8'" -TailCount 10) "T3.9 设置 greeting"
    Teleport-Player -X 396 -Y 64 -Z 403
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    Teleport-Player -X 405 -Y 64 -Z 403
    Assert (Wait-ChatAfterMarker -Marker $marker -Pattern "Welcome to wgt8") "T3.9 greeting 进入时显示"
    $state = Get-PlayerState
    Assert ([math]::Round($state.x) -ge 400) "T3.9 entry allow 时玩家留在区域内"

    Me-Command "/rg flag wgt8 farewell Bye from wgt8"
    Assert (Wait-Chat -Pattern "farewell set on 'wgt8'" -TailCount 10) "T3.9 设置 farewell"
    Teleport-Player -X 396 -Y 64 -Z 403
    Teleport-Player -X 405 -Y 64 -Z 403
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    Teleport-Player -X 396 -Y 64 -Z 403
    Assert (Wait-ChatAfterMarker -Marker $marker -Pattern "Bye from wgt8") "T3.9 farewell 离开时显示"

    Me-Command "/rg flag wgt8 notify-enter true"
    Assert (Wait-Chat -Pattern "notify-enter set on 'wgt8'" -TailCount 10) "T3.9 设置 notify-enter"
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    Teleport-Player -X 405 -Y 64 -Z 403
    Assert (Wait-ChatAfterMarker -Marker $marker -Pattern "entered NOTIFY region") "T3.9 notify-enter 广播"

    Set-Bypass -Enabled $false
    Me-Command "/rg flag wgt8 exit deny"
    Assert (Wait-Chat -Pattern "exit set on 'wgt8' to 'DENY'" -TailCount 10) "T3.9 设置 exit deny"
    Assert ((Get-BypassState) -eq $false) "T3.9 exit deny 前 bypass 已关闭"
    Teleport-Player -X 396 -Y 64 -Z 403
    Teleport-Player -X 405 -Y 64 -Z 403
    Start-Sleep -Milliseconds 800
    Teleport-Player -X 405 -Y 64 -Z 403
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    Teleport-Player -X 396 -Y 64 -Z 403
    Start-Sleep -Milliseconds 1500
    $state = Get-PlayerState
    Write-Host "        exit deny 后位置 x=$($state.x)"
    Assert (Wait-ChatAfterMarker -Marker $marker -Pattern "not permitted to leave this area") "T3.9 exit deny 提示"
    Assert ($state.x -ge 400) "T3.9 exit deny 阻止离开（实际 x=$($state.x)）"
    # 清掉 T3.9 用到的会话 flag：exit deny 会让后续"出区域再进"步骤无法真的跨越边界。
    foreach ($f in @("exit", "entry", "greeting", "farewell", "notify-enter")) {
        Me-Command "/rg flag wgt8 $f" | Out-Null
        Start-Sleep -Milliseconds 400
    }
    Assert (Wait-Chat -Pattern "Region flag exit removed from 'wgt8'" -TailCount 10) "T3.9 清理会话 flag"
    Assert (Ensure-BypassOff) "T3.9 结束后 bypass 已关闭（行为探测）"

    Write-Host "== T3.10 会话 flag：heal / feed / invincibility / god / game-mode / time-lock / weather-lock =="
    Me-Command "/rg flag wgt8 exit allow"
    Me-Command "/rg addmember wgt8 DevPlayer"
    Assert (Wait-Chat -Pattern "updated with new members" -TailCount 12) "T3.10 将玩家加入成员"
    # 会话 flag 的处理器只对非 bypass 玩家生效，这里再确认一次 bypass 已关闭。
    # bypass 已由上面的 Ensure-BypassOff 行为探测确认为关闭，这里不再重复切换。
    WgCmd -Command "gamemode survival DevPlayer" | Out-Null
    Teleport-Player -X 405 -Y 64 -Z 403

    Me-Command "/rg flag wgt8 heal-amount 2"
    Me-Command "/rg flag wgt8 heal-delay 1"
    Assert (Wait-Chat -Pattern "heal-amount set on 'wgt8'" -TailCount 10) "T3.10 设置 heal-amount"
    WgCmd -Command "damage DevPlayer 8 minecraft:generic" | Out-Null
    Start-Sleep -Milliseconds 700
    $before = (Get-PlayerState).health
    Start-Sleep -Seconds 3
    $after = (Get-PlayerState).health
    Assert ($after -gt $before) "T3.10 heal 持续恢复生命（$before -> $after）"
    Me-Command "/rg flag wgt8 heal-amount" | Out-Null
    Assert (Wait-Chat -Pattern "heal-amount removed from 'wgt8'" -TailCount 10) "T3.10 清除 heal-amount"

    WgCmd -Command "effect give DevPlayer minecraft:hunger 30 255" | Out-Null
    $foodNow = (Get-PlayerState).food
    for ($i = 0; $i -lt 25 -and $foodNow -ge 8; $i++) {
        Start-Sleep -Seconds 1
        $foodNow = (Get-PlayerState).food
    }
    WgCmd -Command "effect clear DevPlayer" | Out-Null
    WgCmd -Command "rg remove -w world wgt10" | Out-Null
    # 铺一块石头平台，避免玩家/动物在测试中下落离开区域。
    WgCmd -Command "forceload add 394 396 412 408" | Out-Null
    WgCmd -Command "fill 394 63 396 412 63 408 minecraft:stone" | Out-Null
    WgCmd -Command "fill 394 64 396 412 70 408 minecraft:air" | Out-Null
    Me-Command "/rg flag wgt8 feed-amount 2"
    Me-Command "/rg flag wgt8 feed-delay 1"
    Assert (Wait-Chat -Pattern "feed-amount set on 'wgt8'" -TailCount 10) "T3.10 设置 feed-amount"
    $foodBefore = (Get-PlayerState).food
    Start-Sleep -Seconds 4
    $foodAfter = (Get-PlayerState).food
    Assert ($foodAfter -gt $foodBefore) "T3.10 feed 恢复饥饿值（$foodBefore -> $foodAfter）"
    Me-Command "/rg flag wgt8 feed-amount" | Out-Null
    Assert (Wait-Chat -Pattern "feed-amount removed from 'wgt8'" -TailCount 10) "T3.10 清除 feed-amount"

    Me-Command "/rg flag wgt8 invincible allow"
    Assert (Wait-Chat -Pattern "invincible set on 'wgt8'" -TailCount 10) "T3.10 设置 invincible allow"
    Teleport-Player -X 396 -Y 64 -Z 403
    Teleport-Player -X 405 -Y 64 -Z 403
    Start-Sleep -Milliseconds 600
    $h0 = (Get-PlayerState).health
    WgCmd -Command "damage DevPlayer 5 minecraft:generic" | Out-Null
    Start-Sleep -Milliseconds 900
    $h1 = (Get-PlayerState).health
    Assert ($h1 -eq $h0) "T3.10 invincible allow 时伤害被免（$h0 -> $h1）"
    Me-Command "/rg flag wgt8 invincible deny"
    Assert (Wait-Chat -Pattern "invincible set on 'wgt8' to 'DENY'" -TailCount 10) "T3.10 设置 invincible deny"
    Teleport-Player -X 396 -Y 64 -Z 403
    Teleport-Player -X 405 -Y 64 -Z 403
    Start-Sleep -Milliseconds 600
    $h2 = (Get-PlayerState).health
    WgCmd -Command "damage DevPlayer 5 minecraft:generic" | Out-Null
    Start-Sleep -Milliseconds 900
    $h3 = (Get-PlayerState).health
    Assert ($h3 -lt $h2) "T3.10 invincible deny 时伤害生效（$h2 -> $h3）"

    WgCmd -Command "god DevPlayer" | Out-Null
    Start-Sleep -Milliseconds 800
    $g0 = (Get-PlayerState).health
    WgCmd -Command "damage DevPlayer 5 minecraft:generic" | Out-Null
    Start-Sleep -Milliseconds 900
    $g1 = (Get-PlayerState).health
    Assert ($g1 -ge $g0) "T3.10 /god 时伤害被免（$g0 -> $g1）"
    WgCmd -Command "ungod DevPlayer" | Out-Null
    Start-Sleep -Milliseconds 800

    WgCmd -Command "heal DevPlayer" | Out-Null
    Start-Sleep -Milliseconds 400
    # game-mode 只在非 bypass 时应用：先临时移出成员身份，用行为探测确认 bypass 关闭，再加回。
    Me-Command "/rg removemember wgt8 DevPlayer" | Out-Null
    Start-Sleep -Milliseconds 500
    Assert (Ensure-BypassOff) "T3.10 game-mode 前 bypass 已关闭（行为探测）"
    Me-Command "/rg addmember wgt8 DevPlayer" | Out-Null
    Assert (Wait-Chat -Pattern "updated with new members" -TailCount 8) "T3.10 game-mode 前重新加入成员"
    Me-Command "/rg flag wgt8 game-mode creative"
    Assert (Wait-Chat -Pattern "game-mode set on 'wgt8'" -TailCount 10) "T3.10 设置 game-mode creative"
    Teleport-Player -X 396 -Y 64 -Z 403
    Teleport-Player -X 405 -Y 64 -Z 403
    $gm = (Get-PlayerState).gameMode
    for ($i = 0; $i -lt 10 -and $gm -ne "creative"; $i++) {
        Start-Sleep -Seconds 1
        $gm = (Get-PlayerState).gameMode
    }
    Assert ($gm -eq "creative") "T3.10 game-mode creative 生效（实际 $gm）"

    Me-Command "/rg flag wgt8 time-lock 6000"
    Assert (Wait-Chat -Pattern "time-lock set on 'wgt8'" -TailCount 10) "T3.10 设置 time-lock"
    Me-Command "/rg flag wgt8 weather-lock clear"
    Assert (Wait-Chat -Pattern "weather-lock set on 'wgt8'" -TailCount 10) "T3.10 设置 weather-lock"

    Write-Host "== T3s 清理 =="
    WgCmd -Command "ungod DevPlayer" | Out-Null
    WgCmd -Command "effect clear DevPlayer" | Out-Null
    foreach ($leftover in @("wgt7", "wgt8", "wgt9", "wgt10", "wgt11")) {
        WgCmd -Command "rg remove -w world $leftover" | Out-Null
    }
    # 铺一块石头平台，避免玩家/动物在测试中下落离开区域。
    WgCmd -Command "forceload add 394 396 412 408" | Out-Null
    WgCmd -Command "fill 394 63 396 412 63 408 minecraft:stone" | Out-Null
    WgCmd -Command "fill 394 64 396 412 70 408 minecraft:air" | Out-Null
    WgCmd -Command "heal DevPlayer" | Out-Null
    # 创造模式的瞬间破坏不走 PlayerBlockBreakEvents，收尾必须回到生存模式。
    WgCmd -Command "gamemode survival DevPlayer" | Out-Null
    Clear-Box -X1 396 -Y1 62 -Z1 396 -X2 412 -Y2 67 -Z2 408
    Clear-Box -X1 396 -Y1 63 -Z1 396 -X2 412 -Y2 63 -Z2 408
    WgCmd -Command "rg remove -w world wgt8" | Out-Null
    Move-Player -X 400 -Y 64 -Z 400 | Out-Null
    Start-Sleep -Milliseconds 500
}

function Get-BlacklistPath {
    return (Join-Path $Root "run-server/config/worldguard/worlds/world/blacklist.txt")
}

function Set-BlacklistText {
    param([string]$Text)
    [System.IO.File]::WriteAllText((Get-BlacklistPath), $Text, (New-Object System.Text.UTF8Encoding($false)))
}

function Invoke-T4 {
    if (-not (Require-PlayerOnline "T4")) { return }
    Reset-TestState
    Ensure-PlayerRespawned
    Protect-TestPlayer

    Write-Host "== T4.0 准备场地与区域 =="
    WgCmd -Command "rg remove -w world wgt12" | Out-Null
    WgCmd -Command "item replace entity DevPlayer hotbar.0 with minecraft:air" | Out-Null
    WgCmd -Command "forceload add 496 496 516 516" | Out-Null
    WgCmd -Command "fill 496 63 496 516 63 516 minecraft:stone" | Out-Null
    WgCmd -Command "fill 496 64 496 516 70 516 minecraft:air" | Out-Null
    WgCmd -Command "gamemode creative DevPlayer" | Out-Null
    # 清空主手：皮革是区域棒，会让右键走区域棒逻辑而不是被测交互。
    WgCmd -Command "item replace entity DevPlayer hotbar.0 with minecraft:air" | Out-Null
    [void](Rpc -Method "inventory.selectHotbar" -Params @{ slot = 0 } -Role "Client")
    New-RegionFromSelection -MinX 500 -MinZ 500 -MaxX 510 -MaxZ 510 -Id "wgt12" -ExpandVertically -Fixed
    Assert (Wait-Chat -Pattern "A new region has been made named 'wgt12'" -TailCount 6) "T4.0 建立 wgt12"
    Me-Command "/rg addmember wgt12 DevPlayer"
    Assert (Wait-Chat -Pattern "updated with new members" -TailCount 6) "T4.0 加入成员"
    Ensure-BypassOff -X 503 -Y 64 -Z 503 | Out-Null
    Teleport-Player -X 505 -Y 64 -Z 505

    Write-Host "== T4.1 黑名单拦截破坏 =="
    $blacklistPath = Get-BlacklistPath
    $originalBlacklist = if (Test-Path $blacklistPath) { [System.IO.File]::ReadAllText($blacklistPath) } else { "" }
    # 先确认没有规则时能正常破坏，避免把「够不到方块」误判成黑名单生效。
    Set-Block -X 505 -Y 64 -Z 505 -Id "minecraft:stone"
    Break-BlockInstant -X 505 -Y 64 -Z 505
    Assert (Wait-Block -X 505 -Y 64 -Z 505 -Expected "minecraft:air") "T4.1 对照：无规则时可以破坏"
    Set-BlacklistText "[stone]`non-break=deny,tell`n"
    WgCmd -Command "wg reload" | Out-Null
    Start-Sleep -Seconds 2
    Set-Block -X 505 -Y 64 -Z 505 -Id "minecraft:stone"
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    Break-BlockInstant -X 505 -Y 64 -Z 505
    Assert (Wait-ChatAfterMarker -Marker $marker -Pattern "not allowed to") "T4.1 黑名单拒绝破坏并提示"
    Assert (Wait-Block -X 505 -Y 64 -Z 505 -Expected "minecraft:stone") "T4.1 黑名单命中后方块保留"
    Set-BlacklistText $originalBlacklist
    WgCmd -Command "wg reload" | Out-Null
    Start-Sleep -Seconds 2

    Write-Host "== T4.2 告示牌箱子保护 =="
    $configPath = Get-WorldConfigPath
    $originalConfig = [System.IO.File]::ReadAllText($configPath)
    Set-WorldConfigText (($originalConfig.TrimEnd()) + "`n`nchest-protection:`n    enable: true`n")
    WgCmd -Command "wg reload" | Out-Null
    Start-Sleep -Seconds 2
    # 清空主手：区域棒（皮革）会先于箱子保护拦截右键，导致测不到箱子提示。
    WgCmd -Command "item replace entity DevPlayer hotbar.0 with minecraft:air" | Out-Null
    [void](Rpc -Method "inventory.selectHotbar" -Params @{ slot = 0 } -Role "Client")
    WgCmd -Command "setblock 505 65 502 minecraft:chest" | Out-Null
    # 告示牌放在箱子正下方，锁给另一个人，当前玩家打开时应被拒绝。
    $signCommand = "setblock 505 64 502 minecraft:oak_sign{front_text:{messages:['[Lock]','SomeoneElse','','']}}"
    WgCmd -Command $signCommand | Out-Null
    Start-Sleep -Milliseconds 500
    Teleport-Player -X 505 -Y 64 -Z 505
    # OP 持有 worldguard.chest-protection.override 会直接放行，这里临时降权验证非管理员路径。
    WgCmd -Command "deop DevPlayer" | Out-Null
    Start-Sleep -Seconds 1
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    Use-Block -X 505 -Y 65 -Z 502 -Face "up"
    Assert (Wait-ChatAfterMarker -Marker $marker -Pattern "This chest is protected") "T4.2 告示牌锁定的箱子被拒绝打开"
    WgCmd -Command "op DevPlayer" | Out-Null
    Start-Sleep -Seconds 1
    Set-WorldConfigText $originalConfig
    WgCmd -Command "wg reload" | Out-Null
    Start-Sleep -Seconds 2

    Write-Host "== T4.3 区域棒 =="
    Teleport-Player -X 505 -Y 64 -Z 505
    WgCmd -Command "item replace entity DevPlayer hotbar.0 with minecraft:leather" | Out-Null
    [void](Rpc -Method "inventory.selectHotbar" -Params @{ slot = 0 } -Role "Client")
    Start-Sleep -Milliseconds 400
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    Use-Block -X 505 -Y 64 -Z 504 -Face "up"
    Assert (Wait-ChatAfterMarker -Marker $marker -Pattern "Can you build\?") "T4.3 区域棒显示可建造状态"

    Write-Host "== T4.4 /wg 杂项命令 =="
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    WgCmd -Command "god DevPlayer" | Out-Null
    Assert (Wait-ChatAfterMarker -Marker $marker -Pattern "God enabled by") "T4.4 god 生效"
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    WgCmd -Command "ungod DevPlayer" | Out-Null
    Assert (Wait-ChatAfterMarker -Marker $marker -Pattern "God disabled by") "T4.4 ungod 生效"
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    WgCmd -Command "heal DevPlayer" | Out-Null
    Assert (Wait-ChatAfterMarker -Marker $marker -Pattern "Healed by") "T4.4 heal 生效"
    $flush = WgCmd -Command "wg flushstates"
    Assert (((@($flush.result.output)) -join "`n") -match "Cleared all states") "T4.4 flushstates 清空会话状态"
    $running = WgCmd -Command "wg running"
    Assert (((@($running.result.output)) -join "`n") -match "no running tasks") "T4.4 running 列出空任务队列"

    Write-Host "== T4.6 /wgdebug suggest 输出格式 =="
    $suggest = WgCmd -Command "/wgdebug suggest rg |"
    $joined = (@($suggest.result.output) -join "`n")
    Assert ($joined -match "CTX awaiting=") "T4.6 suggest 输出 CTX 行"
    Assert ($joined -match "CAND ") "T4.6 suggest 输出 CAND 行"
    Assert ($joined -notmatch "worldguard\.hint") "T4.6 suggest 不含裸翻译键"

    Write-Host "== T4.5 语言回落 =="
    $marker = New-ChatMarker
    Send-ChatMarker -Marker $marker
    Me-Command "/wg version"
    [void](Wait-ChatAfterMarker -Marker $marker -Pattern "WorldGuard")
    $versionJoined = (@(Get-Chat -Limit 12) | ForEach-Object { $_.data.text }) -join "`n"
    Assert ($versionJoined -match "WorldGuard \(unknown\)") "T4.5 版本消息为英文且无裸翻译键"
    Assert ($versionJoined -notmatch "worldguard\.(hint|message|flag)") "T4.5 未输出裸翻译键"

    Write-Host "== T4.7 翻译键自检 =="
    $checkScript = Join-Path $Root "tools\i18n\check-keys.ps1"
    & powershell -NoProfile -ExecutionPolicy Bypass -File $checkScript | Out-Null
    Assert ($LASTEXITCODE -eq 0) "T4.7 check-keys.ps1 通过"

    Write-Host "== T4 清理 =="
    WgCmd -Command "ungod DevPlayer" | Out-Null
    WgCmd -Command "rg remove -w world wgt12" | Out-Null
    WgCmd -Command "item replace entity DevPlayer hotbar.0 with minecraft:air" | Out-Null
    WgCmd -Command "gamemode survival DevPlayer" | Out-Null
    WgCmd -Command "heal DevPlayer" | Out-Null
    Clear-Box -X1 496 -Y1 64 -Z1 496 -X2 516 -Y2 70 -Z2 516
    Clear-Box -X1 496 -Y1 63 -Z1 496 -X2 516 -Y2 63 -Z2 516
    WgCmd -Command "setblock 505 65 502 minecraft:air" | Out-Null
    WgCmd -Command "setblock 505 64 502 minecraft:air" | Out-Null
    Teleport-Player -X 400 -Y 64 -Z 400
    Start-Sleep -Milliseconds 500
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

function CliScreen {
    (Rpc -Method "screen.get" -Role "Client").result
}

function CliWidgets {
    (Rpc -Method "ui.widgets" -Role "Client").result
}

function CliClick {
    # 桥只接受 widget（id 或 label），不接受坐标与 label 字段名。
    param([Parameter(Mandatory = $true)][string]$Target)
    Rpc -Method "ui.click" -Params @{ widget = $Target } -Role "Client"
}

function Wait-ScreenTitle {
    param([string]$Title, [int]$TimeoutSec = 6)
    for ($i = 0; $i -lt ($TimeoutSec * 4); $i++) {
        $screen = CliScreen
        if ($screen.screen -ne "none" -and $screen.title -eq $Title) { return $true }
        Start-Sleep -Milliseconds 250
    }
    return $false
}

function Wait-WidgetState {
    param([string]$Text, [bool]$Active, [int]$TimeoutSec = 6)
    for ($i = 0; $i -lt ($TimeoutSec * 4); $i++) {
        $buttons = @((CliWidgets).widgets | Where-Object { $_.type -eq "button" -and $_.text -eq $Text })
        if ($buttons.Count -eq 1 -and $buttons[0].active -eq $Active) { return $true }
        Start-Sleep -Milliseconds 250
    }
    return $false
}

function Invoke-T5 {
    if (-not (Require-PlayerOnline "T5")) { return }
    Protect-TestPlayer
    WgCmd "gamemode survival DevPlayer" | Out-Null
    WgCmd "tp DevPlayer 505 64 505" | Out-Null
    Start-Sleep -Milliseconds 600
    WgCmd "op DevPlayer" | Out-Null
    Rpc -Method "screen.close" -Params @{} -Role "Client" | Out-Null
    Start-Sleep -Milliseconds 400

    # T5.1 客户端命令打开界面
    Me-Command "/wggui"
    Assert (Wait-ScreenTitle -Title "Regions") "T5.1 /wggui 打开区域列表界面"
    Assert ((CliScreen).screen -ne "none") "T5.1 界面处于打开状态"

    # T5.2 列表与按钮（等首包到达、列表自动选中第一项）
    Assert (Wait-WidgetState -Text "Define" -Active $true) "T5.2 列表界面出现『Define』按钮"
    Assert (Wait-WidgetState -Text "Edit" -Active $true) "T5.2 默认选中第一个区域（Edit 按钮可用）"
    Assert ((@((CliWidgets).widgets | Where-Object { $_.type -eq "text_field" })).Count -ge 1) "T5.2 搜索框存在"

    # T5.3 设置界面、页签与 flag 选择器
    CliClick -Target "Edit" | Out-Null
    Assert (Wait-ScreenTitle -Title "Region settings") "T5.3 打开区域设置界面"
    $tabs = @((CliWidgets).widgets | Where-Object { $_.text -in @("Details", "Members", "Flags") })
    Assert ($tabs.Count -eq 3) "T5.3 三个页签存在"
    CliClick -Target "Flags" | Out-Null
    Start-Sleep -Milliseconds 600
    $flagFields = @((CliWidgets).widgets | Where-Object { $_.type -eq "text_field" })
    Assert ($flagFields.Count -ge 2) "T5.3 Flag 页有名称与值两个输入框"
    CliClick -Target "..." | Out-Null
    Assert (Wait-ScreenTitle -Title "Available flags") "T5.3 打开 flag 选择器"
    CliClick -Target "Cancel" | Out-Null
    Assert (Wait-ScreenTitle -Title "Region settings") "T5.3 取消后返回设置界面"

    # T5.5 权限不足时『定义』按钮禁用
    Rpc -Method "screen.close" -Params @{} -Role "Client" | Out-Null
    WgCmd "deop DevPlayer" | Out-Null
    Start-Sleep -Seconds 3
    Me-Command "/wggui"
    Wait-ScreenTitle -Title "Regions" | Out-Null
    Assert (Wait-WidgetState -Text "Define" -Active $false) "T5.5 非 OP 时『定义』按钮禁用"
    WgCmd "op DevPlayer" | Out-Null
    Rpc -Method "screen.close" -Params @{} -Role "Client" | Out-Null
    Start-Sleep -Milliseconds 400
}
if ($T5) {
    Invoke-T5
    Report-Result "T5"
    exit 0
}
if ($T3w) {
    Invoke-T3w
    Report-Result "T3w"
    exit 0
}

if ($T4) {
    Invoke-T4
    Report-Result "T4"
    exit 0
}

if ($T3s) {
    Invoke-T3s
    Report-Result "T3s"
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

Write-Host "Nothing to do. Pass -T0, -T1, -T2, -T1x, -T2x, -T3, -T3w, -T3s, -T4, -T5 or -Cmd <command>."
