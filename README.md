# HID Keyboard

Turn your Android phone into a hardware-grade **Bluetooth Composite HID**, **WiFi LAN**, and **USB HID** keyboard, multi-touch trackpad, and gyroscope air-mouse for **macOS / MacBook**, **Windows**, and **Linux**.

Built with a **Graphite & Signal Amber** bench-instrument interface that **automatically follows your phone's system Light / Dark theme** (`MODE_NIGHT_FOLLOW_SYSTEM`).

---

## Input settings in v2.12

- Tap a character or Space to type on release. Hold for 180 ms to move the cursor across the full keyboard. A deliberate swipe can activate it sooner.
- In Mouse settings, tap **BT Report Rate** to cycle through 2, 4, 8, 10, 14 and 18 ms. New installs start at 2 ms. Upgrades keep saved preferences. Try 4, 8 or 14 ms if the pointer stutters. The setting controls report spacing, not measured latency.
- Tap the landscape sensitivity value for keyboard settings. Choose a 120, 180 or 240 ms hold. Choose **Linear** for a fixed cursor distance per finger movement or **Accelerated** for faster sweeps. This setting is shared by all trackpads.
- In Keys, tap the hold indicator to cycle Bluetooth key duration. Increase it if your host misses taps.
- Shift shows the symbols it will type. Backspace and Delete repeat while held. Character and Space taps follow press order even if your thumbs lift in reverse order.
- Switch **Scroll momentum** off in Mouse settings to stop at finger lift. Two-finger scrolling filters sideways drift and supports changing direction mid-gesture.
- In **Mouse settings > Pointer timing and dropped reports**, reset the counters, move the pointer, then reopen the panel. Compare queue p95 and failed sends at 2 and 4 ms. Queue time ends at the send attempt and excludes network, radio and host delays. Values at 100 ms or above share the last bucket.
- In Gyroscope, hold the horizon or steering button to move. Release to pause. Phones without a working rotation sensor can use tilt control when gravity or acceleration data is available.
- Bluetooth needs no laptop software. For Wi-Fi, see the [laptop package](https://github.com/Tejaskumarno1/HID-keybaord/releases/download/v2.11/HIDKeyboard-Companion-v2.11.zip). Use a private, trusted network only. The default companion accepts input from anyone who can reach its listening port.

## Performance checks

From the HIDKeyboard folder, run `python test_input.py --benchmark` with a JDK and `python test_companion.py` with Python 3. The first checks the dispatcher against an in-memory sink. The second simulates desktop input without sending real keystrokes.

A Windows JVM run with 250 intervals per trial measured 226.8 and 225.6 reports/s at 4 ms, and 397.3 and 408.3 at 2 ms. This measures scheduling only. Actual phone-to-screen latency remains unmeasured.

The [Android HID API](https://developer.android.com/reference/android/bluetooth/BluetoothHidDeviceAppQosSettings) accepts an outgoing best-effort [L2CAP traffic request](https://www.bluetooth.com/wp-content/uploads/Files/Specification/HTML/Core-61/out/en/host/logical-link-control-and-adaptation-protocol-specification.html). v2.11 requests 8,000 octets/s and a 4 ms latency budget. The radio and host determine actual delivery. The app retries registration without custom QoS if rejected. Both trackpads consume [historical touch coordinates](https://developer.android.com/reference/android/view/MotionEvent) when Android batches movement.

## Screenshots

| Dark Mode (Home Hub & Velocity Gauge) | Light Mode (Follows Phone Theme) |
| :---: | :---: |
| <img src="docs/screenshots/app-dark-main.png" width="260" alt="HID Keyboard Dark Mode" /> | <img src="docs/screenshots/app-light-main.png" width="260" alt="HID Keyboard Light Mode" /> |

| Manual Live Keyboard (macOS / Win) | Multi-Touch Trackpad & Gestures |
| :---: | :---: |
| <img src="docs/screenshots/app-dark-keyboard.png" width="260" alt="Manual Live Keyboard" /> | <img src="docs/screenshots/app-dark-trackpad.png" width="260" alt="Multi-Touch Trackpad" /> |

| Gyroscope Air-Mouse (One-Euro Filter) | Split-Deck (Trackpad + Live Keys) |
| :---: | :---: |
| <img src="docs/screenshots/app-dark-gyro.png" width="260" alt="Gyroscope Air-Mouse" /> | <img src="docs/screenshots/app-dark-split.png" width="260" alt="Split-Deck Hybrid" /> |

---

## Download

Pre-built APKs are published in [**GitHub Releases**](https://github.com/Tejaskumarno1/HID-keybaord/releases) (APKs are excluded from the Git source tree).

1. Open the [latest release](https://github.com/Tejaskumarno1/HID-keybaord/releases/latest).
2. Download `HIDKeyboard-v2.12.apk` onto your Android device (Android 9+).
3. Install the APK (allow installation from unknown sources if prompted).

---

## Transport Modes

| Mode | Root Required? | Companion App Needed? | Capabilities |
| :--- | :---: | :---: | :--- |
| **Bluetooth HID** | No | No | 3-Report Composite HID: Keyboard (ID 1) + Relative Mouse/Wheel (ID 2) + Media/Brightness Consumer Control (ID 3) |
| **WiFi LAN** | No | Yes (`server.py`) | Low-latency `TCP_NODELAY` (port `7654`) streaming Keyboard, Sticky Modifiers, Mac/Win Shortcuts, Trackpad, Gyro Mouse, and Media Keys |
| **USB HID** | Yes | No | Direct kernel USB gadget (`/dev/hidg0`) typing into BIOS/UEFI, recovery shells, and air-gapped machines |

---

## Key Features (v2.2)

- **Full-Screen Landscape Keyboard + Active Gyroscope**: Tap **Landscape** in the Keys tab to rotate into an immersive 5-row physical QWERTY keyboard (macOS & Windows/Linux + `fn` media layer) while aiming the cursor with the gyroscope, clicking with **top-left Left Click (`LMB`)** and **top-right Right Click (`RMB`)** shoulder triggers, tuning sensitivity (`0.5x–3.0x`), toggling **Smart Auto-Freeze while typing (ON/OFF)**, **Tilt-Scroll**, **Volume = L/R click**, and remapping any key slot via the **Custom Keyboard Builder**.

- **Automatic System Theme**: Follows your phone's Light / Dark setting automatically (`MODE_NIGHT_FOLLOW_SYSTEM`), with optional manual cycle in **Speed Dial**.
- **Per-Host macOS / MacBook & Windows / Linux Keymaps**: Tap the header `macOS` / `Win/Lin` pill to switch keymaps (remembered automatically per paired Bluetooth host or WiFi IP).
- **Manual Live Keyboard**: Real-time IME pass-through bypassing Android spellcheck lag, configurable Bluetooth key hold of 2, 4, 8, 16 or 25 ms (USB minimum 4 ms), sticky/latching modifiers (`⌘ Cmd / ⌥ Opt / ⌃ Ctrl / ⇧ Shift` or `Ctrl / Alt / Shift / Win`), MacBook media/brightness row (`Prev / Play / Next / Br− / Br+ / Mute / Vol− / Vol+`), and 30 Hz hold-to-repeat arrows & Backspace.
- **Multi-Touch Trackpad**: Calibrated dot-grid surface with 1-finger move/tap-click, 2-finger right-click, 2-finger vertical & horizontal scroll (with **Natural Scroll** toggle), 2-finger **Pinch-to-Zoom**, OS gesture shortcuts (`Mission Ctrl / Desk ← / Desk → / Spotlight` or `Task View / Start`), vertical scroll strip, and `Left / Mid / Drag Lock / Right` buttons.
- **Gyroscope Air-Mouse**: Calibrated Pitch/Yaw horizon reticle with **One-Euro adaptive smoothing filter**, **Hold-to-Steer** clutch (zero drift), `Zero` recenter, `Invert Y`, `Tilt scroll`, and **Presentation Slides mode** (Volume Up/Down = Next/Prev slide or Left/Right click).
- **Split-Deck Hybrid**: Simultaneous upper trackpad + lower live keyboard with `Esc / Tab / Bksp / Return` and arrow cluster.
- **Script Auto-Typer & Velocity Gauge**: Paste scripts, tune typing cadence (`Turbo / Fast / Human / BIOS`) on the radial CPS/WPM gauge, arm a `0s / 3s / 5s` focus countdown, and inspect filterable transport logs.

---

## Quick Setup

### Option 1: Bluetooth Composite HID (No Companion App)
1. Open **HID Keyboard**, select **Bluetooth**, and tap **Pair new (120s)** (or pair via system Bluetooth settings).
2. Select your MacBook, PC, or Linux host and tap **Connect**.
3. Switch between **Script**, **Keys**, **Mouse** (Trackpad / Gyroscope), and **Split** in the top bar.

### Option 2: WiFi LAN Mode (Windows, macOS & Linux)
1. On your laptop, install `pynput` and run the companion server:
   ```bash
   pip install pynput
   python HIDKeyboard/server.py
   ```
2. Enter the displayed IP address in the app's **WiFi** tab (port `7654`) and tap **Connect WiFi**.

### Option 3: USB HID Mode (Root Required)
1. Connect your rooted Android device via USB, open the **USB** tab, and tap **Setup USB HID** (`/dev/hidg0`).

---

## Building from Source

```bash
git clone https://github.com/Tejaskumarno1/HID-keybaord.git
cd HID-keybaord/HIDKeyboard
```
Create `HIDKeyboard/local.properties` with `sdk.dir=/path/to/your/android/sdk`, then run:
```bash
gradle assembleDebug
```
The compiled APK will be written to `HIDKeyboard/app/build/outputs/apk/debug/app-debug.apk`.
