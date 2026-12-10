# AGENTS.md — TapTimer (`ClockTimerWidget`)

Concise project instructions for AI agents working on this Android Studio project.

## Project Overview

**TapTimer** (`applicationId = io.github.davuses.taptimer`, `namespace = com.example.clocktimerwidget`) is a minimalist Material You circular countdown timer home screen widget with a Jetpack Compose companion/configuration app.

- **SDK / Build**: `minSdk = 31` (Android 12+), `compileSdk = 37`, `targetSdk = 37`, AGP `9.5.3`, Kotlin `2.2.10`, Gradle `9.6.0`, Compose BOM `2026.02.01`, JDK `25` (Gradle daemon) / Java 11 bytecode target.
- **No DI framework or database**: State is managed via lightweight Kotlin `object` singletons (`TimerController`, `TimerPrefsStore`, `TimerAlarmScheduler`, `TimerWidgetRenderer`) backed by `SharedPreferences`. Keep it simple—do not introduce Hilt, Room, or unnecessary abstractions unless requested.

## Architecture & Key Files

- `app/src/main/java/com/example/clocktimerwidget/MainActivity.kt` — Companion screen showing live preview, permission status, pin-widget entry point, and active placed widgets.
- `app/src/main/java/com/example/clocktimerwidget/ui/TimerConfigActivity.kt` — Compose configuration & pin flow (`ACTION_APPWIDGET_CONFIGURE` and `EXTRA_PIN_NEW_WIDGET`).
- `app/src/main/java/com/example/clocktimerwidget/ui/WidgetPreviewCard.kt` — Compose preview (`CircularTimerWidgetPreview`) and `PermissionsStatusCard`.
- `app/src/main/java/com/example/clocktimerwidget/widget/TimerWidgetProvider.kt` — `AppWidgetProvider` handling widget updates, clicks (`ACTION_TOGGLE_PLAY_PAUSE`, `ACTION_RESET`, `ACTION_WIDGET_PINNED`), resize options, deletion, and disable.
- `app/src/main/java/com/example/clocktimerwidget/widget/TimerWidgetRenderer.kt` — Builds responsive `RemoteViews(Map<SizeF, RemoteViews>)` across `WidgetSizeBucket` tiers (`MINI`..`XXLARGE`) using a single canonical layout (`R.layout.widget_timer_compact`).
- `app/src/main/java/com/example/clocktimerwidget/timer/` — `TimerState.kt` (models + `TimerFormatter`), `TimerPrefsStore.kt` (per-widget `SharedPreferences` + pending-pin fallback), `TimerAlarmScheduler.kt` (`AlarmManager.setAlarmClock` with `setAndAllowWhileIdle` fallback), `TimerController.kt` (state machine, expiry reconciliation, boot restore).
- `app/src/main/java/com/example/clocktimerwidget/service/` — `TimerAlarmReceiver.kt` (expiry, Dismiss, +1 min), `TimerRingingService.kt` (foreground `mediaPlayback` alarm sound/vibration/notification), `BootCompletedReceiver.kt` (boot & package-replace restore).

## Critical Widget & Design Constraints

1. **Single-Layout `RemoteViews` (`CANONICAL_LAYOUT_RES`)**: Keep all responsive size tiers mapped to `R.layout.widget_timer_compact` using API 31+ `RemoteViews` sizing/padding/text setters. Changing `layoutId` across state transitions breaks fast `reapplyAsync` in OEM widget stacks (e.g., OxygenOS / ColorOS `StackGroupView`). Do not migrate widgets to Glance unless explicitly requested.
2. **Zero-Battery Native `<Chronometer>`**: Running countdowns use native XML `<Chronometer>` (no periodic background ticking). Always set `timer_chronometer` `VISIBLE` before starting it, and never start a countdown chronometer at or past `00:00` (guards against negative countdown drift).
3. **Color-Only Paused Cue**: Paused state uses stroke/tint/text color changes (`bg_widget_circle_paused`, `widget_text_paused`, `playPausedBgRes`) with `timer_status_text` `GONE`. Only `RINGING` shows `timer_status_text` (`TIME'S UP`).
4. **Material You Dynamic Tokens**: Widget colors in `res/values/colors.xml` and `res/values-night/colors.xml` bind to `@android:color/system_*` tokens.
5. **Preserve Existing Work**: Do not upgrade dependencies, refactor architecture, or revert unrelated uncommitted changes unless explicitly instructed.

## Local Toolchain (Windows)

Reuse the existing Android Studio toolchain in PowerShell sessions where `JAVA_HOME` / `ANDROID_HOME` are not globally exported:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"          # OpenJDK 25
$env:ANDROID_HOME = "C:\Users\admin\AppData\Local\Android\Sdk"          # API 37.0 SDK
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;C:\Users\admin\AppData\AndroidCLI;$env:Path"
```

- **Android CLI**: `C:\Users\admin\AppData\AndroidCLI\android.exe` (connects to running Android Studio via `android studio check`).
- **AVD**: `Medium_Phone_API_37.0` (start via `android emulator start Medium_Phone_API_37.0` or Android Device Hub).

## Build, Test & Lint Commands

```powershell
# Build debug APK
.\gradlew.bat :app:assembleDebug

# Run local JVM unit tests
.\gradlew.bat :app:testDebugUnitTest

# Run Android Lint
.\gradlew.bat :app:lintDebug

# Compile instrumented tests without a device
.\gradlew.bat :app:compileDebugAndroidTestKotlin

# Run instrumented tests on a connected device/emulator (includes LabeledWidgetVerificationTest)
.\gradlew.bat :app:connectedDebugAndroidTest
```

## Device Run & Visual Inspection Workflow

1. **Ensure a device/emulator is online**: `adb devices -l` (or `android emulator start Medium_Phone_API_37.0`).
2. **Install & launch**: `android run` (or `.\gradlew.bat :app:installDebug` + `adb shell am start -n io.github.davuses.taptimer/com.example.clocktimerwidget.MainActivity`).
3. **Inspect UI hierarchy**: `android layout --pretty` (fast, text-based; use `--flat` or `--full` as needed).
4. **Visual verification**: `android screen capture --output <path>.png` (add `--annotate` to locate elements visually, then inspect the PNG before acting).
5. **Interact**: `adb shell input tap <x> <y>` (or `android screen resolve`), `adb shell input text`, `adb shell input swipe`, or broadcast intents for widget/alarm flows.
6. **Compose previews**: `android studio render-compose-preview` when Android Studio is running (`android studio check`).

## Development Workflow

Follow a closed-loop workflow for all changes:
`inspect -> implement -> build -> test -> run -> visually verify -> refine`

- Add/update JVM unit tests for pure logic (`TimerState`, `TimerFormatter`, bucket resolution) and instrumented tests (`LabeledWidgetVerificationTest`) for `RemoteViews`, widget broadcasts, and alarm lifecycle.
- Never claim a feature or fix works without running the relevant build/tests and, for UI/widget changes, verifying on a device/emulator or preview.
