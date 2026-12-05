# ScreenPilot AI — Manual Drag Lab

A Kotlin Android experiment for studying **user-performed** drag gestures, not a trained Free Fire aim bot.

## Workflow

1. Open the app and tap **START SESSION**.
2. Grant Accessibility (one time), overlay permission (one time), and screen sharing (each session). Android does not let apps silently grant these.
3. Open Free Fire Training Ground. Tap the floating **SP** bubble, turn **DRAG ON**.
4. Tap **MOVE PAD** and drag the small blue circular PAD over your in-game fire button. Tap **DONE**.
5. Perform five manual upward drags on the PAD. The app saves the median travel as a starting cap.
6. Additional manually performed PAD drags are bounded to the learned cap and replayed through Accessibility **after finger release**. Reset with **RELEARN**.

## Important limitations

- **Not live touch-stop:** Android does not let third-party apps directly read and clamp an ongoing touch received by Free Fire. The overlay must capture the finger movement, hide, then dispatch a new gesture upon release. This adds latency and may be blocked.
- **Not enemy/head recognition:** A fixed swipe distance cannot guarantee a headshot. Target movement, HUD layout, sensitivity, weapon, ping and camera position alter the result.
- **Not self-learning sensitivity:** The first five samples only estimate your manual thumb travel. The app does not know whether any of them hit an enemy, and it does not read Free Fire's sensitivity values.
- Automatic aiming and firing from red pixels is disabled. The previously implemented heuristic red detector remains for observation/debugging only.
- Third-party gameplay automation may violate Garena policies even without injecting code. Do not use this prototype on an account you cannot afford to lose.
- This app needs device testing. A successful CI build validates compilation, not game performance.

## Build

Use Android Studio with JDK 17/SDK 36, or GitHub Actions > Android Debug APK.
