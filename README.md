<div align="center">

<img src="docs/assets/kuro-banner.jpg" alt="KURO Lite — Neo-Sumi-e Hero Banner" width="100%" />

# KURO Lite

**Автономный Android-щит фокуса, безопасный браузер, PDF-ридер и жёсткий будильник по штрихкоду**  
*17-модульный монолит в эстетике Neo-Sumi-e на Kotlin 2.5 · Jetpack Compose · CameraX · ML Kit*

[![CI](https://github.com/del0x3/kuro-lite/actions/workflows/ci.yml/badge.svg)](https://github.com/del0x3/kuro-lite/actions/workflows/ci.yml)
![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![AGP](https://img.shields.io/badge/AGP-9.5.3-3DDC84?style=flat-square&logo=android&logoColor=white)
![Compose](https://img.shields.io/badge/Compose%20BOM-2026.12.00-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)
![API](https://img.shields.io/badge/Android-API%2026--36-2EB872?style=flat-square)
![Architecture](https://img.shields.io/badge/Модули-17%20(DAG)-D93829?style=flat-square)
![Tests](https://img.shields.io/badge/Тесты-66%20passed-2EB872?style=flat-square)
![License](https://img.shields.io/badge/Лицензия-MIT-A09D96?style=flat-square)

[Быстрый старт](#-быстрый-старт) · [Интерфейс](#-интерфейс) · [Защита и функции](#-возможности-и-уровни-защиты) · [Архитектура](#-микромодульная-архитектура-монолита) · [Тесты](#-тестирование-и-качество) · [Управление](#-управление-защитой-и-обновления)

</div>

---

## ⚡ Быстрый старт

> **Что потребуется:** `JDK 17`, `Android SDK` (`adb` в `PATH`) и Android-смартфон (`API 26+`, включённая **Отладка по USB**).

### Вариант A — установка и настройка одной командой (рекомендуется)

Скрипт сам соберёт `app-debug.apk`, установит обновление поверх (`adb install -r` — **без потери сохранённых штрихкодов и белого списка**), выдаст нужные разрешения (`CAMERA`, `POST_NOTIFICATIONS`, `WRITE_SECURE_SETTINGS`, `UsageStats`), активирует `AccessibilityService` (не затирая другие службы) и включит адаптивный **Private DNS** (`CleanBrowsing Adult Filter` с авто-резервом на `Cloudflare Family` / `AdGuard Family` и бесшовным авто-откатом на `opportunistic` в публичных Wi-Fi с captive-порталами):

```powershell
# Windows (PowerShell)
git clone https://github.com/del0x3/kuro-lite.git
cd kuro-lite
.\scripts\install-device.ps1
```

```bash
# Linux / macOS
git clone https://github.com/del0x3/kuro-lite.git
cd kuro-lite
./scripts/install-device.sh
```

> Если APK уже собран и нужно только накатить его на телефон — добавьте `-SkipBuild` (PowerShell) или `--skip-build` (Bash).

---

### Вариант B — пошаговая ручная сборка и установка

<details>
<summary>Развернуть ручные команды для Windows (PowerShell) и Linux/macOS (Bash)</summary>

#### 1. Сборка APK

```powershell
# Windows
.\gradlew.bat :app:assembleDebug --console=plain
```

```bash
# Linux / macOS
./gradlew :app:assembleDebug --console=plain
```

#### 2. Установка поверх и выдача разрешений

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant com.kuro.lite android.permission.CAMERA
adb shell pm grant com.kuro.lite android.permission.RECORD_AUDIO
adb shell pm grant com.kuro.lite android.permission.ACCESS_FINE_LOCATION
adb shell pm grant com.kuro.lite android.permission.ACCESS_COARSE_LOCATION
adb shell pm grant com.kuro.lite android.permission.POST_NOTIFICATIONS
```

#### 3. Активация защиты, браузера по умолчанию и Private DNS

```bash
# Включить службу доступности KURO Lite
adb shell settings put secure enabled_accessibility_services com.kuro.lite/com.kuro.lite.KuroAccessibilityService
adb shell settings put secure accessibility_enabled 1

# Задать KURO Browser браузером по умолчанию
adb shell cmd role add-role-holder android.app.role.BROWSER com.kuro.lite

# Включить сетевую фильтрацию DNS (CleanBrowsing Adult Filter)
adb shell settings put global private_dns_mode hostname
adb shell settings put global private_dns_specifier adult-filter-dns.cleanbrowsing.org
```

</details>

### Чек-лист первого запуска на телефоне

1. Откройте **KURO Lite** и при необходимости нажмите **`Включить защиту от удаления`** (активация `DeviceAdminReceiver`).
2. В карточке **`Утро`** привяжите два разных штрихкода: **зубную пасту** и **шампунь/гель** (вечерняя карточка автоматически подтянет пасту).
3. Нажмите **`Проверить будильник`**, чтобы убедиться, что полноэкранный ритуал и камера срабатывают мгновенно.

---

## 📸 Интерфейс

Никакого информационного шума, служебных логов, версий или лишних тумблеров — один экран в японской тушевой палитре **Neo-Sumi-e**: печать Ханко (`#2EB872` — активен, `#D93829` — требует внимания), карточки **Утро / Вечер** и скрытый аварийный выход.

<div align="center">

| Главный экран (`MainActivity`) | Аварийный режим (12 тапов по `KURO`) | Безопасный браузер (`KuroLinkBrowser`) |
| :---: | :---: | :---: |
| <img src="docs/assets/screen-home.png" alt="Главный экран KURO Lite" width="260" /> | <img src="docs/assets/screen-emergency.png" alt="Аварийный режим 5 минут" width="260" /> | <img src="docs/assets/screen-browser.png" alt="Встроенный браузер KURO" width="260" /> |

</div>

<details>
<summary>🎨 Авторская графика в стиле Neo-Sumi-e (`core/designsystem`)</summary>

<br />

<div align="center">

| Hero-панорама | Утренний ритуал | Вечерний ритуал | Затмение будильника |
| :---: | :---: | :---: | :---: |
| <img src="core/designsystem/src/main/res/drawable-nodpi/art_kuro_hero.jpg" width="200" /> | <img src="core/designsystem/src/main/res/drawable-nodpi/art_morning_ritual.jpg" width="200" /> | <img src="core/designsystem/src/main/res/drawable-nodpi/art_evening_ritual.jpg" width="200" /> | <img src="core/designsystem/src/main/res/drawable-nodpi/art_alarm_eclipse.jpg" width="200" /> |

</div>

</details>

---

## 🛡 Возможности и уровни защиты

### 1. Многослойный щит (`:feature:guard`)
- **Неизменяемый снимок приложений:** при первом старте фиксирует установленные рабочие утилиты (`Чаты`, `Банки`, `Дія`, `ChatGPT`, `Claude`, `DeepSeek`, `Qwen`) и навсегда отрезает сторонние браузеры, Tor, YouTube, сервисы доставки еды, соцсети, NSFW-боты, рулетки/дейтинг и `Samsung Secure Folder`.
- **Telegram без ленты и каналов:** с помощью классификатора Accessibility-дерева `TelegramUiClassifier` (EN/RU/UK) свободно работают личные чаты, группы, «Избранное» и боты, но мгновенно закрываются каналы (`subscribers`), глобальный поиск (`Channels`/`Posts`/`Apps`/`Дописи`/`Додатки`), «Похожие каналы» и встроенный `WebView`.
- **Самозащита Android 8–16:** блокировка экранов отключения `AccessibilityService`, `DeviceAdmin`, `PackageInstaller` (включая диалоги удаления по тексту), `Private DNS`, `VPN`, `Secure Folder` и выбора браузера по умолчанию в `PermissionController` (не мешая обычным системным запросам камеры и микрофона).
- **24-часовое окно снятия и 5-минутный Аварийный режим:** `OwnerRemovalReceiver` требует 24-часовой cooldown перед снятием прав администратора, а скрытый 12-таповый жест по логотипу `KURO` открывает 5-минутный пропуск для утилит (с сохранением жёсткой блокировки настроек, сторонних браузеров и NSFW) и сбрасывается при попытке отката системных часов.

### 2. Безопасный браузер ссылок и PDF (`:feature:browser`)
- **Только полезные ссылки, ноль поиска:** открывает банковские оплаты (Monobank, Privat24, Дія, LiqPay, WayForPay, Stripe), Google OAuth, `/recaptcha/...`, `/maps/...`, чистый `http://` и локальную сеть (`192.168.x.x`, `10.x.x.x`, `172.16–31.x.x`, `[::1]`), но блокирует поисковики, прокси (`croxyproxy`, `web.archive.org`, `.translate.goog`), публичные raw-IP, adult-TLD/домены, `#fragment` и двойное URL-кодирование.
- **Умный нормализатор URL:** корректно обрабатывает кириллицу, пробелы, `|`, `{}`, `[]` и кривые QR-редиректы (`UrlNormalizer` + `RedirectPolicy`).
- **Защищённый `DownloadPolicy` и встроенный PDF-ридер:**
  - `.pdf` и `application/pdf` скачиваются через `PdfDownloader` с проверкой каждого редиректа через `BrowserPolicy`, пробросом `Cookie`, проверкой сигнатуры `%PDF-`, лимитом `50 МБ` и безопасным масштабированием рендера (`PdfRenderSizing`);
  - безопасные документы, архивы и билеты (`.docx`, `.xlsx`, `.zip`, `.ics`, `.pkpass`, изображения) передаются в системный `DownloadManager`;
  - `.apk`, `.xapk`, `.apkm`, `.aab`, `.exe`, `.sh` и `application/vnd.android.package-archive` блокируются жёстко даже на разрешённых доменах.

### 3. Жёсткий будильник ритуалов по штрихкоду (`:feature:ritual`)
- **Зашитый двойной утренний ритуал (без таймеров ожидания):** утром (`10:00` по умолчанию) звонит поверх экрана блокировки до последовательного сканирования **2 разных штрихкодов** (`Паста` → `Шампунь / гель`) — сразу из туалета в душ; вечером (`21:00`) требует **1 скан** (`Паста`).
- **Надёжность:** восстанавливается после перезагрузки (`ToothbrushBootReceiver` с проверкой Direct Boot `UserManager.isUserUnlocked`), удерживает экран будильника спереди без блокировки клавиатуры и даёт аварийный выход вне дома через 3 примера двузначного умножения (`AlarmMathChallenge`).

---

## 🏛 Микромодульная архитектура монолита

Приложение разделено на **17 Gradle-модулей** со строгим ациклическим графом зависимостей (**DAG**). Фича-модули полностью изолированы друг от друга (`guard`, `browser`, `ritual` не знают друг о друге), а чистая бизнес-логика вынесена в **7 Pure-JVM модулей** без единого импорта `android.*`.

```mermaid
flowchart TD
    app[":app<br/>Composition Root & Manifest Shell"]

    cd[":core:domain<br/>Pure JVM"]
    cds[":core:designsystem<br/>Neo-Sumi-e UI & Art"]

    gd[":feature:guard:domain<br/>Pure JVM"]
    gdata[":feature:guard:data<br/>Stores & Tree Extractor"]
    gui[":feature:guard:ui<br/>Emergency & Setup UI"]

    bd[":feature:browser:domain<br/>Pure JVM + Blocklist"]
    bdata[":feature:browser:data<br/>Pure JVM HTTP & PDF"]
    bui[":feature:browser:ui<br/>WebView & PdfRenderer"]

    rd[":feature:ritual:domain<br/>Pure JVM"]
    rdata[":feature:ritual:data<br/>Scheduler & AlarmStore"]
    rui[":feature:ritual:ui<br/>CameraX, ML Kit & Cards"]

    app --> cd & cds & gd & gdata & gui & bd & bdata & bui & rd & rdata & rui

    gdata --> gd
    gui --> gd & cd & cds

    bdata --> bd
    bui --> bdata & bd & cds

    rdata --> rd
    rui --> rdata & rd & cd & cds
```

| Слой / Модуль | Тип | Ответственность |
| :--- | :--- | :--- |
| [`:core:domain`](core/domain/build.gradle.kts) | Pure JVM | Общий генератор и валидатор математических задач `AlarmMathChallenge`. |
| [`:core:designsystem`](core/designsystem/build.gradle.kts) | Android + Compose | Палитра `KuroColors`, типографика, `KuroArtwork` (`art_*.jpg`), печать Ханко, тактильные кнопки и угли. |
| [`:feature:guard:domain`](feature/guard/domain/build.gradle.kts) | Pure JVM | `AccessPolicy`, `AccessTargetResolver`, `TelegramUiClassifier`, `InstalledAppsSnapshotPolicy`, контракты. |
| [`:feature:guard:data`](feature/guard/data/build.gradle.kts) | Android Library | `AllowedAppsStore`, `InstalledAppsSnapshot`, `EmergencyStore`, `RemovalCooldownStore`, `AccessibilityTreeExtractor`. |
| [`:feature:guard:ui`](feature/guard/ui/build.gradle.kts) | Android + Compose | `EmergencyModeDialog`, `EmergencyActiveBanner`, `GuardSetupControls`. |
| [`:feature:browser:domain`](feature/browser/domain/build.gradle.kts) | Pure JVM | `BrowserPolicy`, `UrlNormalizer`, `RedirectPolicy`, `DownloadPolicy`, `PdfRenderSizing`, единый ресурс `browser-blocked-domains.txt`. |
| [`:feature:browser:data`](feature/browser/data/build.gradle.kts) | Pure JVM | `BrowserPolicyLoader`, `PdfDownloader` (редиректы, cookies, `%PDF-`, лимит размера). |
| [`:feature:browser:ui`](feature/browser/ui/build.gradle.kts) | Android + Compose | `BrowserScreen`, `KuroWebViewController`, `PdfDocumentSession`, `PdfViewerScreen`. |
| [`:feature:ritual:domain`](feature/ritual/domain/build.gradle.kts) | Pure JVM | `RitualModels`, `RitualPolicy`, `RitualScheduleCalculator`, `RitualRepository`. |
| [`:feature:ritual:data`](feature/ritual/data/build.gradle.kts) | Android Library | `ToothbrushAlarmStore`, `ToothbrushAlarmScheduler`, `RitualAlarmRuntimeState`. |
| [`:feature:ritual:ui`](feature/ritual/ui/build.gradle.kts) | CameraX + ML Kit | `BarcodeScannerPreview`, `RitualCard`, `BarcodeEnrollScreen`, `AlarmRingingScreen`. |
| [`:app`](app/build.gradle.kts) | Android Application | Ручной DI `KuroAppContainer` и тонкие точки входа для `AndroidManifest.xml`. |

Подробные sequence-диаграммы и контракт совместимости — в [ARCHITECTURE.md](ARCHITECTURE.md).

---

## 🧪 Тестирование и качество

Все **66 тестов в 17 тест-сьютах** запускаются на локальной JVM (включая интеграционные HTTP-тесты редиректов, cookie и PDF на локальном `com.sun.net.httpserver.HttpServer`) с **0 предупреждений компилятора**:

```powershell
# Полный прогон тестов всех модулей + сборка APK (Windows)
.\gradlew.bat clean :core:domain:test :feature:guard:domain:test :feature:browser:domain:test :feature:browser:data:test :feature:ritual:domain:test :feature:guard:data:testDebugUnitTest :feature:ritual:data:testDebugUnitTest :app:assembleDebug --console=plain
```

<details>
<summary>Таблица покрытия по 17 тест-сьютам (`66 тестов · 0 failures · 0 skipped`)</summary>

| Модуль | Сьют | Тесты | Проверяемые сценарии |
| :--- | :--- | :---: | :--- |
| `:core:domain` | `AlarmMathChallengeTest` | 1 | Диапазоны множителей `13..29 × 6..9` и проверка ответа |
| `:core:telemetry` | `TelemetryAggregatorTest` | 4 | Очистка хостов от query/учётных данных, почасовая агрегация блокировок, дневная сводка (разблокировки, будильники, Night, tamper), JSON/JSONL round-trip |
| `:feature:guard:domain` | `AccessPolicyTest` | 9 | Белый список, Telegram, самозащита, Emergency Mode, блок игр (Shades) и разрешённый Shadow Fight 4 |
| `:feature:guard:domain` | `AccessTargetResolverTest` | 3 | `PackageInstaller`, `PermissionController` (роль vs камера), DNS, Secure Folder |
| `:feature:guard:domain` | `TelegramUiClassifierTest` | 3 | Личные чаты, «Избранное», каналы, `Posts`/`Apps`/`Додатки`, `WebView` |
| `:feature:guard:domain` | `InstalledAppsSnapshotPolicyTest` | 1 | Исключение браузеров, Tor, YouTube, доставки, NSFW и Secure Folder |
| `:feature:guard:data` | `EmergencyStoreTest` | 1 | Таймер 5 минут, ручная остановка, сброс при откате часов |
| `:feature:guard:data` | `RemovalCooldownStoreTest` | 2 | 24 ч ожидание снятия прав администратора, 48 ч окно, сброс при откате часов |
| `:feature:browser:domain` | `BrowserPolicyTest` | 8 | Банки UA/OAuth/AI, `/recaptcha`, `/maps`, кириллица, LAN IP, обходы NSFW |
| `:feature:browser:domain` | `DownloadPolicyTest` | 5 | PDF-роутинг, `UTF-8` имена, безопасные файлы, жёсткий блок `.apk`/`.exe` |
| `:feature:browser:domain` | `RedirectPolicyTest` | 2 | Относительные/абсолютные редиректы, пробелы, кириллица, сохранение `%XX` |
| `:feature:browser:data` | `PdfAndRedirectIntegrationTest` | 5 | Реальный `HttpServer`: `302→307`, cookies, блок QR→adult/YT, HTML/размер, `PdfRenderSizing` |
| `:feature:ritual:domain` | `RitualScheduleCalculatorTest` | 6 | Слот сегодня/завтра, полночь и клампинг, пропуск при досрочном скане, окно досрочного скана, напоминания только в будущем |
| `:feature:ritual:data` | `ToothbrushAlarmStoreTest` | 1 | Миграция `barcode_value`, двойной утренний скан, защита от дубля паста=шампунь |
| `:feature:night:domain` | `NightSchedulePolicyTest` | 7 | Окно 21:00–08:00, границы, откат яркости, самовосстановление пропущенных будильников, защита от отката часов |
| `:feature:night:data` | `KuroNightStoreTest` | 1 | Снимок дневных настроек и сброс сессии |
| `:feature:network:domain` | `KuroDnsPolicyTest` | 7 | Откат на opportunistic при captive-портале и сломанном Private DNS, повторная проба в новой сети, без циклов на Wi-Fi с закрытым 853, порядок провайдеров CleanBrowsing → Cloudflare → AdGuard |

</details>

---

## 🔧 Управление защитой и обновления

<details>
<summary>Безопасное обновление без сброса штрихкодов и 24-часовое снятие Device Admin</summary>

- **Никогда не удаляйте приложение через `adb uninstall`**, если нужно сохранить привязанные штрихкоды и неизменяемый снимок приложений — всегда используйте **in-place установку**:
  ```bash
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```
- **24-часовой запрос на снятие прав `DeviceAdmin` (`OwnerRemovalReceiver`):**
  ```bash
  # Запрос старта 24-часового таймера (через 24 ч повторная команда снимает админа)
  adb shell am broadcast -n com.kuro.lite/com.kuro.lite.OwnerRemovalReceiver

  # Отменить активный запрос на снятие
  adb shell am broadcast -n com.kuro.lite/com.kuro.lite.OwnerRemovalReceiver --ez cancel true
  ```
- **Проверка текущего Private DNS:**
  ```bash
  adb shell settings get global private_dns_mode
  adb shell settings get global private_dns_specifier
  ```

</details>

---

## 📄 Документация и лицензия

- Архитектура модулей и sequence-диаграммы: [ARCHITECTURE.md](ARCHITECTURE.md)
- История версий (`v1.0.0` → `v2.0.0`): [CHANGELOG.md](CHANGELOG.md)
- Модель угроз и политика безопасности: [SECURITY.md](SECURITY.md)
- Правила модульных границ и участия: [CONTRIBUTING.md](CONTRIBUTING.md)
- Лицензия: [MIT License](LICENSE)
