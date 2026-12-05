# ScreenPilot AI — Android Gameplay Research Prototype

Experimental Kotlin/Jetpack Compose Android project for screen observation, local red-region pixel detection, user-authorized Accessibility gestures, and screenshot export.

**This is not a trained Free Fire bot.** Red-pixel detection may mistake UI and scenery for enemies; gameplay reliability, APK compilation and device behavior are **not yet verified**. No injection, root, memory reads or anti-cheat bypass.

## Components
- MediaProjection foreground capture service (consent required each session)
- Heuristic red-region vision detector; not machine learning
- Accessibility taps/swipes with explicit arm/disarm
- Calibration for fire button and camera sensitivity
- Optional on-screen STOP control and foreground STOP notification
- Local screenshots + heuristic annotations exported as ZIP
- Jetpack Compose dashboard
- CI builds Android debug APK

## Build / Run
Android Studio + Android SDK 36 + JDK 17. Sync Gradle and run `app:assembleDebug`. Or use GitHub Actions > Android Debug APK and download the artifact **after a successful workflow run**.

Grant screen capture permission and enable AccessibilityService manually. Observe mode comes first. STOP ALL disarms and stops capture.

## Limitations
- No trained enemy model, movement strategy, data-derived policy, or guaranteed win rate.
- Cannot capture raw touch input from other applications through standard MediaProjection.
- Some Android versions or games may block gestures. External gameplay automation may violate game rules even with a guest account.
- Data collection is not the same thing as training an AI.
- Do not turn on recording with confidential content visible; files are saved locally until shared.

MIT license.