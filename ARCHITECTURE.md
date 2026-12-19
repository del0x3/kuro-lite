# Архитектура KURO Lite (Микромодульный монолит)

`KURO Lite` построен как **17-модульный слоистый микромодульный монолит** со строгим ациклическим графом зависимостей (**DAG**), изоляцией ограниченных контекстов (`guard`, `browser`, `ritual`, `night`, `network`), чистыми JVM-ядрами и тонкой оболочкой `:app`, сохраняющей 100% бинарную и конфигурационную совместимость при обновлении поверх установленной версии.

---

## Граф зависимостей модулей (DAG)

```mermaid
flowchart TD
    app[":app<br/>Composition Root & Manifest Shell"]

    cd[":core:domain<br/>Pure JVM"]
    cds[":core:designsystem<br/>Android Library + Compose"]
    ct[":core:telemetry<br/>Android Library"]

    gd[":feature:guard:domain<br/>Pure JVM"]
    gdata[":feature:guard:data<br/>Android Library"]
    gui[":feature:guard:ui<br/>Android Library + Compose"]

    bd[":feature:browser:domain<br/>Pure JVM + Blocklist Resource"]
    bdata[":feature:browser:data<br/>Pure JVM"]
    bui[":feature:browser:ui<br/>Android Library + Compose"]

    rd[":feature:ritual:domain<br/>Pure JVM"]
    rdata[":feature:ritual:data<br/>Android Library"]
    rui[":feature:ritual:ui<br/>Android Library + CameraX/ML Kit"]

    nd[":feature:night:domain<br/>Pure JVM"]
    ndata[":feature:night:data<br/>Android Library"]

    wd[":feature:network:domain<br/>Pure JVM"]
    wdata[":feature:network:data<br/>Android Library"]

    app --> cd & cds & ct
    app --> gd & gdata & gui
    app --> bd & bdata & bui
    app --> rd & rdata & rui
    app --> nd & ndata
    app --> wd & wdata

    gdata --> gd
    gui --> gd
    gui --> cd
    gui --> cds

    bdata --> bd
    bui --> bdata
    bui --> bd
    bui --> cds

    rdata --> rd
    rui --> rdata
    rui --> rd
    rui --> cd
    rui --> cds

    ndata --> nd
    ndata --> ct
    wdata --> wd
    wdata --> ct
```

---

## Ключевые архитектурные инварианты

1. **Ноль горизонтальных связей между фичами:** `guard`, `browser` и `ritual` никогда не импортируют классы друг друга. Общая доменная логика (`AlarmMathChallenge`) живёт в `:core:domain`, общие визуальные примитивы — в `:core:designsystem`.
2. **Pure JVM-домены:** модули `:core:domain`, `:feature:guard:domain`, `:feature:browser:domain`, `:feature:browser:data` и `:feature:ritual:domain` собираются плагином `org.jetbrains.kotlin.jvm` и не содержат ни одного импорта `android.*`.
3. **Совместимость live-обновлений (`adb install -r`):**
   - `applicationId` остаётся `com.kuro.lite`.
   - Все 12 компонентов `AndroidManifest.xml` сохраняют прежние полные имена классов в пакете `com.kuro.lite`.
   - Файлы и ключи `SharedPreferences` полностью неизменны: `app_guard`, `emergency_guard`, `removal_guard`, `toothbrush_alarm` (`barcode_value`, `morning_barcode_value`, `evening_barcode_value`).

---

## Потоки выполнения (Sequence Diagrams)

### 1. Конвейер защиты ссылок, загрузок и PDF (`:feature:browser`)

```mermaid
sequenceDiagram
    actor User as Пользователь / QR
    participant Shell as KuroLinkBrowserActivity (:app)
    participant Web as KuroWebViewController (:feature:browser:ui)
    participant Policy as BrowserPolicy & DownloadPolicy (:feature:browser:domain)
    participant Pdf as PdfDownloader (:feature:browser:data)

    User->>Shell: Входящий Intent (http / https / intent://)
    Shell->>Web: openIncoming(url)
    Web->>Policy: allows(UrlNormalizer.parseUriLenient(url))
    alt Запрещённый домен / поиск / proxy / raw public IP / фрагмент NSFW
        Policy-->>Web: false
        Web-->>User: Баннер «Заблокировано» + 403 WebResourceResponse
    else Разрешённый ресурс
        Policy-->>Web: true
        alt Запрос скачивания файла
            Web->>Policy: DownloadPolicy.evaluate(url, disposition, mime)
            alt .apk / .xapk / .exe / .sh
                Policy-->>Web: Blocked(DANGEROUS_FILE)
                Web-->>User: Отказ (установщики заблокированы)
            else Безопасный файл (.docx/.xlsx/.zip/.ics/image)
                Policy-->>Web: DownloadFile
                Web->>User: DownloadManager с Cookie + User-Agent
            else PDF-документ
                Policy-->>Web: OpenPdf
                Web->>Shell: onOpenPdf(url) -> KuroPdfActivity
                Shell->>Pdf: download(url, policy, cookieProvider)
                loop Каждый HTTP 300..399 редирект (до 5 шагов)
                    Pdf->>Policy: allows(RedirectPolicy.resolve(url, Location))
                end
                Pdf-->>Shell: Временный файл (валидный %PDF-, <= 50 МБ)
            end
        end
    end
```

### 2. Конвейер Accessibility-щита (`:feature:guard`)

```mermaid
sequenceDiagram
    participant OS as Android Accessibility
    participant Svc as KuroAccessibilityService (:app)
    participant Tree as AccessibilityTreeExtractor (:feature:guard:data)
    participant Res as AccessTargetResolver & TelegramUiClassifier (:feature:guard:domain)
    participant Pol as AccessPolicy (:feature:guard:domain)

    OS->>Svc: onAccessibilityEvent(event)
    alt Будильник звенит (RitualAlarmRuntimeState.isRinging)
        Svc->>OS: Разрешить свой экран, клавиатуру (IME) и PermissionController; иначе вернуть AlarmActivity
    else Обычный режим
        Svc->>Tree: Извлечь факты дерева Settings / Installer / Telegram
        Svc->>Res: Разрешить AccessTarget (вкл. Private DNS, Browser Role, Telegram WebView/каналы)
        Svc->>Pol: evaluate(target, allowedApps, emergencyActive)
        alt AccessDecision.Deny(TELEGRAM_CHANNEL_RESTRICTED)
            Svc->>OS: BACK (fallback HOME, если экран канала остался)
        else AccessDecision.Deny(SELF_PROTECTION / MANDATORY_BLOCKED / NOT_ALLOWLISTED)
            Svc->>OS: GLOBAL_ACTION_HOME
        end
    end
```

---

## Состав 17 модулей и DI-композиция

- **Ручной DI (`KuroAppContainer`):** [KuroAppContainer.kt](app/src/main/java/com/kuro/lite/KuroAppContainer.kt) создаётся один раз в `KuroLiteApplication.onCreate()` и связывает репозитории (`AllowedAppsStore`, `EmergencyStore`, `RemovalCooldownStore`, `ToothbrushAlarmStore`), политику браузера (`BrowserPolicyLoader.loadDefault()`) и проверку `isAppAllowed(pkg)` через `AccessPolicy`.
- **Точки входа `:app`:** в `app/src/main/java/com/kuro/lite/` находятся исключительно `KuroLiteApplication`, `KuroAppContainer`, `MainActivity`, `KuroAccessibilityService`, `KuroDeviceAdminReceiver`, `OwnerRemovalReceiver`, `KuroLinkBrowserActivity`, `KuroPdfActivity`, `ToothbrushAlarmService`, `ToothbrushAlarmReceiver`, `ToothbrushBootReceiver`, `ToothbrushAlarmActivity`, `BarcodeEnrollActivity`.

| Модуль | Пакет | Публичный API и ключевые классы |
| :--- | :--- | :--- |
| `:core:domain` | `com.kuro.lite.core.domain` | `MathProblem`, `AlarmMathChallenge` |
| `:core:designsystem` | `com.kuro.lite.core.designsystem.*` | `KuroColors`, `KuroTypography`, `KuroTheme`, `KuroArtwork`, `KuroHankoSeal`, `KuroFloatingEmbersCanvas`, `KuroTactileButton`, `KuroHairlineCard`, `BarcodeViewfinderOverlay` |
| `:feature:guard:domain` | `com.kuro.lite.feature.guard.domain` | `AccessTarget`, `AccessDecision`, `DenyReason`, `AccessPolicy`, `AccessTargetResolver`, `TelegramUiClassifier`, `InstalledAppsSnapshotPolicy`, `RemovalDecision`, `GuardRepositories` |
| `:feature:guard:data` | `com.kuro.lite.feature.guard.data` | `InstalledAppsSnapshot`, `AllowedAppsStore`, `EmergencyStore`, `RemovalCooldownStore`, `AccessibilityTreeExtractor`, `GuardRuntimeState` |
| `:feature:guard:ui` | `com.kuro.lite.feature.guard.ui` | `EmergencyModeDialog`, `EmergencyActiveBanner`, `GuardSetupControls` |
| `:feature:browser:domain` | `com.kuro.lite.feature.browser.domain` | `UrlNormalizer`, `RedirectPolicy`, `BrowserPolicy`, `DownloadPolicy`, `DownloadDecision`, `PdfRenderSizing`, `/kuro/browser-blocked-domains.txt` |
| `:feature:browser:data` | `com.kuro.lite.feature.browser.data` | `BrowserPolicyLoader`, `PdfDownloader` |
| `:feature:browser:ui` | `com.kuro.lite.feature.browser.ui` | `BrowserToolbar`, `BrowserScreen`, `KuroWebViewController`, `PdfDocumentSession`, `PdfViewerScreen` |
| `:feature:ritual:domain` | `com.kuro.lite.feature.ritual.domain` | `BarcodeRequirement`, `RitualSlots`, `RitualPolicy`, `RitualScheduleCalculator`, `RitualRepository` |
| `:feature:ritual:data` | `com.kuro.lite.feature.ritual.data` | `ToothbrushAlarmStore`, `RitualAlarmTargets`, `ToothbrushAlarmScheduler`, `RitualAlarmRuntimeState` |
| `:feature:ritual:ui` | `com.kuro.lite.feature.ritual.ui` | `BarcodeScannerPreview`, `RitualCard`, `BarcodeEnrollScreen`, `AlarmRingingScreen` |
| `:core:telemetry` | `com.kuro.lite.core.telemetry` | `KuroTelemetry`, `TelemetryAggregator`, `TelemetryModels` (локальная телеметрия; Android Library) |
| `:feature:night:domain` | `com.kuro.lite.feature.night.domain` | `NightModels`, `NightSchedulePolicy` (Pure JVM) |
| `:feature:night:data` | `com.kuro.lite.feature.night.data` | `KuroNightController`, `KuroNightDisplayAdapter`, `KuroNightScheduler`, `KuroNightStore` |
| `:feature:network:domain` | `com.kuro.lite.feature.network.domain` | `KuroDnsPolicy` (Pure JVM) |
| `:feature:network:data` | `com.kuro.lite.feature.network.data` | `KuroNetworkController` |
| `:app` | `com.kuro.lite` | `KuroAppContainer` + 12 компонентов Android Manifest |
