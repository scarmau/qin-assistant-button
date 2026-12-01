# Qin Power

A lightweight Android utility designed for **Duoqin (Qin)** phones — such as the **Qin F25** (and potentially other Qin models like the **Qin F22 Pro**, **Qin F21**, and **Qin J36**, or other Android devices with a dedicated Voice Assistant hardware key) — that turns the physical Assistant button into a customizable two-gesture shortcut key (**Single Press** and **Quick Double Press**).

> **Device Compatibility Note:** This app has been **tested only on the Duoqin Qin F25**. It may also work on other Qin models (such as the **Qin F22 Pro**, **Qin F21**, and **Qin J36**) or Android phones with a dedicated Assistant button, but functionality on those devices has **not** been tested.

## Features

- **Customizable Single Press (1×) & Quick Double Press (2×)**: Assign any action independently to either trigger from a categorized action picker, or set Double Press to **None** for instant zero-delay Single Press execution.
- **Categorized Actions**:
  - **Power & Screen**: Screen on / off (`GLOBAL_ACTION_LOCK_SCREEN` on Android 9+ to keep biometric unlock working, with Device Admin fallback on Android 7–8), Power / restart menu (`GLOBAL_ACTION_POWER_DIALOG`), None (disabled).
  - **Utilities & Camera**: Flashlight toggle (works even with the screen off), Screenshot, Open camera, Quick photo (instant capture saved to `Pictures/QinPower`).
  - **Audio & Media**: Cycle ringer mode (Sound / Vibrate / Silent), Media Play / Pause, Next track.
  - **System Shortcuts**: Notifications shade, Quick Settings, Home screen, Recent apps.
- **Headless Assistant Integration**: Runs `VoiceInteractionSession` with `setUiEnabled(false)` for fast, flicker-free execution without stealing window focus from your active app.
- **Tunable Double-Press Window**: Adjust the double-press recognition timing (`200–600 ms`, default `320 ms`) plus optional haptic confirmation.
- **Compact-Screen Friendly UI**: Clean Jetpack Compose (Material 3) interface tailored for compact Qin keypad phones (e.g. Qin F25 `640×960`), with guided setup checks, one-tap action tests, and live trigger diagnostics.
- **Multilingual Support**: Follows the device language by default (falling back to English) with an in-app language picker accessible from the top-right overflow menu, including RTL layout support for Arabic.
- **Privacy First**: Requires no internet permission, collects no telemetry, and never reads screen content.

## Supported Languages

| Region | Language | Native Name | Locale |
| :--- | :--- | :--- | :--- |
| Default | System Default | Follow device language | `Auto` |
| Europe | English | English | `en` |
| Europe | Italian | Italiano | `it` |
| Europe | Spanish | Español | `es` |
| Europe | French | Français | `fr` |
| Europe | German | Deutsch | `de` |
| Europe | Portuguese | Português | `pt` |
| Asia | Chinese (Simplified) | 简体中文 | `zh-CN` |
| Asia | Japanese | 日本語 | `ja` |
| Asia | Korean | 한국어 | `ko` |
| Middle East | Arabic | العربية | `ar` |

## Setup

1. Install the APK on your Qin device.
2. Open **Qin Power** and complete the guided steps:
   - **Default Digital Assistant App**: Select **Qin Power** as your device's default digital assistant so Android routes single and double presses on the dedicated Assistant button to the app.
   - **Accessibility Service**: Enable **Qin Power** in Accessibility settings when using Screen on/off, Power menu, Screenshot, or System Shortcuts.
3. Tap the **Single press (1×)** or **Double press (2×)** card at the top of the screen to assign your preferred actions.

## Why Single Press & Quick Double Press?

On stock Qin F25 firmware, the system's `PhoneWindowManager` intercepts the dedicated Assistant button before hardware `KeyEvent` streams reach Accessibility services, emitting a single `VoiceInteractionSession` trigger (`invocation_type=7`) without press/hold durations. Using **Single Press** and **Quick Double Press** gives reliable, instant two-action control on stock firmware without requiring root.

## Permissions & System Services

| Capability | Purpose |
| :--- | :--- |
| `VoiceInteractionService` / `ACTION_ASSIST` | Allows selecting Qin Power as the Default Digital Assistant app and intercepting the hardware key even from the lock screen. |
| `AccessibilityService` | Performs `GLOBAL_ACTION_LOCK_SCREEN`, `GLOBAL_ACTION_POWER_DIALOG`, `GLOBAL_ACTION_TAKE_SCREENSHOT`, and system navigation shortcuts. Does **not** request `canRetrieveWindowContent`. |
| `CAMERA` *(optional, runtime)* | Requested only if you assign or test the **Quick photo** action; photos are saved via MediaStore with zero storage permissions required. |
| `WAKE_LOCK` | Reliably wakes the display when the Assistant button is pressed while the screen is off. |
| `VIBRATE` | Optional subtle haptic feedback when an assigned action runs. |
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
