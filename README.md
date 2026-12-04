# Dynamic Island for Android

A native Kotlin Android overlay that recreates the interaction model and visual language of a Dynamic-Island-style pill. The project uses a foreground overlay service, custom Canvas rendering, spring animations, notification listener access, active media sessions, battery/ringer/Bluetooth events, calibration controls, and haptics.

The overlay supports live width/height/curvature/position calibration, tap-to-open notifications, inline notification replies when supported, media previous/play-pause/next controls, and timer pause/resume/cancel controls. Its collapsed touch window stays small so it does not block taps across the top of the screen.

## Build

- JDK 17
- Gradle 8.9 (the included `gradlew` downloads and caches it)
- Android Gradle Plugin 8.7.3

Build the debug APK:

```bash
./gradlew assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`

GitHub Actions builds the debug APK on pushes to the main branch and on pull requests targeting main.

## First-run setup

1. Install and open the app.
2. Grant **Display over other apps**.
3. Grant **Notification access** to enable notification and media-session integration.
4. Optionally allow notifications and exempt the app from battery optimization if your device aggressively stops background services.
5. Start Dynamic Island and adjust the X/Y position, width, height, and curvature sliders. Calibration changes apply live.

## Current Android limitations

Android does not expose every iOS-only system event or hardware API. A third-party app cannot universally intercept another app's private call UI, manipulate the status bar/camera hardware, or toggle the torch from an arbitrary overlay. The project therefore relies on public Android APIs and test events for states that apps cannot observe reliably.
