param(
    [switch]$SkipBuild,
    [string]$Serial
)

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $RepoRoot

function Resolve-Adb {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $sdkAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $sdkAdb) { return $sdkAdb }
    throw "adb не найден. Добавьте Android SDK platform-tools в PATH."
}

$adb = Resolve-Adb
$adbArgs = if ($Serial) { @("-s", $Serial) } else { @() }

$devices = & $adb devices | Select-String -Pattern "^\S+\s+device$"
if (-not $devices) {
    throw "Нет подключённого ADB-устройства в состоянии 'device'. Включите отладку по USB или Wireless ADB."
}

if (-not $SkipBuild) {
    Write-Host "[1/5] Сборка debug APK..." -ForegroundColor Cyan
    & ".\gradlew.bat" :app:assembleDebug --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Сборка завершилась с ошибкой." }
}

$apkPath = Join-Path $RepoRoot "app\build\outputs\apk\debug\app-debug.apk"
if (-not (Test-Path $apkPath)) {
    throw "APK не найден по пути: $apkPath"
}

Write-Host "[2/5] Безопасная установка поверх (adb install -r)..." -ForegroundColor Cyan
& $adb @adbArgs install -r $apkPath
if ($LASTEXITCODE -ne 0) { throw "Не удалось установить APK." }

Write-Host "[3/5] Выдача runtime и защищённых разрешений..." -ForegroundColor Cyan
$permissions = @(
    "android.permission.CAMERA",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.WRITE_SECURE_SETTINGS"
)
foreach ($perm in $permissions) {
    & $adb @adbArgs shell pm grant com.kuro.lite $perm 2>$null | Out-Null
}
& $adb @adbArgs shell appops set com.kuro.lite GET_USAGE_STATS allow
& $adb @adbArgs shell appops set com.kuro.lite WRITE_SETTINGS allow
& $adb @adbArgs shell appops set com.kuro.lite SCHEDULE_EXACT_ALARM allow
& $adb @adbArgs shell appops set com.kuro.lite SYSTEM_ALERT_WINDOW allow
& $adb @adbArgs shell dumpsys deviceidle whitelist +com.kuro.lite | Out-Null
& $adb @adbArgs shell cmd role add-role-holder --user 0 android.app.role.BROWSER com.kuro.lite | Out-Null

Write-Host "[4/5] Активация AccessibilityService (сохраняя остальные службы)..." -ForegroundColor Cyan
$targetService = "com.kuro.lite/com.kuro.lite.KuroAccessibilityService"
$currentServices = (& $adb @adbArgs shell settings get secure enabled_accessibility_services).Trim()
if ([string]::IsNullOrWhiteSpace($currentServices) -or $currentServices -eq "null") {
    $nextServices = $targetService
} else {
    $parts = $currentServices -split ":" | Where-Object { $_ -and $_ -ne "null" }
    if ($parts -notcontains $targetService) { $parts += $targetService }
    $nextServices = ($parts | Select-Object -Unique) -join ":"
}
& $adb @adbArgs shell settings put secure enabled_accessibility_services $nextServices
& $adb @adbArgs shell settings put secure accessibility_enabled 1

Write-Host "[5/5] Инициализация Private DNS (CleanBrowsing Adult Filter + Adaptive Network)..." -ForegroundColor Cyan
& $adb @adbArgs shell settings put global private_dns_mode hostname
& $adb @adbArgs shell settings put global private_dns_specifier adult-filter-dns.cleanbrowsing.org

Write-Host "Готово! Запускаю KURO Lite..." -ForegroundColor Green
& $adb @adbArgs shell am start -n com.kuro.lite/com.kuro.lite.MainActivity | Out-Null
