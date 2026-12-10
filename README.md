# TapTimer

A minimalist, Material You circular countdown timer home screen widget for Android. Pin multiple independent timers (`0:10`, `0:30`, `2:00`, `5:00`, or any custom `MM:SS` duration) directly to your home screen or widget stack and control them with a single tap.

## Screenshots

| Home Screen Widgets | TapTimer App | Configure & Pin |
| :---: | :---: | :---: |
| <img src="docs/screenshots/home_widgets.png" width="240" alt="TapTimer widgets on Android home screen showing Running, Paused, and Idle states" /> | <img src="docs/screenshots/home_screen.png" width="240" alt="TapTimer companion app home screen" /> | <img src="docs/screenshots/configure_timer.png" width="240" alt="TapTimer configure and pin widget screen" /> |

## Features

- **1-Tap Widget Controls** — Start, pause, resume, dismiss, or reset any timer directly on the home screen without opening the app.
- **Multiple Independent Timers** — Pin as many timers as you want, each with its own preset duration, optional label, sound, and vibration settings.
- **Configure Before Pinning** — Pick a quick preset (`0:10`, `0:30`, `1:30`, `2:00`, `5:00`, `10:00`) or custom `MM:SS`, add an optional label, preview it live, and pin it straight to your home screen. Tap the center digits of any placed widget anytime to reconfigure it.
- **Material You Dynamic Colors & Color-Only Paused State** — Adapts to your Android wallpaper palette (light & dark mode) using system dynamic color tokens, tabular numerals (`tnum`), and a subtle outline/tint shift to indicate paused timers without cluttering the dial with extra text.
- **Zero-Battery Native `<Chronometer>` Countdown** — Uses classic XML `RemoteViews` + `AppWidgetProvider` with Android's native countdown `<Chronometer>` (no periodic background ticking) and `AlarmManager.setAlarmClock` for reliable expiry alerts even in Doze mode.
- **OEM Widget Stack Friendly** — Stable single-layout `RemoteViews` design tested on Android 17 / OxygenOS widget stacks (`StackGroupView`) and stock Pixel Launcher, with guards against negative countdown drift.
- **Full Alarm Notification Controls** — High-priority alarm notification via a foreground `TimerRingingService` with **Dismiss** and **+1 min** quick actions, plus automatic timer restoration across device reboots.

## Requirements

- **Android 12+** (`minSdk = 31`, `targetSdk = 37`, `compileSdk = 37`)
- **JDK 11+** (Android Studio bundled JBR works out of the box)

## Build & Run

```bash
# Assemble debug APK
./gradlew :app:assembleDebug

# Install on a connected device or emulator
./gradlew :app:installDebug

# Run unit tests
./gradlew :app:testDebugUnitTest

# Run instrumented tests
./gradlew :app:connectedDebugAndroidTest
```

On Windows PowerShell, use `.\gradlew.bat` instead of `./gradlew`.

## Releases

GitHub Actions automatically builds, tests, and publishes a signed APK + SHA-256 checksum whenever a version tag (`v*`) is pushed:

```bash
git tag v1.0.0
git push origin v1.0.0
```

You can also trigger a release manually from the **Actions → Auto Release** tab. To sign releases with your own production keystore instead of the default debug key, add these repository secrets:

- `RELEASE_KEYSTORE_BASE64` — base64-encoded `.jks` / `.keystore` file
- `RELEASE_KEYSTORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

## Project Structure

```text
app/src/main/
├── java/com/example/clocktimerwidget/
│   ├── MainActivity.kt                  # Companion home screen & active timers overview
│   ├── widget/
│   │   ├── TimerWidgetProvider.kt       # AppWidgetProvider handling clicks, pinning & updates
│   │   └── TimerWidgetRenderer.kt       # RemoteViews builder for Idle/Running/Paused/Ringing
│   ├── timer/
│   │   ├── TimerController.kt           # State transitions, expiry reconciliation & boot restore
│   │   ├── TimerAlarmScheduler.kt       # Exact AlarmManager scheduling & cancellation
│   │   ├── TimerPrefsStore.kt           # Per-widget persistence via SharedPreferences
│   │   └── TimerState.kt                # Models & MM:SS / H:MM:SS duration formatter
│   ├── service/
│   │   ├── TimerAlarmReceiver.kt        # Expiry, Dismiss & +1 min broadcast handler
│   │   ├── TimerRingingService.kt       # Foreground alarm sound, vibration & notification
│   │   └── BootCompletedReceiver.kt     # Restores active timers on reboot / app update
│   └── ui/
│       ├── TimerConfigActivity.kt       # Jetpack Compose preset & pin configuration flow
│       ├── WidgetPreviewCard.kt         # Live Material You widget preview composable
│       └── PermissionsHelper.kt         # Notification & exact-alarm permission helpers
└── res/
    ├── layout/                          # Classic XML RemoteViews widget layouts
    ├── drawable/                        # Adaptive icon & Material You vector/shape drawables
    └── values/ & values-night/          # Dynamic color tokens & strings
```

## License

TapTimer is licensed under the [GNU General Public License v3.0 or later](LICENSE) (`GPL-3.0-or-later`).
