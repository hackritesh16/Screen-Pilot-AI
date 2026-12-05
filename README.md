# ScreenPilot AI

Native Android experimental visual gameplay agent for screen capture, red-region detection, and consent-based touch gestures.

**Status:** research prototype only. This is **not** a trained Free Fire player or guaranteed working APK. No game files, process memory, root, or anti-cheat bypass are used.

## Features
- MediaProjection live screen observation
- AccessibilityService touch/swipe tests and calibrated experimental auto-control
- Heuristic red region detection (not ML enemy recognition)
- Local sample capture/export
- Explicit arm toggle, notification and overlay STOP control
- Jetpack Compose dashboard
- GitHub Actions debug APK build

Automation may violate game policies; guest accounts are not exempt.

## Build
Open the Gradle Android project using Android Studio and JDK 17, or run GitHub Actions **Android Debug APK**. Build verification and hardware testing are still required.