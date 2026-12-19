# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

KURO Lite — standalone Android focus shield (Kotlin, Jetpack Compose, CameraX, ML Kit): an AccessibilityService app allowlist, a policy-filtered browser/PDF reader, and a barcode-scan alarm ("ritual"). README/ARCHITECTURE/CONTRIBUTING are written in Russian. JDK 17, minSdk 26, targetSdk 36. Version lives in `app/build.gradle.kts` (`versionCode`/`versionName`); `CHANGELOG.md` is updated per release.

## Commands

Run the full CI verification (same as `.github/workflows/ci.yml`; this module list is the source of truth — pure-JVM modules use `:test`, Android libraries use `:testDebugUnitTest`):

```bash
./gradlew :core:domain:test :core:telemetry:testDebugUnitTest :feature:guard:domain:test :feature:browser:domain:test :feature:browser:data:test :feature:ritual:domain:test :feature:night:domain:test :feature:network:domain:test :feature:guard:data:testDebugUnitTest :feature:ritual:data:testDebugUnitTest :feature:night:data:testDebugUnitTest :app:assembleDebug --console=plain
```

Single test class: `./gradlew :feature:guard:data:testDebugUnitTest --tests "com.kuro.lite.feature.guard.data.RemovalCooldownStoreTest"` (use `:<module>:test` for pure-JVM modules).

Device install/update (adb required, USB debugging on): `.\scripts\install-device.ps1` (or `.sh`) builds, runs `adb install -r`, grants permissions and enables the accessibility service/Private DNS. `-SkipBuild` / `--skip-build` skips the build. `scripts\update-kuro-os.ps1` is the unified updater (expects a sibling `..\kuro-launcher` repo); `scripts\pull-analytics.ps1` pulls telemetry.

There is no lint/detekt/ktlint setup. CONTRIBUTING requires 0 test failures and 0 Kotlin compiler warnings.

## Architecture

Layered modular monolith with an acyclic module graph (see `ARCHITECTURE.md` for diagrams; its "12 modules" text predates `core:telemetry`, `feature:night`, `feature:network`, which `settings.gradle.kts` now includes). Contexts: `guard`, `browser`, `ritual`, `night`, `network`, each split into `domain` / `data` / `ui` as applicable.

Invariants to preserve:
- **No feature→feature dependencies.** Features are wired together only in `:app`, via the hand-written DI container `KuroAppContainer` (created once in `KuroLiteApplication.onCreate()`). Shared logic goes in `:core:domain`, shared UI in `:core:designsystem`.
- **Pure-JVM modules** (`*:domain`, `:feature:browser:data`, `:core:domain`) use the `kotlin.jvm` plugin and must not import `android.*`.
- **`:app` is a thin shell**: manifest components (Activities, Services, Receivers) plus the container. Logic belongs in feature modules.
- **Install-over-update compatibility** (`adb install -r` must keep user data): never change `applicationId` (`com.kuro.lite`), manifest component class names/packages, or SharedPreferences file names/keys (`app_guard`, `emergency_guard`, `removal_guard`, `toothbrush_alarm` and its barcode keys).

Key flows spanning several files:
- **Accessibility shield:** `KuroAccessibilityService` (`:app`) → `AccessibilityTreeExtractor` (guard:data) → `AccessTargetResolver`/`TelegramUiClassifier` → `AccessPolicy.evaluate` (guard:domain) → `AccessDecision.Deny` triggers BACK/HOME. While an alarm is ringing (`RitualAlarmRuntimeState.isRinging`) it only permits its own screen, IME and the permission controller.
- **Browser pipeline:** incoming intent → `KuroLinkBrowserActivity` → `KuroWebViewController` → `BrowserPolicy`/`DownloadPolicy`/`RedirectPolicy` (browser:domain; blocklist at `kuro/browser-blocked-domains.txt`, verified present in the APK by CI). PDFs go through `PdfDownloader`, which re-checks policy on every redirect (max 5).
- **Removal guard:** `RemovalCooldownStore` enforces a 24h cooldown (48h confirm window) before Device Admin removal; `OwnerRemovalReceiver` is gated by `android.permission.DUMP` so only adb/system can trigger it. Do not weaken either — a protection app must not make its own removal easy.

## Conventions

- Don't add third-party DNS providers or services from sanctioned/Russian segments (CONTRIBUTING).
- Keep the main screen minimal: no version numbers, extra status panels or duplicate toggles.
- Releases are single commits titled `Release vX.Y.Z: ...` bumping version + CHANGELOG.
