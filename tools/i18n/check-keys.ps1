# 校验 en_us.json 与源码里引用的翻译键是否一致。
# 用法：pwsh tools/i18n/check-keys.ps1 [-Root <项目根目录>]
# 退出码：0 = 引用键都有定义（未使用的键只提示）；1 = 有引用键缺失或语言文件无法解析。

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

$langFile = Join-Path $Root "src/main/resources/assets/worldguardfabric/lang/en_us.json"
if (-not (Test-Path $langFile)) {
    Write-Error "Language file not found: $langFile"
    exit 1
}

try {
    $lang = Get-Content -Raw -Encoding UTF8 $langFile | ConvertFrom-Json
} catch {
    Write-Error "Failed to parse $langFile : $($_.Exception.Message)"
    exit 1
}

$defined = @($lang.PSObject.Properties.Name | Sort-Object)
if ($defined.Count -eq 0) {
    Write-Error "Language file contains no keys: $langFile"
    exit 1
}

# 只扫描本项目自己写的代码：上游 core（src/main/java/com/sk89q/worldguard 下非 fabric 子包）
# 里的 worldguard.* 字符串是权限节点与包名，不是翻译键，必须排除。
$sourceFiles = Get-ChildItem -Recurse -File (Join-Path $Root "src") -Include *.kt, *.java | Where-Object {
    $relative = $_.FullName.Substring($Root.Length).Replace('/', '\')
    if ($relative -match '\\src\\main\\java\\com\\sk89q\\worldguard\\' -and $relative -notmatch '\\fabric\\') {
        return $false
    }
    return $true
}

# 本项目自有翻译键的命名空间。用白名单前缀而不是「所有 worldguard.* 字符串」，
# 否则权限节点（worldguard.region.define、worldguard.chest-protection.override 等）
# 与包名（worldguard.protection.flags 等）都会被误判成缺失的翻译键。
$keyPrefixes = @(
    'worldguard.hint.',
    'worldguard.message.',
    'worldguard.gui.',
    'worldguard.weather.',
    'worldguard.flag.value.',
    'worldguard.flag.boolean.',
    'worldguard.region.group.'
)
$escaped = ($keyPrefixes | ForEach-Object { [regex]::Escape($_) }) -join '|'
$pattern = '"(?:' + $escaped + ')[a-z0-9_.]+"'
$referenced = New-Object System.Collections.Generic.HashSet[string]
foreach ($file in $sourceFiles) {
    $text = Get-Content -Raw -Encoding UTF8 $file.FullName
    foreach ($match in [regex]::Matches($text, $pattern)) {
        [void]$referenced.Add($match.Value.Trim('"'))
    }
}

$missing = @($referenced | Where-Object { $defined -notcontains $_ } | Sort-Object)
$unused = @($defined | Where-Object { -not $referenced.Contains($_) })

Write-Host ("Defined keys: {0}; referenced keys: {1}" -f $defined.Count, $referenced.Count)

if ($unused.Count -gt 0) {
    Write-Host "Keys defined but not referenced yet (informational):"
    $unused | ForEach-Object { Write-Host "  - $_" }
}

if ($missing.Count -gt 0) {
    Write-Warning "Referenced keys missing from en_us.json:"
    $missing | ForEach-Object { Write-Warning "  - $_" }
    exit 1
}

Write-Host "All referenced keys are defined."
exit 0
