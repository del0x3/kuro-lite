# История изменений (Changelog)

## v2.4.8 — Night: защита от отката часов
- `reconcileAction` игнорирует `lastActivatedAtMs` из будущего (откат системных часов не подавляет активацию ночи).

## v2.4.7 — Night: сброс владельца больше не перебивается
- `reconcileOnBoot` (срабатывает при старте приложения, смене времени/часового пояса, обновлении) использует ту же политику `reconcileAction` и не включает Night повторно после `OWNER_RESTORE_DAY` в текущем окне.

## v2.4.6 — Night: самовосстановление
- `NightSchedulePolicy.reconcileAction`: если будильник 21:00/08:00 пропущен (force-stop, Doze), Night активируется/восстанавливается при старте приложения и раз в ~2 мин; ручной сброс владельца в текущем окне не перебивается.
- Исправлена гонка в `restoreDay`: флаг активности сбрасывается до записи дневных настроек, чтобы откат яркости не вернул ночное значение.
- `InstalledAppsSnapshotPolicy.alwaysBlockedPackages` вместо дублирования набора в `AllowedAppsProvider`.

## v2.4.5 — Night: яркость возвращается
- Ручное повышение яркости (или автояркость) во время ночного режима теперь откатывается назад к ночному уровню в течение ~1.5 с; событие пишется в телеметрию как `night_brightness_reverted`.

## v2.4.4 — Защита Night
- `KuroNightRestoreReceiver` защищён разрешением `android.permission.DUMP`: сторонние приложения больше не могут отключить Night.

## v2.4.3 — Shadow Fight 4 разблокирован
- `com.nekki.shadowfightarena` убран из `blockedGamePackages`; `Shadow Fight Shades` и остальные игры серии по-прежнему заблокированы.

## v2.4.2 — Утренний будильник по умолчанию в 10:00
- `RitualSlots.DEFAULT_MORNING_HOUR` = 10 (было 8); сохранённое пользователем время не затрагивается.

## v2.4.1 — Защита снятия прав администратора
- Возвращён 24-часовой кулдаун снятия `DeviceAdmin` (`RemovalCooldownStore`), окно подтверждения 48 ч.
- `OwnerRemovalReceiver` защищён разрешением `android.permission.DUMP`: отправлять broadcast снятия прав могут только `adb shell` и система, но не сторонние приложения.

## v2.4.0 — Телеметрия KURO Browser
- Телеметрия сайтов и времени пребывания в браузере, `realActiveScreenTimeMin`, провайдер топ-приложений.

## v2.3.1 — Предупреждения перед будильником
- Уведомления за 10 и 5 минут до будильника с мгновенным действием «Сканировать».

## v2.3.0 — Досрочное завершение ритуала
- Ранний скан пропускает сегодняшний будильник.

## v2.2.1 — Без лагов жестов
- Устранены лаги жестов `AccessibilityService`; игры Shadow Fight заблокированы навсегда. Добавлен единый `scripts/update-kuro-os.ps1`.

## v2.2.0 — KURO Adaptive Network
- Устойчивость к captive-порталам и DoT, поддержка captive-порталов в браузере и guard (`:feature:network:*`).

## v2.1.0 — KURO Night и локальная телеметрия
- Модуль `:feature:night:*` (ночной режим, восстановление в 08:00), локальная телеметрия `:core:telemetry`, `AllowedAppsProvider`, whitelist `com.kuro.launcher`.

## v2.0.0 — Микромодульный монолит (12 модулей)
- Полная декомпозиция приложения на слои (`:core:domain`, `:core:designsystem`, `:feature:guard:*`, `:feature:browser:*`, `:feature:ritual:*`, `:app`) со строгим DAG и ручным Composition Root `KuroAppContainer`.
- Единый источник правил браузера в classpath (`kuro/browser-blocked-domains.txt`) для runtime и Pure-JVM тестов.
- Добавлены `ARCHITECTURE.md`, скрипты быстрой установки на устройство (`scripts/install-device.ps1`, `.sh`) и GitHub Actions CI.
- Прогнаны все **41 тест в 13 тест-сьютах** при `0` предупреждений компилятора.

## v1.7.0 — Глубокий QA-аудит и харденинг сценариев
- Добавлен `UrlNormalizer` (`parseUriLenient`) для ссылок и QR-кодов с кириллицей, пробелами и спецсимволами (`|`, `{}`, `[]`, `%`).
- Исправлена работа `google.com/recaptcha/...` и `/maps/...` при сохранении блокировки поиска Google; устранено ложное срабатывание `"erome"`; закрыты обходы через `#fragment`, пробелы и двойной percent-encode.
- Внедрён `DownloadPolicy`: разрешено безопасное скачивание документов/билетов/изображений через `DownloadManager`, заблокированы `.apk`/`.xapk`/`.apkm`/`.exe`/`.sh`.
- Усилен `PdfDownloader` (лимит `50 МБ`, валидация `%PDF-`, перехват редиректов на запрещённые домены, проброс cookie) и `PdfRenderSizing` против OOM на больших страницах.
- Закрыты обходы `intent://` (проверка через `AccessPolicy`), выбор браузера в Android 12–16 `PermissionController`, Direct Boot в `ToothbrushBootReceiver` и откат часов в `EmergencyStore`.

## v1.6.1 — Исправление `ERR_CLEARTEXT_NOT_PERMITTED` и совместимости сайтов
- Включён cleartext HTTP и локальные LAN-подсети (`192.168.x.x`, `10.x.x.x`, `172.16–31.x.x`, `127.0.0.1`, `[::1]`).
- Убран маркер `; wv` из User-Agent, включены геолокация, камера/микрофон по доменному разрешению и нативные JS-диалоги.

## v1.6.0 — Расширенный Anti-Porn и Anti-Bypass щит
- Заблокированы прокси, архивы, переводы (`translate.goog`), NSFW AI-чаты, imageboards и `Samsung Secure Folder` даже в Emergency Mode.
- Усилена классификация Telegram (`Posts`, `Apps`, `Похожие каналы`, `WebView`).

## v1.3.0 – v1.5.0 — Neo-Sumi-e минимализм, двойной скан и Emergency Mode
- Переход на кастомный Neo-Sumi-e дизайн без UI-шума, с 4 сгенерированными артами и анимированной печатью Ханко.
- Внедрён двойной утренний скан без таймеров ожидания (`Паста` → `Шампунь / гель`) и 12-таповый 5-минутный Аварийный режим.

## v1.2.0 — Модернизация стека
- Обновление до Gradle `9.9.3`, AGP `9.5.3` (Built-in Kotlin), Kotlin `2.5.0`, `compileSdk 37.2`, Compose BOM `2026.12.00`, CameraX `1.7.0`.
