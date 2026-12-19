# История изменений (Changelog)

## v2.4.1 — Двухшаговое снятие прав администратора
- `RemovalCooldownStore`: кулдаун снятия `DeviceAdmin` задан владельцем равным `0`; первая команда регистрирует запрос, вторая (в окне 48 ч) одобряет снятие. Тесты обновлены.
- `OwnerRemovalReceiver` защищён разрешением `android.permission.DUMP`: отправлять broadcast снятия прав могут только `adb shell` и система, но не сторонние приложения.
- Актуализированы подсказка в `OwnerRemovalReceiver` и раздел README про снятие прав.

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
