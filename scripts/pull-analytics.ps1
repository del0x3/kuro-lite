param(
    [string]$Serial,
    [string]$Date = (Get-Date -Format "yyyy-MM-dd")
)

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $PSScriptRoot
$adbCmd = Get-Command adb -ErrorAction SilentlyContinue
$adb = if ($adbCmd) { $adbCmd.Source } else { Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe" }
if (-not (Test-Path $adb)) { throw "adb не найден." }

$adbArgs = if ($Serial) { @("-s", $Serial) } else { @() }
$stamp = Get-Date -Format "yyyy-MM-dd_HHmmss"
$outDir = Join-Path $RepoRoot "analytics-export\$stamp"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$files = (& $adb @adbArgs shell "run-as com.kuro.lite ls files/telemetry" 2>$null) -split "\r?\n" |
    Where-Object { $_ -and $_ -notmatch "^ls:" }

if (-not $files) {
    Write-Host "Нет файлов телеметрии на устройстве." -ForegroundColor Yellow
    exit 0
}

foreach ($f in $files) {
    $name = $f.Trim()
    if (-not $name) { continue }
    $content = & $adb @adbArgs shell "run-as com.kuro.lite cat files/telemetry/$name"
    $content | Out-File -FilePath (Join-Path $outDir $name) -Encoding utf8
}

Write-Host "Выгружено $($files.Count) файлов в: $outDir" -ForegroundColor Green

$summaryFile = Join-Path $outDir "daily_summary_$Date.json"
if (Test-Path $summaryFile) {
    Write-Host "`n--- Сводка за $Date ---" -ForegroundColor Cyan
    Get-Content $summaryFile
}
