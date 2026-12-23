<p align="center">
  <img src="docs/screenshots/feature_graphic_1024x500.png" width="100%" alt="AeroPad — Turn your phone into a remote, keyboard & gamepad" />
</p>

<h1 align="center">AeroPad</h1>

<p align="center">
  <strong>Wireless Bluetooth HID Controller Console for Android</strong><br />
  Turn your Android phone into a low-latency trackpad, full keyboard, console gamepad, and TV remote for Windows, macOS, Linux, tablets, and Android TV — with zero companion software, zero accounts, and zero internet permissions.
</p>

<p align="center">
  <a href="../../releases"><strong>Download APK</strong></a> &nbsp;·&nbsp;
  <a href="#showcase">Showcase</a> &nbsp;·&nbsp;
  <a href="#features">Features</a> &nbsp;·&nbsp;
  <a href="#installation">Installation</a> &nbsp;·&nbsp;
  <a href="#pairing-guide">Pairing Guide</a> &nbsp;·&nbsp;
  <a href="#project-structure">Architecture</a>
</p>

---

## Showcase

### Desktop, Typing, Living Room & Personalization

<div align="center">
<table>
  <tr>
    <td align="center">
      <img src="docs/screenshots/playstore_01_desk_1080x1920.png" width="205" alt="Desk Workspace — Your whole desktop, in your hand" /><br />
      <sub><strong>Desk Workspace</strong></sub>
    </td>
    <td align="center">
      <img src="docs/screenshots/playstore_04_keyboard_1080x1920.png" width="205" alt="Full Keyboard — A full keyboard, on your phone" /><br />
      <sub><strong>Full Keyboard</strong></sub>
    </td>
    <td align="center">
      <img src="docs/screenshots/playstore_03_tvremote_1080x1920.png" width="205" alt="Living Room — The remote your TV is missing" /><br />
      <sub><strong>TV Remote</strong></sub>
    </td>
    <td align="center">
      <img src="docs/screenshots/playstore_07_prefs_1080x1920.png" width="205" alt="Preferences — Yours to tune" /><br />
      <sub><strong>Preferences &amp; Tuning</strong></sub>
    </td>
  </tr>
</table>
</div>

### Gaming & Creator Console

<div align="center">
<table>
  <tr>
    <td align="center">
      <img src="docs/screenshots/playstore_06_play_1080x1920.png" width="272" alt="Play Workspace — Built for play" /><br />
      <sub><strong>Play Workspace</strong></sub>
    </td>
    <td align="center">
      <img src="docs/screenshots/playstore_02_gamepad_1080x1920.png" width="272" alt="Play Workspace — A console-grade gamepad" /><br />
      <sub><strong>Console Gamepad</strong></sub>
    </td>
    <td align="center">
      <img src="docs/screenshots/playstore_05_builder_1080x1920.png" width="272" alt="Creator Console — Build your own controller" /><br />
      <sub><strong>Gamepad Builder</strong></sub>
    </td>
  </tr>
</table>
</div>

---

## Features

### Desktop & Productivity
- **Precision Trackpad:** Responsive relative pointer control, two-finger vertical and horizontal scrolling, dedicated edge scroll strips, drag lock, and native AC Pan horizontal scroll in Extended HID mode.
- **Full Keyboard:** Complete QWERTY + Fn layout with Shift layer preview, sticky/locked modifiers, one-hand mode, live 6-key rollover chords, and per-key remapping.
- **Air Mouse & Touch Surface:** Gyroscope-driven spatial pointer control and multi-touch absolute digitizer input.
- **Numpad & Presenter:** Dedicated HID keypad paired with a local decimal calculator and a slide presenter with built-in session timer.

### Gaming & Gamepad Builder Console
- **Console-Grade HID Gamepad:** Dual analog sticks, tactile D-pad, shoulder and analog trigger pads, and hybrid controller/keyboard modes.
- **Gamepad Builder Console:** Design, customize, and play custom Graphite controller decks in both **portrait and landscape** with 3D dome buttons, recessed analog sticks, 4-key tactile D-pads, drop-in hardware modules, and 1-tap analog-stick ⇄ steering-button conversion.
- **Built-In Genre Decks:** Ready-to-play templates for **GTA**, **Tekken**, **Racing (Analog & Buttons)**, **FPS**, **Fighting**, and **Casual** titles.
- **Pro Tuning:** Gyro aim, tilt steering wheel, directional flick bindings, shift layers, and live input history.

### Living Room & Media
- **Universal TV Remote:** Dedicated remote profiles for Android TV, Google TV, Fire TV, Samsung, and LG webOS over Bluetooth HID, plus local 38 kHz infrared transmission on phones with an IR emitter.
- **Media & Shortcut Decks:** Instant playback, volume, channel navigation, system shortcuts, and per-host quick launchers.

### Layout Console & Automation
- **Layout Console:** Author custom multi-widget control surfaces from templates or a blank canvas with JSON import and export.
- **Macro Sequencer:** Record or build multi-step HID key, pointer, media, and text sequences with safe cancellation.
- **On-Device Dictation:** Speech-to-HID text input powered by Android's speech recognizer without storing audio or adding network permissions to AeroPad.

---

<p align="center">
  <img src="docs/screenshots/promo_banner_1200x630.png" width="100%" alt="Your phone is the ultimate remote — Windows, macOS, and Android TV" />
</p>

---

## Installation

### Download APK
Download **`AeroPad-v1.0.2.apk`** from [**Releases**](../../releases) and install it on any Android 10+ (`API 29+`) device.

### Build from Source
**Requirements:** JDK 17 and Android SDK 36.

```bash
# Build debug APK
./gradlew :app:assembleDebug

# Install on a connected Android device
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Build release APK
./gradlew :app:assembleRelease
```

---

## Pairing Guide

1. Open **AeroPad** and tap **Pair device → Allow Bluetooth → Start pairing**.
2. Accept the Android Bluetooth discoverability prompt.
3. On your host device, open Bluetooth settings (**Windows:** *Bluetooth & devices → Add device*, **macOS:** *System Settings → Bluetooth*, **Android / TV:** *Pair new device*), select your phone, and confirm the pairing request on both screens.

Once paired, AeroPad supports one-tap **Quick Reconnect** and maintains the Bluetooth HID session via a foreground notification with instant **Disconnect** and **End session** actions.

---

## Project Structure

```text
app/src/main/java/com/aeropad/console/
├── bluetooth/      # Device discovery, bonding state, and Bluetooth adapter helpers
├── data/           # SQLite database, DataStore preferences, profiles, and JSON import/export
├── di/             # Application-scoped dependency graph and ViewModel factory
├── domain/         # Pure Kotlin input engines, HID mapping, macros, and layout intelligence
├── haptics/        # Tactile vibration patterns
├── hid/            # USB/Bluetooth HID descriptors, report builders, and HidEngine
├── model/          # Immutable domain models for controllers, layouts, keys, and settings
├── sensors/        # Gyroscope and accelerometer motion pipelines
├── service/        # Foreground HidService, Quick Settings tile, boot, and automation receivers
├── ui/             # Jetpack Compose Console UI, Gamepad Builder, Layout Console, and themes
└── viewmodel/      # Lifecycle-aware state holders
```

---

## Verification

Run the JVM unit test suite, Robolectric Compose UI journey tests, and Android Lint checks:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug
```

---

## Privacy & Security

- **100% Offline Binary:** Declares **no** `android.permission.INTERNET` or `ACCESS_NETWORK_STATE` permission.
- **Local Storage Only:** Layouts, controller decks, macros, and host profiles remain strictly on-device (`android:allowBackup="false"`).
- **Bounded File Imports:** JSON layout and gamepad imports enforce a 2 MB limit and schema sanitization off the main thread.

---

## License

Released under the [MIT License](LICENSE). Bundled typography (`Space Grotesk`) is licensed under the SIL Open Font License (`app/src/main/assets/licenses/`).
