# mcpfabric 驱动脚本（docs/实现计划.md §8.3）。
# 用法：
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T0              # T0 冒烟：桥可用 + 模组已加载
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T1              # T1 命令与补全
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T2              # T2 区域生命周期与文件同构
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T1x             # T1 补充用例（别名/词法/配置默认值）
#   powershell -NoProfile -File tools/mcpfabric/wgtest.ps1 -T2x             # T2 补充用例（redefine/select/teleport/成员/分页/父子/save-load）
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
    [switch]$T2x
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

if ($Cmd) {
    if ($Role -eq "Server") {
        WgCmd -Command $Cmd | ConvertTo-Json -Depth 8
    } else {
        WgMe -Command $Cmd | ConvertTo-Json -Depth 8
    }
    exit 0
}

Write-Host "Nothing to do. Pass -T0, -T1, -T2, -T1x, -T2x or -Cmd <command>."
