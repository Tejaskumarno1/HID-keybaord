# HID Keyboard

Turn your Android phone into a hardware-grade **Bluetooth HID**, **WiFi LAN**, and **USB HID** keystroke bridge for any laptop, desktop, server, or BIOS/UEFI terminal.

Built with a **Graphite & Signal Amber** bench-instrument interface that **automatically follows your phone's system Light / Dark theme** (with optional manual override in Speed Dial).

---

## Screenshots

| Dark Mode (Bluetooth HID & Velocity Gauge) | Light Mode (Follows Phone Theme) |
| :---: | :---: |
| <img src="docs/screenshots/app-dark-main.png" width="270" alt="HID Keyboard Dark Mode" /> | <img src="docs/screenshots/app-light-main.png" width="270" alt="HID Keyboard Light Mode" /> |

| WiFi LAN Mode (Port 7654) | Speed Dial & Quick Actions |
| :---: | :---: |
| <img src="docs/screenshots/app-dark-wifi.png" width="270" alt="HID Keyboard WiFi Mode" /> | <img src="docs/screenshots/app-dark-speed-dial.png" width="270" alt="HID Keyboard Speed Dial" /> |

---

## Download

Pre-built APKs are published in [**GitHub Releases**](https://github.com/Tejaskumarno1/HID-keybaord/releases) (APKs are intentionally excluded from the Git source tree).

1. Open the [latest release](https://github.com/Tejaskumarno1/HID-keybaord/releases/latest).
2. Download `HIDKeyboard-v2.0.apk` onto your Android device (Android 9+).
3. Install the APK (allow installation from unknown sources if prompted).

---

## Transport Modes

| Mode | Root Required? | Companion App Needed? | Best For |
| :--- | :---: | :---: | :--- |
| **Bluetooth HID** | No | No | Zero-install hardware keyboard emulation on Windows, macOS, Linux, tablets, and smart TVs |
| **WiFi LAN** | No | Yes (`server.py`) | High-speed, reliable script/text pasting on the same local network over `TCP_NODELAY` (port `7654`) |
| **USB HID** | Yes | No | Direct kernel USB gadget (`/dev/hidg0`) typing into BIOS/UEFI, recovery shells, and air-gapped machines |

---

## Key Features

- **Automatic System Theme**: Uses `AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM` to switch automatically between **Graphite Light** and **Graphite Dark** when your phone's system theme changes. You can also cycle `System -> Dark -> Light` from **Speed Dial** or by long-pressing the app title.
- **Multi-Device Bluetooth Hub**: Switch between paired hosts in one tap, trigger a 120-second discoverable window (`Pair new (120s)`), and recover dropped L2CAP connections inline.
- **Typing Velocity Instrument**: Real-time radial gauge (CPS / WPM / ETA), `-5ms` / `+5ms` fine steppers, 4 cadence zones (**Turbo** 5–20ms, **Fast** 25–45ms, **Human** 50–95ms, **BIOS** 100ms+), and a continuous delay slider.
- **Payload & Hardware Keycaps**: Paste from clipboard, expand to view quick snippets and molded instant keycaps (`Esc`, `Tab`, `Enter`, `Ctrl+C`, `GUI`), arm a `0s / 3s / 5s` focus countdown, and pause/resume or emergency-release all stuck keys.
- **Speed Dial & Diagnostics Log**: Quick-switch hosts, paste-and-type, send `Enter`, release all keys, and inspect filterable transport logs (`All`, `Link`, `BT`, `Err`).

---

## Quick Setup

### Option 1: Bluetooth HID (No Companion App)
1. Open **HID Keyboard** and select the **Bluetooth** tab.
2. Tap **Pair new (120s)** (or pair your phone and computer in system Bluetooth settings).
3. Select your computer from the host list and tap **Connect**.
4. Focus a text field on your computer, paste your payload, and tap **Start typing**.

### Option 2: WiFi LAN Mode (Plug & Play)
1. On your laptop/PC, install `pynput` and run the companion server:
   ```bash
   pip install pynput
   python HIDKeyboard/server.py
   ```
2. Note the local IP address printed by `server.py` (port `7654`).
3. Make sure your phone and laptop are on the same WiFi network.
4. Select the **WiFi** tab in the app, enter the IP address, and tap **Connect WiFi**.

### Option 3: USB HID Mode (Root Required)
1. Connect your rooted Android phone to the target machine via USB.
2. Select the **USB** tab and tap **Setup USB HID** (grant Superuser permission to initialize `/dev/hidg0`).
3. Paste your payload and tap **Start typing**.

---

## Building from Source

### Prerequisites
- **Android Studio** (or Android SDK with Build-Tools 34 & Platform 34)
- **JDK 17 or JDK 21**
- **Gradle 8.2+**

### Build Steps
```bash
git clone https://github.com/Tejaskumarno1/HID-keybaord.git
cd HID-keybaord/HIDKeyboard
```
Create `HIDKeyboard/local.properties` pointing to your Android SDK:
```properties
sdk.dir=/path/to/your/android/sdk
```
Then build the debug APK:
```bash
gradle assembleDebug
```
The compiled APK will be generated at `HIDKeyboard/app/build/outputs/apk/debug/app-debug.apk`.

---

## Repository Structure

```text
HID-keybaord/
├── docs/
│   └── screenshots/          # Emulator screenshots (Dark, Light, WiFi, Speed Dial)
├── HIDKeyboard/
│   ├── app/
│   │   ├── build.gradle      # Android module config (minSdk 28, targetSdk 34)
│   │   └── src/main/
│   │       ├── java/com/tejas/hidkeyboard/
│   │       │   ├── MainActivity.java
│   │       │   ├── BluetoothHidManager.java
│   │       │   ├── UsbHidManager.java
│   │       │   ├── NetworkManager.java
│   │       │   ├── VelocityGaugeView.java
│   │       │   └── ZoneVelocitySliderView.java
│   │       └── res/          # Layouts, vector icons, Graphite Light & Dark themes
│   ├── server.py             # Python WiFi LAN companion server (port 7654)
│   └── test_hid.py           # Local HID socket test helper
├── features.md               # Feature overview & capabilities
├── element.md                # UI component inventory
├── .gitignore
└── README.md
```

---

## Troubleshooting

- **Characters are skipped or out of order**: Increase the typing delay using the velocity slider. WiFi works reliably at `20–30ms`; Bluetooth HID and BIOS/UEFI targets typically work best at `45–100ms+`.
- **WiFi connection fails**: Confirm both devices are on the same network and allow inbound TCP port `7654` through your firewall.
- **Bluetooth HID won't connect from phone**: Tap **Pair new (120s)** in the app, then initiate the connection from your computer's Bluetooth settings.
