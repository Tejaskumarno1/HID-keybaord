# ⌨️ HID Keyboard & WiFi Auto-Typer

Turn your Android phone into an automated typing assistant for your laptop. This app supports three modes to send characters from your phone and type them on your laptop:

1. **📶 WiFi Mode (Recommended, Plug & Play)**: Runs a lightweight script on your laptop. Phone connects over WiFi and types text instantly via OS keyboard emulation. **No root required, works on all phones and operating systems (Windows, Mac, Linux).**
2. **🔵 Bluetooth HID Mode**: Registers the phone as a Bluetooth hardware keyboard. (Works on supported Android 9+ devices; some laptop/phone combinations may drop events).
3. **🔌 USB HID Mode**: Emulates a real USB keyboard over a cable using Android's kernel USB gadget ConfigFS. **Requires a rooted phone.**

---

## Setup Guide - WiFi Mode (Plug & Play - Recommended)

WiFi mode is the easiest and most reliable way to copy-paste large blocks of text without root or Bluetooth compatibility issues.

### 1. Run the Server on your Laptop
1. Make sure you have Python installed on your laptop.
2. Install the `pynput` library (used to simulate key presses):
   ```bash
   pip install pynput
   ```
3. Run the companion server script:
   ```bash
   python3 server.py
   ```
4. The terminal will display your laptop's IP address (e.g. `192.168.1.15`).

### 2. Connect from the App
1. Make sure your phone and laptop are connected to the same WiFi network.
2. Open the **HID Keyboard** app on your phone.
3. Select the **📶 WiFi** option at the top.
4. Enter the IP address shown on your laptop.
5. Tap **CONNECT**. You will see `✅ Connected to [IP]` on the phone and a success message on the laptop.

### 3. Start Typing!
1. Paste or type the text into the text area on your phone.
2. Set the speed slider (30-50ms is recommended for perfect accuracy).
3. **Important:** Click on the target text field on your laptop (e.g. Notepad, Word, or browser input).
4. Tap **▶ START TYPING** on your phone. The app will type the text character-by-character!

---

## Setup Guide - Bluetooth HID Mode (No Root)

Bluetooth HID emulates a physical Bluetooth keyboard. Note: Some Android device manufacturers disable this profile in their system software.

1. **Pair your devices first:** Go to your phone's system Bluetooth settings, find your laptop, and pair them.
2. Open the app and select **🔵 BT**.
3. Select your laptop name from the dropdown (tap 🔄 if it doesn't show up).
4. Tap **CONNECT**.
5. Once connected, click on the target field on your laptop and tap **▶ START TYPING**.
6. *Troubleshooting:* If connection from phone fails, open Bluetooth settings on your **laptop** and click **Connect** on your phone.

---

## Setup Guide - USB HID Mode (Root Required)

USB mode emulates a standard wired USB keyboard. It requires root permissions to write directly to `/dev/hidg0`.

1. Connect your phone to your laptop using a USB cable.
2. Select **🔌 USB** in the app.
3. Tap **SETUP USB HID** and grant Superuser (root) permission.
4. Once configured, click on the target field on your laptop and tap **▶ START TYPING**.

---

## Troubleshooting

- **Characters are being skipped:** Increase the delay using the slider. WiFi mode is highly accurate at 20-30ms, while Bluetooth/USB might need 50ms+.
- **IP connection fails:** Double-check that your phone and laptop are on the same WiFi access point/router and that your firewall is not blocking port `7654`.
- **Text does not start typing:** Ensure your cursor is actively focused inside a text box/document on the laptop before clicking Start.

---

## Companion Server Code (`server.py`)

The companion server script is located at `/home/tejas/apk/HIDKeyboard/server.py`. You can copy it to your laptop and run it.

```python
# Install dependency: pip install pynput
# Run command: python3 server.py
```
