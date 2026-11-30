# Qin Power

A lightweight Android utility designed for the **Duoqin Qin F25** (and other Android devices with a dedicated Voice Assistant hardware key) that turns the physical Assistant button into a practical screen power and shutdown/restart trigger.

## Features

- **Single Press — Screen On / Off**: Wakes the display when off, and turns off / locks the screen when awake (`GLOBAL_ACTION_LOCK_SCREEN` on Android 9+ to keep biometric unlock working, with an optional Device Admin fallback for Android 7–8).
- **Quick Double Press — Power & Restart Menu**: Opens the native Android shutdown / reboot dialog (`GLOBAL_ACTION_POWER_DIALOG`), with a configurable double-tap timing window (`200–600 ms`, default `320 ms`).
- **Headless Assistant Integration**: Runs `VoiceInteractionSession` with `setUiEnabled(false)` for fast, flicker-free execution without stealing window focus from your active app.
- **Optional Long-Press Key Binding**: Supports detecting an alternate physical key (or the Assistant key itself if remapped via root/Magisk keylayout) to trigger the power menu via long press (`300–1200 ms`).
- **Compact-Screen Friendly UI**: Clean Jetpack Compose (Material 3) interface tailored for compact keypad phones like the Qin F25 (`640×960`), complete with guided setup checks, one-tap test buttons, haptic feedback control, and live key/trigger diagnostics.
- **Privacy First**: Requires no internet permission, collects no telemetry, and never reads screen content.

## Setup

1. Install the APK on your Qin F25.
2. Open **Qin Power** and complete the two guided steps:
   - **Default Digital Assistant App**: Select **Qin Power** as your device's default digital assistant so Android routes the dedicated Assistant button to the app.
   - **Accessibility Service**: Enable **Qin Power** in Accessibility settings so the app can lock the screen and open the native power/reboot dialog.
3. Press the Assistant button once to turn the screen on/off, or press it twice quickly to open the Power / Restart menu.

## Note on Qin F25 Firmware & Long Press

On stock (non-rooted) Qin F25 firmware, the system's `PhoneWindowManager` intercepts the dedicated Assistant button before Android forwards hardware `KeyEvent` streams to Accessibility services, emitting a single `VoiceInteractionSession` trigger (`invocation_type=7`) without separate press/release durations.

- **Without root**: Use **Single Press** for screen on/off and **Quick Double Press** for the power/restart menu (enabled by default). You can also bind a different physical key that is not intercepted by the firmware for long-press detection inside the app's calibration section.
- **With root (Magisk)**: If you remap the Assistant key's hardware scancode in `/system/usr/keylayout/*.kl` to a neutral keycode (for example, `PROG_BLUE WAKE`), Qin Power's Accessibility key filter will natively detect both short press and long press on that key.

## Permissions & System Services

| Capability | Purpose |
| :--- | :--- |
| `VoiceInteractionService` / `ACTION_ASSIST` | Allows selecting Qin Power as the Default Digital Assistant app and waking the device from lock screen. |
| `AccessibilityService` (`flagRequestFilterKeyEvents`) | Performs `GLOBAL_ACTION_LOCK_SCREEN` and `GLOBAL_ACTION_POWER_DIALOG`, and listens for optional alternate physical keys. Does **not** request `canRetrieveWindowContent`. |
| `WAKE_LOCK` | Reliably wakes the display when the Assistant button is pressed while the screen is off. |
| `VIBRATE` | Optional subtle haptic feedback on screen lock and power menu actions. |
| `DeviceAdminReceiver` *(optional, Android < 9 only)* | Fallback `force-lock` policy strictly for devices running Android 7–8 where `GLOBAL_ACTION_LOCK_SCREEN` is unavailable. |

## Tech Stack

- **Language**: Kotlin
- **UI**: Jetpack Compose & Material Design 3
- **Persistence**: Jetpack DataStore Preferences
- **SDK**: `minSdk 24` · `targetSdk 36`

## Building from Source

Clone the repository and build a debug APK with Android Studio or Gradle:

```bash
./gradlew assembleDebug
```

The output APK will be generated in `app/build/outputs/apk/debug/`.
