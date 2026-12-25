param(
    [switch]$Test,
    [switch]$Assemble,
    [switch]$Full
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$failures = New-Object System.Collections.Generic.List[string]

function Add-Failure([string]$Message) {
    $failures.Add($Message)
    Write-Host "FAIL   : $Message" -ForegroundColor Red
}

function Write-Ok([string]$Message) {
    Write-Host "OK     : $Message" -ForegroundColor Green
}

function Read-Utf8([string]$Path) {
    return [System.IO.File]::ReadAllText($Path, $utf8NoBom)
}

function Strip-KotlinComments([string]$Source) {
    # Remove block comments /* ... */ then line comments // ...
    $noBlock = [regex]::Replace($Source, '(?s)/\*.*?\*/', '')
    return [regex]::Replace($noBlock, '//[^\r\n]*', '')
}

Write-Host "=== Météo Méru Preflight Checks ===" -ForegroundColor Cyan

# 1. Version alignment check (delegated to scripts/bump-version.ps1 -CheckOnly)
try {
    $appGradle = Read-Utf8 (Join-Path $repoRoot 'app/build.gradle.kts')
    $verMatch = [regex]::Match($appGradle, 'versionName\s*=\s*"(\d+\.\d+\.\d+)"')
    $codeMatch = [regex]::Match($appGradle, 'versionCode\s*=\s*(\d+)')
    if (-not $verMatch.Success -or -not $codeMatch.Success) {
        Add-Failure "Impossible d'extraire versionName/versionCode depuis app/build.gradle.kts"
    } else {
        $ver = $verMatch.Groups[1].Value
        $build = [int]$codeMatch.Groups[1].Value
        $bumpScript = Join-Path $PSScriptRoot 'bump-version.ps1'
        $bumpOutput = & powershell -NoProfile -ExecutionPolicy Bypass -File $bumpScript -Version $ver -Build $build -CheckOnly
        $bumpExit = $LASTEXITCODE
        $bumpOutput | ForEach-Object { Write-Host $_ }
        if ($bumpExit -ne 0) {
            Add-Failure "bump-version.ps1 -CheckOnly a échoué pour v$ver (Build $build)"
        } else {
            Write-Ok "Alignement de version v$ver (Build $build)"
        }
    }
} catch {
    Add-Failure "Vérification de version : $($_.Exception.Message)"
}

# 2. Secret & git hygiene check
try {
    $forbiddenPattern = '(^|/)my-upload-key\.jks$|\.jks$|\.keystore$|(^|/)local\.properties$|(^|/)\.env$'
    $tracked = @(& git -C $repoRoot ls-files 2>$null)
    $staged = @(& git -C $repoRoot diff --cached --name-only 2>$null)
    $allChecked = ($tracked + $staged) | Sort-Object -Unique
    $secretHits = @($allChecked | Where-Object { $_ -and ($_ -match $forbiddenPattern) })
    if ($secretHits.Count -gt 0) {
        Add-Failure "Fichiers sensibles suivis ou stagés dans Git : $($secretHits -join ', ')"
    } else {
        Write-Ok "Aucun secret / keystore / local.properties suivi ou stagé dans Git"
    }
} catch {
    Add-Failure "Vérification Git/secrets : $($_.Exception.Message)"
}

# Collect source & test files
$mainDir = Join-Path $repoRoot 'app/src/main'
$testDir = Join-Path $repoRoot 'app/src/test'
$mainKtFiles = @(Get-ChildItem -Path $mainDir -Recurse -Filter *.kt -File)
$testKtFiles = @(Get-ChildItem -Path $testDir -Recurse -Filter *.kt -File)

# 3. Compose .semantics { ... } guard (no @Composable tr/term/isExpertTerminology calls inside)
$semanticsHits = New-Object System.Collections.Generic.List[string]
foreach ($file in $mainKtFiles) {
    $raw = Read-Utf8 $file.FullName
    if ($raw -notmatch '\.semantics\s*\{') { continue }
    $clean = Strip-KotlinComments $raw
    $rel = $file.FullName.Substring($repoRoot.Length + 1)
    $matches = [regex]::Matches($clean, '\.semantics\s*\{')
    foreach ($m in $matches) {
        $start = $m.Index + $m.Length - 1
        $depth = 0
        $end = $clean.Length - 1
        for ($i = $start; $i -lt $clean.Length; $i++) {
            $ch = $clean[$i]
            if ($ch -eq '{') { $depth++ }
            elseif ($ch -eq '}') {
                $depth--
                if ($depth -eq 0) {
                    $end = $i
                    break
                }
            }
        }
        $block = $clean.Substring($start, ($end - $start + 1))
        if ($block -match '(?<!AppStrings\.)\b(tr|term|isExpertTerminology)\s*\(') {
            $semanticsHits.Add("$rel (index $($m.Index))")
        }
    }
}
if ($semanticsHits.Count -gt 0) {
    Add-Failure "Appel @Composable détecté dans .semantics { } : $($semanticsHits -join '; ')"
} else {
    Write-Ok "Aucun appel tr()/term()/isExpertTerminology() dans .semantics { }"
}

# 4. LTPO withFrameNanos pacing guard
$frameLoopHits = New-Object System.Collections.Generic.List[string]
foreach ($file in $mainKtFiles) {
    $raw = Read-Utf8 $file.FullName
    if ($raw -notmatch 'withFrameNanos') { continue }
    $clean = Strip-KotlinComments $raw
    $rel = $file.FullName.Substring($repoRoot.Length + 1)
    $whileMatches = [regex]::Matches($clean, '\bwhile\s*\(')
    foreach ($wm in $whileMatches) {
        # Find opening brace of the while loop
        $openBrace = $clean.IndexOf('{', $wm.Index + $wm.Length)
        if ($openBrace -lt 0) { continue }
        # Skip if there is a semicolon or another statement before '{' indicating braceless while
        $between = $clean.Substring($wm.Index + $wm.Length, $openBrace - ($wm.Index + $wm.Length))
        if ($between -match ';') { continue }
        $depth = 0
        $end = $clean.Length - 1
        for ($i = $openBrace; $i -lt $clean.Length; $i++) {
            $ch = $clean[$i]
            if ($ch -eq '{') { $depth++ }
            elseif ($ch -eq '}') {
                $depth--
                if ($depth -eq 0) {
                    $end = $i
                    break
                }
            }
        }
        $loopBody = $clean.Substring($openBrace, ($end - $openBrace + 1))
        if ($loopBody -match 'withFrameNanos') {
            $hasPacing = $loopBody -match '\b(delay|frameInterval|minFrameInterval|pacing|throttle|targetFrame)\w*'
            if (-not $hasPacing) {
                $frameLoopHits.Add("$rel (while @ $($wm.Index))")
            }
        }
    }
}
if ($frameLoopHits.Count -gt 0) {
    Add-Failure "Boucle while avec withFrameNanos sans pacing LTPO : $($frameLoopHits -join '; ')"
} else {
    Write-Ok "Toutes les boucles while withFrameNanos respectent le pacing LTPO"
}

# 5. DateFormatCache guard (no direct SimpleDateFormat outside DateFormatCache.kt)
$sdfHits = New-Object System.Collections.Generic.List[string]
foreach ($file in $mainKtFiles) {
    if ($file.Name -eq 'DateFormatCache.kt') { continue }
    $clean = Strip-KotlinComments (Read-Utf8 $file.FullName)
    if ($clean -match '\bSimpleDateFormat\s*\(') {
        $rel = $file.FullName.Substring($repoRoot.Length + 1)
        $sdfHits.Add($rel)
    }
}
if ($sdfHits.Count -gt 0) {
    Add-Failure "Allocation directe SimpleDateFormat( hors DateFormatCache.kt : $($sdfHits -join ', ')"
} else {
    Write-Ok "Aucune allocation directe SimpleDateFormat( hors DateFormatCache.kt"
}

# 6. Test hygiene guard (no Thread.sleep in app/src/test)
$sleepHits = New-Object System.Collections.Generic.List[string]
foreach ($file in $testKtFiles) {
    $clean = Strip-KotlinComments (Read-Utf8 $file.FullName)
    if ($clean -match '\bThread\.sleep\s*\(') {
        $rel = $file.FullName.Substring($repoRoot.Length + 1)
        $sleepHits.Add($rel)
    }
}
if ($sleepHits.Count -gt 0) {
    Add-Failure "Thread.sleep détecté dans les tests : $($sleepHits -join ', ')"
} else {
    Write-Ok "Aucun Thread.sleep dans app/src/test"
}

if ($failures.Count -gt 0) {
    Write-Host "`nPreflight statique ÉCHOUÉ ($($failures.Count) erreur(s))." -ForegroundColor Red
    exit 1
}

# Optional Gradle steps
if ($Test -or $Assemble -or $Full) {
    $jdk21 = 'C:\Program Files\Java\jdk-21.0.11'
    if ((-not $env:JAVA_HOME) -and (Test-Path $jdk21)) {
        $env:JAVA_HOME = $jdk21
        $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
    } elseif ($env:JAVA_HOME -and ($env:PATH -notlike "$env:JAVA_HOME\bin*")) {
        $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
    }

    $gradlew = Join-Path $repoRoot 'gradlew.bat'
    if (-not (Test-Path $gradlew)) {
        Write-Host "FAIL   : gradlew.bat introuvable à la racine du dépôt." -ForegroundColor Red
        exit 1
    }

    $tasks = @()
    if ($Full) {
        $tasks = @('testDebugUnitTest', 'lintVitalRelease', 'assembleRelease')
    } else {
        if ($Test) { $tasks += 'testDebugUnitTest' }
        if ($Assemble) { $tasks += 'assembleDebug' }
    }

    Write-Host "`n=== Exécution Gradle : $($tasks -join ' ') ===" -ForegroundColor Cyan
    Push-Location $repoRoot
    try {
        & $gradlew @tasks --no-daemon
        if ($LASTEXITCODE -ne 0) {
            Write-Host "`nGradle ÉCHOUÉ (code $LASTEXITCODE)." -ForegroundColor Red
            exit $LASTEXITCODE
        }
    } finally {
        Pop-Location
    }
    Write-Ok "Gradle terminé avec succès : $($tasks -join ' ')"
}

Write-Host "`nPreflight Météo Méru : OK" -ForegroundColor Green
exit 0
