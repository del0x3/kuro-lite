param(
    [string]$DeviceSerial = ""
)

$ErrorActionPreference = "Stop"

$adbArgs = @()
if (-not [string]::IsNullOrWhiteSpace($DeviceSerial)) {
    $adbArgs += @("-s", $DeviceSerial)
}

$stamp = Get-Date -Format "yyyy-MM-dd_HH-mm-ss"
$exportRoot = Join-Path (Split-Path -Parent $PSScriptRoot) "analytics-export"
$outRoot = Join-Path $exportRoot $stamp
$telemetryDir = Join-Path $outRoot "telemetry"
New-Item -ItemType Directory -Force -Path $outRoot | Out-Null

$tarPath = Join-Path $outRoot "telemetry.tar"
$adbPrefix = if ([string]::IsNullOrWhiteSpace($DeviceSerial)) { "adb" } else { "adb -s $DeviceSerial" }
cmd /c "$adbPrefix exec-out run-as com.kuro.lite tar -cf - -C files telemetry > `"$tarPath`""
if ($LASTEXITCODE -ne 0 -or -not (Test-Path $tarPath) -or (Get-Item $tarPath).Length -eq 0) {
    throw "Failed to pull telemetry archive from device."
}

tar -xf $tarPath -C $outRoot
Remove-Item $tarPath -Force

$files = Get-ChildItem -Path $telemetryDir -File | Sort-Object Name
$manifestPath = Join-Path $outRoot "manifest.sha256"
$manifestLines = foreach ($f in $files) {
    $hash = (Get-FileHash -Path $f.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    "$hash  telemetry/$($f.Name)"
}
[System.IO.File]::WriteAllLines($manifestPath, $manifestLines, [System.Text.Encoding]::UTF8)
[System.IO.File]::WriteAllText((Join-Path $exportRoot "latest.txt"), $telemetryDir, [System.Text.Encoding]::UTF8)

Write-Host "Pulled $($files.Count) telemetry files to $telemetryDir" -ForegroundColor Green
Write-Host "SHA-256 manifest: $manifestPath" -ForegroundColor Cyan
