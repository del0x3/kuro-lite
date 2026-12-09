#!/usr/bin/env bash
set -euo pipefail

SKIP_BUILD=0
SERIAL=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --skip-build)
      SKIP_BUILD=1
      shift
      ;;
    --serial|-s)
      SERIAL="${2:-}"
      shift 2
      ;;
    *)
      echo "Использование: $0 [--skip-build] [--serial SERIAL]" >&2
      exit 1
      ;;
  esac
done

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

ADB_BIN="${ADB_BIN:-$(command -v adb || true)}"
if [[ -z "$ADB_BIN" && -n "${ANDROID_HOME:-}" && -x "$ANDROID_HOME/platform-tools/adb" ]]; then
  ADB_BIN="$ANDROID_HOME/platform-tools/adb"
fi
if [[ -z "$ADB_BIN" ]]; then
  echo "Ошибка: adb не найден. Добавьте Android SDK platform-tools в PATH." >&2
  exit 1
fi

ADB_ARGS=()
if [[ -n "$SERIAL" ]]; then
  ADB_ARGS=(-s "$SERIAL")
fi

if ! "$ADB_BIN" "${ADB_ARGS[@]}" devices | grep -qE $'\tdevice$'; then
  echo "Ошибка: нет подключённого ADB-устройства. Включите отладку по USB и подключите телефон." >&2
  exit 1
fi

if [[ "$SKIP_BUILD" -eq 0 ]]; then
  echo "[1/5] Сборка debug APK..."
  ./gradlew :app:assembleDebug --console=plain
fi

APK_PATH="$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk"
if [[ ! -f "$APK_PATH" ]]; then
  echo "Ошибка: APK не найден: $APK_PATH" >&2
  exit 1
fi

echo "[2/5] Безопасная установка поверх (adb install -r)..."
"$ADB_BIN" "${ADB_ARGS[@]}" install -r "$APK_PATH"

echo "[3/5] Выдача runtime и защищённых разрешений..."
for perm in \
  android.permission.CAMERA \
  android.permission.POST_NOTIFICATIONS \
  android.permission.WRITE_SECURE_SETTINGS; do
  "$ADB_BIN" "${ADB_ARGS[@]}" shell pm grant com.kuro.lite "$perm" >/dev/null 2>&1 || true
done
"$ADB_BIN" "${ADB_ARGS[@]}" shell appops set com.kuro.lite GET_USAGE_STATS allow
"$ADB_BIN" "${ADB_ARGS[@]}" shell appops set com.kuro.lite WRITE_SETTINGS allow
"$ADB_BIN" "${ADB_ARGS[@]}" shell appops set com.kuro.lite SCHEDULE_EXACT_ALARM allow
"$ADB_BIN" "${ADB_ARGS[@]}" shell appops set com.kuro.lite SYSTEM_ALERT_WINDOW allow
"$ADB_BIN" "${ADB_ARGS[@]}" shell dumpsys deviceidle whitelist +com.kuro.lite >/dev/null 2>&1 || true
"$ADB_BIN" "${ADB_ARGS[@]}" shell cmd role add-role-holder --user 0 android.app.role.BROWSER com.kuro.lite >/dev/null 2>&1 || true

echo "[4/5] Активация AccessibilityService (сохраняя остальные службы)..."
TARGET_SERVICE="com.kuro.lite/com.kuro.lite.KuroAccessibilityService"
CURRENT_SERVICES="$("$ADB_BIN" "${ADB_ARGS[@]}" shell settings get secure enabled_accessibility_services | tr -d '\r')"
if [[ -z "$CURRENT_SERVICES" || "$CURRENT_SERVICES" == "null" ]]; then
  NEXT_SERVICES="$TARGET_SERVICE"
elif [[ ":$CURRENT_SERVICES:" == *":$TARGET_SERVICE:"* ]]; then
  NEXT_SERVICES="$CURRENT_SERVICES"
else
  NEXT_SERVICES="${CURRENT_SERVICES}:${TARGET_SERVICE}"
fi
"$ADB_BIN" "${ADB_ARGS[@]}" shell settings put secure enabled_accessibility_services "$NEXT_SERVICES"
"$ADB_BIN" "${ADB_ARGS[@]}" shell settings put secure accessibility_enabled 1

echo "[5/5] Включение Private DNS (CleanBrowsing Adult Filter)..."
"$ADB_BIN" "${ADB_ARGS[@]}" shell settings put global private_dns_mode hostname
"$ADB_BIN" "${ADB_ARGS[@]}" shell settings put global private_dns_specifier adult-filter-dns.cleanbrowsing.org

echo "Готово! Запускаю KURO Lite..."
"$ADB_BIN" "${ADB_ARGS[@]}" shell am start -n com.kuro.lite/com.kuro.lite.MainActivity >/dev/null
