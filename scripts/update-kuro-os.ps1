param(
    [string]$Serial,
    [switch]$SkipBuild,
    [string]$LauncherRepo = "..\kuro-launcher"
)

$ErrorActionPreference = "Stop"
$LiteRoot = Split-Path -Parent $PSScriptRoot
$LauncherRoot = [System.IO.Path]::GetFullPath((Join-Path $LiteRoot $LauncherRepo))

function Resolve-Adb {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $sdkAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $sdkAdb) { return $sdkAdb }
    throw "adb не найден. Добавьте Android SDK platform-tools в PATH."
}

$adb = Resolve-Adb
$adbArgs = if ($Serial) { @("-s", $Serial) } else { @() }

$devices = & $adb @adbArgs devices | Select-String -Pattern "^\S+\s+device$"
if (-not $devices) {
    throw "Нет подключённого ADB-устройства в состоянии 'device'. Подключите USB или Wireless ADB (-Serial ip:port)."
}

if (-not (Test-Path $LauncherRoot)) {
    throw "Репозиторий KURO Launcher не найден по пути: $LauncherRoot"
}

if (-not $SkipBuild) {
    Write-Host "[1/6] Сборка KURO Lite..." -ForegroundColor Cyan
    Push-Location $LiteRoot
    try {
        & ".\gradlew.bat" :app:assembleDebug --console=plain
        if ($LASTEXITCODE -ne 0) { throw "Сборка KURO Lite завершилась с ошибкой." }
    } finally {
        Pop-Location
    }

    Write-Host "[2/6] Сборка KURO Launcher..." -ForegroundColor Cyan
    Push-Location $LauncherRoot
    try {
        & ".\gradlew.bat" :app:assembleDebug --console=plain
        if ($LASTEXITCODE -ne 0) { throw "Сборка KURO Launcher завершилась с ошибкой." }
    } finally {
        Pop-Location
    }
} else {
    Write-Host "[1-2/6] Пропуск сборки (-SkipBuild)..." -ForegroundColor Yellow
}

$liteApk = Join-Path $LiteRoot "app\build\outputs\apk\debug\app-debug.apk"
$launcherApk = Join-Path $LauncherRoot "app\build\outputs\apk\debug\app-debug.apk"
if (-not (Test-Path $liteApk)) { throw "APK KURO Lite не найден: $liteApk" }
if (-not (Test-Path $launcherApk)) { throw "APK KURO Launcher не найден: $launcherApk" }

Write-Host "[3/6] Установка обоих APK поверх без потери данных..." -ForegroundColor Cyan
& $adb @adbArgs install -r $liteApk
if ($LASTEXITCODE -ne 0) { throw "Ошибка установки KURO Lite." }
& $adb @adbArgs install -r $launcherApk
if ($LASTEXITCODE -ne 0) { throw "Ошибка установки KURO Launcher." }

Write-Host "[4/6] Выдача разрешений, ролей HOME/BROWSER и Doze whitelist..." -ForegroundColor Cyan
foreach ($perm in @("android.permission.CAMERA", "android.permission.POST_NOTIFICATIONS", "android.permission.WRITE_SECURE_SETTINGS", "android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION")) {
    & $adb @adbArgs shell pm grant com.kuro.lite $perm 2>$null | Out-Null
}
foreach ($op in @("GET_USAGE_STATS", "WRITE_SETTINGS", "SCHEDULE_EXACT_ALARM", "SYSTEM_ALERT_WINDOW", "ACCESS_RESTRICTED_SETTINGS")) {
    & $adb @adbArgs shell appops set com.kuro.lite $op allow 2>$null | Out-Null
}
& $adb @adbArgs shell cmd notification allow_listener com.kuro.lite/com.kuro.lite.KuroNotificationListenerService 2>$null | Out-Null
& $adb @adbArgs shell dumpsys deviceidle whitelist +com.kuro.lite | Out-Null
& $adb @adbArgs shell dumpsys deviceidle whitelist +com.kuro.launcher | Out-Null
& $adb @adbArgs shell cmd role add-role-holder --user 0 android.app.role.BROWSER com.kuro.lite | Out-Null
& $adb @adbArgs shell cmd role add-role-holder --user 0 android.app.role.HOME com.kuro.launcher | Out-Null

Write-Host "[5/6] Включение KuroAccessibilityService и параметров жестов One UI..." -ForegroundColor Cyan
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

& $adb @adbArgs shell settings put global window_animation_scale 0.5
& $adb @adbArgs shell settings put global transition_animation_scale 0.5
& $adb @adbArgs shell settings put global animator_duration_scale 0.5
& $adb @adbArgs shell settings put global navigationbar_switch_apps_when_hint_hidden 1

Write-Host "[6/6] Применение обоев KURO Identity и проверка..." -ForegroundColor Cyan
& $adb @adbArgs shell am broadcast -n com.kuro.launcher/.KuroWallpaperReceiver -a com.kuro.launcher.action.APPLY_IDENTITY_WALLPAPERS | Out-Null
& $adb @adbArgs shell input keyevent KEYCODE_HOME | Out-Null

Write-Host "KURO OS обновлён успешно!" -ForegroundColor Green
