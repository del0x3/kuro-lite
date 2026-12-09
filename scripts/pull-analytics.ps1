param(
    [string]$DeviceSerial = ""
)

$ErrorActionPreference = "Stop"

$adbArgs = @()
if (-not [string]::IsNullOrWhiteSpace($DeviceSerial)) {
    $adbArgs += @("-s", $DeviceSerial)
}

$stamp = Get-Date -Format "yyyy-MM-dd_HH-mm-ss"
$outDir = Join-Path (Split-Path -Parent $PSScriptRoot) "analytics-export\$stamp"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$filesRaw = & adb @adbArgs shell "run-as com.kuro.lite ls files/telemetry/" 2>$null
if ($LASTEXITCODE -ne 0 -or -not $filesRaw) {
    Write-Host "No telemetry files found on device."
    exit 0
}

$fileNames = $filesRaw -split "\s+" | Where-Object { $_ -and ($_ -match "\.(json|jsonl)$") }
foreach ($name in $fileNames) {
    $dest = Join-Path $outDir $name
    $content = & adb @adbArgs shell "run-as com.kuro.lite cat files/telemetry/$name"
    [System.IO.File]::WriteAllText($dest, ($content -join "`n"), [System.Text.Encoding]::UTF8)
}

Write-Host "Exported $($fileNames.Count) telemetry files to $outDir"

$summaryFile = Get-ChildItem -Path $outDir -Filter "daily_summary_*.json" | Sort-Object Name -Descending | Select-Object -First 1
if ($summaryFile) {
    Write-Host "`n--- Latest Daily Summary ($($summaryFile.Name)) ---"
    Get-Content $summaryFile.FullName
}

$blockedFile = Get-ChildItem -Path $outDir -Filter "blocked_attempts_*.json" | Sort-Object Name -Descending | Select-Object -First 1
if ($blockedFile) {
    Write-Host "`n--- Latest Blocked Attempts ($($blockedFile.Name)) ---"
    Get-Content $blockedFile.FullName
}
