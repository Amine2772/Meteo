param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^\d+\.\d+\.\d+$')]
    [string]$Version,

    [Parameter(Mandatory = $true)]
    [ValidateRange(1, 999999)]
    [int]$Build,

    [switch]$CheckOnly
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Read-Utf8([string]$Path) {
    return [System.IO.File]::ReadAllText($Path, $utf8NoBom)
}

function Write-Utf8([string]$Path, [string]$Content) {
    [System.IO.File]::WriteAllText($Path, $Content, $utf8NoBom)
}

function Update-FileRegex {
    param(
        [string]$RelativePath,
        [array]$Replacements
    )
    $fullPath = Join-Path $repoRoot $RelativePath
    if (-not (Test-Path $fullPath)) {
        throw "Fichier introuvable : $fullPath"
    }
    $original = Read-Utf8 $fullPath
    $updated = $original
    foreach ($rep in $Replacements) {
        $pattern = $rep.Pattern
        $value = $rep.Value
        if ($updated -notmatch $pattern) {
            throw "Pattern non trouvé dans $RelativePath : $pattern"
        }
        $updated = [regex]::Replace($updated, $pattern, $value)
    }
    if ($CheckOnly) {
        if ($updated -ne $original) {
            Write-Error "DESYNC : $RelativePath n'est pas aligné sur v$Version (Build $Build)"
            return $false
        }
        Write-Host "OK     : $RelativePath" -ForegroundColor Green
        return $true
    }
    if ($updated -ne $original) {
        Write-Utf8 $fullPath $updated
        Write-Host "UPDATED: $RelativePath -> v$Version (Build $Build)" -ForegroundColor Cyan
    } else {
        Write-Host "UNCHANGED: $RelativePath" -ForegroundColor DarkGray
    }
    return $true
}

$allOk = $true

$allOk = (Update-FileRegex 'app/build.gradle.kts' @(
    @{ Pattern = 'versionCode\s*=\s*\d+'; Value = "versionCode = $Build" },
    @{ Pattern = 'versionName\s*=\s*"\d+\.\d+\.\d+"'; Value = "versionName = `"$Version`"" }
)) -and $allOk

$allOk = (Update-FileRegex '.github/workflows/release-apk.yml' @(
    @{ Pattern = "default:\s*'v\d+\.\d+\.\d+'"; Value = "default: 'v$Version'" }
)) -and $allOk

$allOk = (Update-FileRegex 'README.md' @(
    @{ Pattern = 'Version-\d+\.\d+\.\d+%20\(Build%20\d+\)'; Value = "Version-$Version%20(Build%20$Build)" }
)) -and $allOk

$allOk = (Update-FileRegex 'SECURITY.md' @(
    @{ Pattern = '\|\s*`<\s*\d+\.\d+\.\d+`\s*\|'; Value = "| ``< $Version`` |" },
    @{ Pattern = '\(ex\.\s*`\d+\.\d+\.\d+`\)'; Value = "(ex. ``$Version``)" }
)) -and $allOk

$allOk = (Update-FileRegex 'PRIVACY_POLICY.md' @(
    @{ Pattern = '—\s*v\d+\.\d+\.\d+\)'; Value = "— v$Version)" }
)) -and $allOk

$allOk = (Update-FileRegex 'privacy-policy.html' @(
    @{ Pattern = 'Météo Méru • v\d+\.\d+\.\d+'; Value = "Météo Méru • v$Version" }
)) -and $allOk

# Verify AppVersionInfo.kt matches Version & Build as the first releaseHistory entry
$appVerPath = Join-Path $repoRoot 'app/src/main/java/fr/meteomeru/app/data/model/AppVersionInfo.kt'
$appVerText = Read-Utf8 $appVerPath
$firstVersionMatch = [regex]::Match($appVerText, 'version\s*=\s*"(\d+\.\d+\.\d+)"')
$firstBuildMatch = [regex]::Match($appVerText, 'buildNumber\s*=\s*(\d+)')

if (-not $firstVersionMatch.Success -or -not $firstBuildMatch.Success) {
    Write-Error "Impossible de lire la première entrée releaseHistory dans AppVersionInfo.kt"
    $allOk = $false
} else {
    $actualVer = $firstVersionMatch.Groups[1].Value
    $actualBuild = [int]$firstBuildMatch.Groups[1].Value
    if ($actualVer -ne $Version -or $actualBuild -ne $Build) {
        Write-Error "AppVersionInfo.kt désaligné : trouvé v$actualVer (Build $actualBuild), attendu v$Version (Build $Build)"
        $allOk = $false
    } else {
        Write-Host "OK     : AppVersionInfo.kt (v$actualVer / Build $actualBuild)" -ForegroundColor Green
    }
}

if (-not $allOk) {
    exit 1
}
Write-Host "Validation version v$Version (Build $Build) : OK" -ForegroundColor Green
