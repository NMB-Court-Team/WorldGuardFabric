# 检查区域标志和配置键是否参与判定。
#
# 扫描 src/main 的 Java 与 Kotlin，得到当前未接线集合，再减去同目录
# wiring-inventory.tsv 的两列。余集非空时退出码为 1。清单内尚未接线的条目不失败。
#
# 用法：
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools/wiring/check-wiring.ps1 [-Root <项目根目录>]
# 退出码：0 = 余集为空。1 = 余集非空；或 src/main、清单、Flags.java、四个配置类缺失；
# 或清单表头、行列、列值不合法，或清单没有条目；或 Flags.java 没有 register 常量，某个常量没有名称字符串。
#
# 清单是 UTF-8 制表符分隔文件。第一行表头为「条目」「列」。
# 「列」只接受「待接线」或「明确不支持」。以 # 开头的行忽略。
# 「条目」与余集使用同一字符串：标志写 register 实参里的名称，例如 vehicle-place，不写常量名；
# 配置写 getBoolean、getString、getInt、getStringList 或 getProperty 读到的键。
# 赋值段里读不到键时，条目是 field: 加字段名。
# 条目开始参与判定后，从「待接线」列删除对应行。
#
# 未接线的判定与 docs/待完善项报告.md 第 6 节同一口径：
# - Flags.java 里 register 出来的常量，src/main 中没有 \bFlags.<常量>\b 时记为未接线。
#   命中若只落在 RegionProtectionListener.onSpawnEntity 或 onDestroyEntity，
#   并且游戏流程没有构造对应的 SpawnEntityEvent / DestroyEntityEvent，也记为未接线。
#   ProtectionQuery 的静默查询和 FabricDebugHandler 的调试构造不算游戏流程。
# - WorldConfiguration 的实例字段只在声明和赋值语句出现时记为未接线。赋值在 FabricWorldConfiguration。
#   summaryOnStart 日志块中的读取，以及只用于弃用警告（含该警告 else 中移除配置节）的读取，不参与判定。
# - ConfigurationManager 的实例字段同样处理。YamlConfigurationManager 是赋值位置，其中的出现不算判定读取；
#   ConfigurationManager 里只忽略字段声明。这两处以外没有读取时记为未接线。
# - 只解析、不写入字段的键不会被自动发现，要手工留在清单里。

[CmdletBinding()]
param(
    [string]$Root = ""
)

$ErrorActionPreference = "Stop"

if (-not $Root) {
    $scriptDir = $PSScriptRoot
    if (-not $scriptDir) { $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path }
    $Root = (Resolve-Path (Join-Path $scriptDir "..\..")).Path
}

$inventoryPath = Join-Path $PSScriptRoot "wiring-inventory.tsv"
$pendingColumn = "待接线"
$unsupportedColumn = "明确不支持"

function Read-Utf8Text([string]$Path) {
    if (-not (Test-Path -LiteralPath $Path)) {
        Write-Host "File not found: $Path"
        exit 1
    }
    return [System.IO.File]::ReadAllText($Path)
}

function Get-SourceFiles([string]$RootPath) {
    $src = Join-Path $RootPath "src\main"
    if (-not (Test-Path -LiteralPath $src)) {
        Write-Host "Source directory not found: $src"
        exit 1
    }
    $list = New-Object System.Collections.Generic.List[object]
    Get-ChildItem -LiteralPath $src -Recurse -File -Include *.java, *.kt | ForEach-Object {
        $list.Add([pscustomobject]@{
            FullName = $_.FullName
            Rel = $_.FullName.Substring($RootPath.Length).TrimStart('\', '/')
            Text = [System.IO.File]::ReadAllText($_.FullName)
        })
    }
    return $list
}

# 跳过字符串、字符字面量和注释，返回与 $Open 配对的闭合下标。$OpenIndex 指向开括号。
function Get-BalancedEnd([string]$Text, [int]$OpenIndex, [char]$Open, [char]$Close) {
    $depth = 1
    $i = $OpenIndex + 1
    $n = $Text.Length
    while ($i -lt $n) {
        $c = $Text[$i]
        if ($c -eq '/' -and ($i + 1) -lt $n -and $Text[$i + 1] -eq '/') {
            $i = $Text.IndexOf("`n", $i)
            if ($i -lt 0) { return -1 }
            $i++
            continue
        }
        if ($c -eq '/' -and ($i + 1) -lt $n -and $Text[$i + 1] -eq '*') {
            $i = $Text.IndexOf("*/", $i + 2)
            if ($i -lt 0) { return -1 }
            $i += 2
            continue
        }
        if ($c -eq '"' -or $c -eq "'") {
            $quote = $c
            $i++
            while ($i -lt $n) {
                if ($Text[$i] -eq '\') { $i += 2; continue }
                if ($Text[$i] -eq $quote) { break }
                $i++
            }
            $i++
            continue
        }
        if ($c -eq $Open) { $depth++ }
        elseif ($c -eq $Close) {
            $depth--
            if ($depth -eq 0) { return $i }
        }
        $i++
    }
    return -1
}

function Remove-Comments([string]$Text) {
    $sb = New-Object System.Text.StringBuilder
    $i = 0
    $n = $Text.Length
    while ($i -lt $n) {
        $c = $Text[$i]
        if ($c -eq '/' -and ($i + 1) -lt $n -and $Text[$i + 1] -eq '/') {
            $eol = $Text.IndexOf("`n", $i)
            if ($eol -lt 0) { break }
            [void]$sb.Append($Text.Substring($i, $eol - $i))
            $i = $eol
            continue
        }
        if ($c -eq '/' -and ($i + 1) -lt $n -and $Text[$i + 1] -eq '*') {
            $end = $Text.IndexOf("*/", $i + 2)
            if ($end -lt 0) { break }
            [void]$sb.Append(" ")
            $i = $end + 2
            continue
        }
        if ($c -eq '"' -or $c -eq "'") {
            $quote = $c
            $start = $i
            $i++
            while ($i -lt $n) {
                if ($Text[$i] -eq '\') { $i += 2; continue }
                if ($Text[$i] -eq $quote) { $i++; break }
                $i++
            }
            [void]$sb.Append($Text.Substring($start, $i - $start))
            continue
        }
        [void]$sb.Append($c)
        $i++
    }
    return $sb.ToString()
}

function Get-StatementEnd([string]$Text, [int]$EqualsIndex) {
    $depth = 0
    $i = $EqualsIndex
    $n = $Text.Length
    while ($i -lt $n) {
        $c = $Text[$i]
        if ($c -eq '/' -and ($i + 1) -lt $n -and $Text[$i + 1] -eq '/') {
            $i = $Text.IndexOf("`n", $i)
            if ($i -lt 0) { return $n - 1 }
            continue
        }
        if ($c -eq '/' -and ($i + 1) -lt $n -and $Text[$i + 1] -eq '*') {
            $i = $Text.IndexOf("*/", $i + 2)
            if ($i -lt 0) { return $n - 1 }
            $i += 2
            continue
        }
        if ($c -eq '"' -or $c -eq "'") {
            $quote = $c
            $i++
            while ($i -lt $n) {
                if ($Text[$i] -eq '\') { $i += 2; continue }
                if ($Text[$i] -eq $quote) { break }
                $i++
            }
            $i++
            continue
        }
        if ($c -eq '(') { $depth++ }
        elseif ($c -eq ')') { if ($depth -gt 0) { $depth-- } }
        elseif ($c -eq ';' -and $depth -eq 0) { return $i }
        $i++
    }
    return $n - 1
}

function Get-ConfigKeyFromText([string]$Text) {
    $match = [regex]::Match($Text, 'get(?:Boolean|String|Int|StringList|Property)\(\s*"([^"]+)"')
    if ($match.Success) { return $match.Groups[1].Value }
    return $null
}

# 赋值语句上的配置键。host-keys 这类键写在随后的 getProperty 里，和字段的 put/add 放在同一段装入代码中。
function Find-FieldConfigKey([string]$Text, [string]$FieldName) {
    $assign = [regex]::Match($Text, "\b$([regex]::Escape($FieldName))\s*=")
    if (-not $assign.Success) { return $null }
    $end = Get-StatementEnd $Text $assign.Index
    $statement = $Text.Substring($assign.Index, $end - $assign.Index + 1)
    $key = Get-ConfigKeyFromText $statement
    if ($key) { return $key }
    $rest = $Text.Substring($end + 1)
    $next = [regex]::Match($rest, '(?m)^[ \t]*(?:this\.)?[A-Za-z_][A-Za-z0-9_]*[ \t]*=')
    $span = if ($next.Success) { $rest.Substring(0, $next.Index) } else { $rest }
    if ($span -notmatch "\b$([regex]::Escape($FieldName))\b") { return $null }
    return Get-ConfigKeyFromText $span
}

function Get-InstanceFields([string]$Text) {
    $names = New-Object System.Collections.Generic.List[string]
    $rx = [regex]'(?m)^[ \t]*(?:@\w+(?:\([^)\r\n]*\))?[ \t]+)*(?:public|protected|private)[ \t]+(?!static\b)[\w.<>,? \t\[\]]+?[ \t]+(\w+)[ \t]*(?:=|;)'
    foreach ($match in $rx.Matches($Text)) {
        $names.Add($match.Groups[1].Value)
    }
    return $names
}

function Get-LineStart([string]$Text, [int]$Index) {
    $start = $Text.LastIndexOf("`n", [Math]::Max(0, $Index - 1))
    if ($start -lt 0) { return 0 }
    return $start + 1
}

function Get-LineEnd([string]$Text, [int]$Index) {
    $end = $Text.IndexOf("`n", $Index)
    if ($end -lt 0) { return $Text.Length }
    return $end
}

function Test-IndexInside([int]$Index, $Spans) {
    foreach ($span in $Spans) {
        if ($Index -ge $span.Start -and $Index -lt $span.End) { return $true }
    }
    return $false
}

# summaryOnStart 日志块内部，以及只打印弃用警告（和移除配置节）的 if。
function Get-NonJudgmentSpans([string]$Text) {
    $spans = New-Object System.Collections.Generic.List[object]
    foreach ($match in [regex]::Matches($Text, 'if\s*\(\s*summaryOnStart\s*\)')) {
        $brace = $Text.IndexOf('{', $match.Index + $match.Length)
        if ($brace -lt 0) { continue }
        $close = Get-BalancedEnd $Text $brace '{' '}'
        if ($close -lt 0) { continue }
        $spans.Add([pscustomobject]@{ Start = $brace + 1; End = $close })
    }

    $search = 0
    while ($search -lt $Text.Length) {
        $ifMatch = [regex]::Match($Text.Substring($search), 'if\s*\(')
        if (-not $ifMatch.Success) { break }
        $ifAt = $search + $ifMatch.Index
        $paren = $Text.IndexOf('(', $ifAt)
        $parenEnd = Get-BalancedEnd $Text $paren '(' ')'
        if ($parenEnd -lt 0) { break }
        $cursor = $parenEnd + 1
        while ($cursor -lt $Text.Length -and [char]::IsWhiteSpace($Text[$cursor])) { $cursor++ }
        if ($cursor -ge $Text.Length -or $Text[$cursor] -ne '{') {
            $search = $parenEnd + 1
            continue
        }
        $bodyEnd = Get-BalancedEnd $Text $cursor '{' '}'
        if ($bodyEnd -lt 0) { break }
        $body = $Text.Substring($cursor + 1, $bodyEnd - $cursor - 1)
        $statementEnd = $bodyEnd
        $elseBody = ""
        $after = $bodyEnd + 1
        while ($after -lt $Text.Length -and [char]::IsWhiteSpace($Text[$after])) { $after++ }
        if ($after + 4 -le $Text.Length -and $Text.Substring($after, 4) -eq 'else' -and ($after + 4 -ge $Text.Length -or -not [char]::IsLetterOrDigit($Text[$after + 4]))) {
            $elseAt = $after + 4
            while ($elseAt -lt $Text.Length -and [char]::IsWhiteSpace($Text[$elseAt])) { $elseAt++ }
            if ($elseAt -lt $Text.Length -and $Text[$elseAt] -eq '{') {
                $elseClose = Get-BalancedEnd $Text $elseAt '{' '}'
                if ($elseClose -ge 0) {
                    $elseBody = $Text.Substring($elseAt + 1, $elseClose - $elseAt - 1)
                    $statementEnd = $elseClose
                }
            }
        }
        $warningOnly = $body -match '(?i)deprecated|弃用' -and $body -match 'log\.warning'
        if ($warningOnly) {
            $stripped = Remove-Comments $body
            $stripped = [regex]::Replace($stripped, '"[^"\\]*(?:\\.[^"\\]*)*"', '""')
            $withoutLog = [regex]::Replace($stripped, 'log\.warning\s*\([^;]*\)\s*;', '')
            $elseOk = $true
            if ($elseBody -ne "") {
                $elseStripped = Remove-Comments $elseBody
                $elseStripped = [regex]::Replace($elseStripped, '"[^"\\]*(?:\\.[^"\\]*)*"', '""')
                $elseStripped = [regex]::Replace($elseStripped, 'log\.\w+\s*\([^;]*\)\s*;', '')
                $elseStripped = [regex]::Replace($elseStripped, '[\w.]+\s*\|=\s*removeProperty\s*\([^;]*\)\s*;', '')
                $elseStripped = [regex]::Replace($elseStripped, 'removeProperty\s*\([^;]*\)\s*;', '')
                $elseOk = [string]::IsNullOrWhiteSpace($elseStripped)
            }
            if ([string]::IsNullOrWhiteSpace($withoutLog) -and $elseOk) {
                $spans.Add([pscustomobject]@{ Start = $ifAt; End = $statementEnd + 1 })
            }
        }
        $search = $parenEnd + 1
    }
    return $spans
}

function Test-DeclarationLine([string]$Line, [string]$FieldName) {
    return $Line -match "(?m)^[ \t]*(?:@\w+(?:\([^)\r\n]*\))?[ \t]+)*(?:public|protected|private)[ \t]+(?!static\b).*\b$([regex]::Escape($FieldName))\b"
}

# 声明行、FabricWorldConfiguration 里的 field =（不含 ==），以及启动摘要 / 弃用警告里的出现，都不算判定读取。
function Test-FieldUnwired($Sources, [string]$FieldName, [string]$DeclaringRel, $NonJudgmentByRel) {
    $pattern = [regex]"\b$([regex]::Escape($FieldName))\b"
    $reads = 0
    foreach ($source in $Sources) {
        $rel = ($source.Rel -replace '\\', '/')
        foreach ($match in $pattern.Matches($source.Text)) {
            if ($rel -eq $DeclaringRel) {
                $lineStart = Get-LineStart $source.Text $match.Index
                $line = $source.Text.Substring($lineStart, (Get-LineEnd $source.Text $match.Index) - $lineStart)
                if (Test-DeclarationLine $line $FieldName) { continue }
            }
            if ($NonJudgmentByRel.ContainsKey($rel) -and (Test-IndexInside $match.Index $NonJudgmentByRel[$rel])) {
                continue
            }
            # 声明行上的初值已随声明行跳过。这里只忽略 FabricWorldConfiguration 中的装入赋值（field =，不含 ==）。
            # 声明行以外、且不在该类中的 field = 计为读取。
            if ($rel -eq 'src/main/java/com/sk89q/worldguard/fabric/FabricWorldConfiguration.java') {
                $cursor = $match.Index + $match.Length
                while ($cursor -lt $source.Text.Length -and [char]::IsWhiteSpace($source.Text[$cursor])) { $cursor++ }
                if ($cursor -lt $source.Text.Length -and $source.Text[$cursor] -eq '=' -and (($cursor + 1) -ge $source.Text.Length -or $source.Text[$cursor + 1] -ne '=')) {
                    continue
                }
            }
            $reads++
        }
    }
    return ($reads -eq 0)
}

function Get-MethodSpan([string]$Text, [string]$MethodName) {
    $match = [regex]::Match($Text, "(?m)^[ \t]*public[ \t]+void[ \t]+$([regex]::Escape($MethodName))\s*\(")
    if (-not $match.Success) { return $null }
    $brace = $Text.IndexOf('{', $match.Index)
    if ($brace -lt 0) { return $null }
    $close = Get-BalancedEnd $Text $brace '{' '}'
    if ($close -lt 0) { return $null }
    return [pscustomobject]@{ Start = $match.Index; End = $close + 1 }
}

function Test-GameDispatches($Sources, [string]$EventName) {
    $pattern = [regex]"\b$([regex]::Escape($EventName))\s*\("
    foreach ($source in $Sources) {
        $rel = ($source.Rel -replace '\\', '/')
        if ($rel -match '/ProtectionQuery\.java$') { continue }
        if ($rel -match '/FabricDebugHandler\.java$') { continue }
        if ($rel -match "/$EventName\.java$") { continue }
        if ($pattern.IsMatch((Remove-Comments $source.Text))) { return $true }
    }
    return $false
}

function Read-Inventory([string]$Path) {
    $allowed = New-Object System.Collections.Generic.HashSet[string]
    $lines = [System.IO.File]::ReadAllLines($Path)
    if ($lines.Length -eq 0) {
        Write-Host "Inventory is empty: $Path"
        exit 1
    }
    $header = $lines[0].TrimStart([char]0xFEFF)
    $columns = $header -split "`t", -1
    if ($columns.Length -lt 2 -or $columns[0] -ne '条目' -or $columns[1] -ne '列') {
        Write-Host "Inventory header must be 条目 and 列 separated by a tab: $Path"
        exit 1
    }
    for ($i = 1; $i -lt $lines.Length; $i++) {
        $line = $lines[$i]
        if ([string]::IsNullOrWhiteSpace($line)) { continue }
        if ($line.StartsWith('#')) { continue }
        $parts = $line -split "`t", -1
        if ($parts.Length -lt 2 -or [string]::IsNullOrWhiteSpace($parts[0])) {
            Write-Host "Inventory row $($i + 1) must have an entry and a column."
            exit 1
        }
        $entry = $parts[0].Trim()
        $column = $parts[1].Trim()
        if ($column -ne $pendingColumn -and $column -ne $unsupportedColumn) {
            Write-Host "Inventory row $($i + 1) has unknown column '$column'."
            exit 1
        }
        [void]$allowed.Add($entry)
    }
    if ($allowed.Count -eq 0) {
        Write-Host "Inventory has no entries: $Path"
        exit 1
    }
    return $allowed
}

$sources = Get-SourceFiles $Root
$allowed = Read-Inventory $inventoryPath

$flagsFile = $sources | Where-Object { ($_.Rel -replace '\\', '/') -eq 'src/main/java/com/sk89q/worldguard/protection/flags/Flags.java' } | Select-Object -First 1
if (-not $flagsFile) {
    Write-Host "Flags.java was not found under src/main."
    exit 1
}

$flagRx = [regex]'(?m)^[ \t]*public[ \t]+static[ \t]+final[ \t]+[\w.<>,? \t]+[ \t]+(\w+)[ \t]*=[ \t]*register\s*\('
$flagMatches = $flagRx.Matches($flagsFile.Text)
if ($flagMatches.Count -eq 0) {
    Write-Host "No register constants were found in Flags.java."
    exit 1
}

$listener = $sources | Where-Object { ($_.Rel -replace '\\', '/') -eq 'src/main/java/com/sk89q/worldguard/fabric/listener/RegionProtectionListener.java' } | Select-Object -First 1
$spawnSpan = $null
$destroySpan = $null
if ($listener) {
    $spawnSpan = Get-MethodSpan $listener.Text 'onSpawnEntity'
    $destroySpan = Get-MethodSpan $listener.Text 'onDestroyEntity'
}
$spawnDispatched = Test-GameDispatches $sources 'SpawnEntityEvent'
$destroyDispatched = Test-GameDispatches $sources 'DestroyEntityEvent'

$unwired = New-Object System.Collections.Generic.List[string]
foreach ($flagMatch in $flagMatches) {
    $constName = $flagMatch.Groups[1].Value
    $nameMatch = [regex]::Match($flagsFile.Text.Substring($flagMatch.Index), '"([^"]+)"')
    if (-not $nameMatch.Success) {
        Write-Host "Flag constant $constName has no name string."
        exit 1
    }
    $flagName = $nameMatch.Groups[1].Value
    $useRx = [regex]"\bFlags\.$([regex]::Escape($constName))\b"
    $live = 0
    foreach ($source in $sources) {
        $rel = ($source.Rel -replace '\\', '/')
        foreach ($use in $useRx.Matches($source.Text)) {
            $dead = $false
            if ($listener -and $source.FullName -eq $listener.FullName) {
                if (-not $spawnDispatched -and $spawnSpan -and $use.Index -ge $spawnSpan.Start -and $use.Index -lt $spawnSpan.End) {
                    $dead = $true
                }
                if (-not $destroyDispatched -and $destroySpan -and $use.Index -ge $destroySpan.Start -and $use.Index -lt $destroySpan.End) {
                    $dead = $true
                }
            }
            if (-not $dead) { $live++ }
        }
    }
    if ($live -eq 0) { $unwired.Add($flagName) }
}

$worldConfigRel = 'src/main/java/com/sk89q/worldguard/config/WorldConfiguration.java'
$fabricConfigRel = 'src/main/java/com/sk89q/worldguard/fabric/FabricWorldConfiguration.java'
$managerRel = 'src/main/java/com/sk89q/worldguard/config/ConfigurationManager.java'
$yamlRel = 'src/main/java/com/sk89q/worldguard/config/YamlConfigurationManager.java'

$worldFile = $sources | Where-Object { ($_.Rel -replace '\\', '/') -eq $worldConfigRel } | Select-Object -First 1
$fabricFile = $sources | Where-Object { ($_.Rel -replace '\\', '/') -eq $fabricConfigRel } | Select-Object -First 1
$managerFile = $sources | Where-Object { ($_.Rel -replace '\\', '/') -eq $managerRel } | Select-Object -First 1
$yamlFile = $sources | Where-Object { ($_.Rel -replace '\\', '/') -eq $yamlRel } | Select-Object -First 1
if (-not $worldFile -or -not $fabricFile -or -not $managerFile -or -not $yamlFile) {
    Write-Host "WorldConfiguration, FabricWorldConfiguration, ConfigurationManager, or YamlConfigurationManager was not found."
    exit 1
}

$nonJudgment = @{}
$nonJudgment[$fabricConfigRel] = Get-NonJudgmentSpans $fabricFile.Text

foreach ($field in (Get-InstanceFields $worldFile.Text)) {
    $unwiredField = Test-FieldUnwired $sources $field $worldConfigRel $nonJudgment
    if (-not $unwiredField) { continue }
    $key = Find-FieldConfigKey $fabricFile.Text $field
    if (-not $key) { $key = "field:$field" }
    $unwired.Add($key)
}

foreach ($field in (Get-InstanceFields $managerFile.Text)) {
    $pattern = [regex]"\b$([regex]::Escape($field))\b"
    $reads = 0
    foreach ($source in $sources) {
        $rel = ($source.Rel -replace '\\', '/')
        if ($rel -eq $yamlRel) { continue }
        foreach ($match in $pattern.Matches($source.Text)) {
            if ($rel -eq $managerRel) {
                $line = $source.Text.Substring((Get-LineStart $source.Text $match.Index), (Get-LineEnd $source.Text $match.Index) - (Get-LineStart $source.Text $match.Index))
                if (Test-DeclarationLine $line $field) { continue }
            }
            $reads++
        }
    }
    if ($reads -ne 0) { continue }
    $key = Find-FieldConfigKey $yamlFile.Text $field
    if (-not $key) { $key = "field:$field" }
    $unwired.Add($key)
}

$remainder = @($unwired | Where-Object { -not $allowed.Contains($_) } | Sort-Object -Unique)
$detected = @($unwired | Sort-Object -Unique)
$notDetected = @($allowed | Where-Object { $detected -notcontains $_ } | Sort-Object)

Write-Host ("Registered flags: {0}; unwired entries: {1}; inventory: {2}; remainder: {3}" -f $flagMatches.Count, $detected.Count, $allowed.Count, $remainder.Count)

if ($notDetected.Count -gt 0) {
    Write-Host "Inventory entries not detected as unwired (allowed):"
    $notDetected | ForEach-Object { Write-Host "  - $_" }
}

if ($remainder.Count -gt 0) {
    Write-Host "Unwired entries missing from the inventory:"
    $remainder | ForEach-Object { Write-Host "  - $_" }
    exit 1
}

Write-Host "No unwired flags or config keys outside the inventory."
exit 0
