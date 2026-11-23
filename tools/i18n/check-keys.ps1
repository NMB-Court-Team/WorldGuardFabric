# 校验语言文件与源码里引用的翻译键是否一致：
#   1. 源码引用的键必须在 en_us.json 里定义；
#   2. zh_cn.json 的键集合必须与 en_us.json 完全相同，且每个键的占位符数量一致。
# 用法：pwsh tools/i18n/check-keys.ps1 [-Root <项目根目录>]
# 退出码：0 = 全部校验通过（未使用的键只提示）；1 = 有键缺失、语言文件无法解析、两种语言键集合不一致或同键占位符数量不一致。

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
    'worldguard.region.group.',
    'worldguard.core.'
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

$failed = $false
if ($missing.Count -gt 0) {
    Write-Warning "Referenced keys missing from en_us.json:"
    $missing | ForEach-Object { Write-Warning "  - $_" }
    $failed = $true
}

# zh_cn.json 必须与 en_us.json 共用同一张键表：键集合一致，且同键的占位符数量一致，
# 否则中文环境下 String.format 会抛 MissingFormatArgumentException 并回落到原始模板。
$zhFile = Join-Path $Root "src/main/resources/assets/worldguardfabric/lang/zh_cn.json"
if (Test-Path $zhFile) {
    try {
        $zhLang = Get-Content -Raw -Encoding UTF8 $zhFile | ConvertFrom-Json
    } catch {
        Write-Error "Failed to parse $zhFile : $($_.Exception.Message)"
        exit 1
    }

    $zhDefined = @($zhLang.PSObject.Properties.Name | Sort-Object)
    Write-Host ("zh_cn keys: {0}" -f $zhDefined.Count)

    $missingInZh = @($defined | Where-Object { $zhDefined -notcontains $_ } | Sort-Object)
    $extraInZh = @($zhDefined | Where-Object { $defined -notcontains $_ } | Sort-Object)

    if ($missingInZh.Count -gt 0) {
        Write-Warning "Keys missing from zh_cn.json:"
        $missingInZh | ForEach-Object { Write-Warning "  - $_" }
        $failed = $true
    }
    if ($extraInZh.Count -gt 0) {
        Write-Warning "Keys only present in zh_cn.json:"
        $extraInZh | ForEach-Object { Write-Warning "  - $_" }
        $failed = $true
    }

    $placeholderMismatch = @()
    foreach ($key in $defined) {
        if ($zhDefined -notcontains $key) { continue }
        $enCount = ([regex]::Matches([string]$lang.$key, '%[0-9]*\$?[sd]')).Count
        $zhCount = ([regex]::Matches([string]$zhLang.$key, '%[0-9]*\$?[sd]')).Count
        if ($enCount -ne $zhCount) {
            $placeholderMismatch += ("{0} (en_us {1} -> zh_cn {2})" -f $key, $enCount, $zhCount)
        }
    }
    if ($placeholderMismatch.Count -gt 0) {
        Write-Warning "Placeholder count differs between en_us.json and zh_cn.json:"
        $placeholderMismatch | ForEach-Object { Write-Warning "  - $_" }
        $failed = $true
    }
} else {
    Write-Host "zh_cn.json not found; skipping cross-language checks."
}

if ($failed) { exit 1 }

Write-Host "All referenced keys are defined and both language files agree."
exit 0
