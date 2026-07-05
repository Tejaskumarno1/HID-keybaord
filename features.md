# HID Keyboard — Features, UI/UX, & Connectivity Specification

This document provides a comprehensive log of the application's features, UI/UX characteristics, and connectivity details, including advanced troubleshooting for macOS/Linux Bluetooth HID integration.

---

## 1. Application Core Features

The HID Keyboard app acts as a versatile typing bridge, allowing a client (phone) to send text keystrokes to a host machine (PC, Mac, Linux) over three distinct communication protocols:

### A. WiFi Mode (Network Socket)
- **Mechanism:** Starts a TCP client on the phone that connects to a lightweight Python server (`server.py`) running on the host laptop.
- **Protocol:** Custom JSON-based network commands.
- **Pros/Cons:** Easiest setup; does not require Bluetooth hardware or root access. However, it requires a server script running on the host machine.

### B. Bluetooth HID Mode (Hardware Emulation)
- **Mechanism:** Registers the phone as a native Bluetooth HID (Human Interface Device) peripheral (Keyboard) using Android's `BluetoothHidDevice` API.
- **Protocol:** Standard 8-byte HID reports sent over L2CAP channels (PSM `0x11` for HID Control, PSM `0x13` for HID Interrupt).
- **Pros/Cons:** No host-side software is required; the phone behaves exactly like a physical USB/Bluetooth keyboard. Highly restricted/sensitive to host OS pairing requirements.

### C. USB HID Mode (Kernel Gadget)
- **Mechanism:** Configures Android's Linux kernel USB gadget driver (`/dev/hidg0`) to present the phone as a wired USB keyboard.
- **Protocol:** Standard HID reports written directly to the `/dev/hidg0` device node.
- **Pros/Cons:** Extremely low latency, zero configuration on the host. Requires **root access** on the phone to modify system gadget configuration.

---

## 2. Industrial-Grade UI/UX Design System

To ensure a premium, modern experience, the UI was modernized to align with Google's **Material Design 3 (M3)** guidelines:

### A. Color & Theme Adaptation
- **Light/Dark Contrast:** Removed all hardcoded layout backgrounds. Elements now dynamically query the active Android theme attributes (`?attr/colorSurface`, `?attr/colorOnSurface`, `?attr/colorSecondary`).
- **Input Contrast:** standard inputs (`device_spinner`, `text_input`) use a subtle, distinct border and background to maintain readability across light and dark modes.

### B. Component Hierarchy
- **Card-Based UI:** Information is divided into distinct, elevation-based panels (Status Panel, Mode Control, Connection Configuration, Typing Payload, Terminal Log).
- **Segmented Control:** Replaced basic radio buttons with a sleek, custom-designed segmented tab bar (`bg_segmented_control`) that features smooth active-tab transitions.
- **Modern Slider:** Replaced the older Android `SeekBar` with a premium `Material Slider` to adjust typing speed (delay in ms) with precise step values (5ms steps, range 5-200ms).

### C. Custom Device Spinner
- **Dynamic Type Detection:** Instead of displaying a plain list of text, the app queries the bonded devices' `BluetoothClass` to identify device types.
- **Vector Icons:** Row layouts in the device spinner display descriptive vector icons dynamically matching the device type:
  - **Laptop/Desktop:** `ic_laptop`
  - **Smartphone:** `ic_phone`
  - **Audio/Speaker:** `ic_speaker`
  - **Wearable/Watch:** `ic_watch`
  - **Generic/Peripheral:** `ic_device_unknown`

---

## 3. Bluetooth HID Connectivity Specs (macOS & Linux Fixes)

Bluetooth HID connections on macOS and Linux (BlueZ) are highly secure and require specific network configurations that differ from standard Windows connections.

### Why macOS & Linux Connections Fail (and how they are fixed)

| Root Cause | Platform | Technical Explanation | Applied Solution |
| :--- | :--- | :--- | :--- |
| **Missing QoS Record** | macOS / BlueZ | macOS and Linux enforce strict Quality of Service (QoS) constraints for L2CAP interrupt channels. If QoS is null, connection handshakes are dropped. | Added **`BluetoothHidDeviceAppQosSettings`** to the registration call with standard Google WearMouse parameters: `SERVICE_BEST_EFFORT`, token rate `800`, token bucket size `9`, latency `11250`, delay variation `MAX`. Includes dynamic fallback to `null` if the device's ROM rejects custom QoS. |
| **Host-Initiated Connection Only** | macOS / BlueZ | Security policies in macOS and Linux's `bluetoothd` reject incoming L2CAP connections on HID ports initiated by unauthorized peripherals. | Added a **"Make Discoverable"** action button to make the phone discoverable. The user can pair/connect **FROM** the computer's Bluetooth settings (host-initiated connection) while the app runs in the background. |
| **Permissions Timing** | Android 12+ | If bonded devices are requested before permissions are granted, `getBondedDevices()` fails silently. | Standardized permission flow by executing `loadPairedDevices()` directly inside the **`onPermissionsReady()`** callback. |
| **Connection Recovery** | Android All | If connection fails, the Connect button was left permanently disabled. | Enabled immediate state recovery by resetting the button state to active in the `onDeviceDisconnected` callback. |

---

## 4. Record of Completed Improvements & Bug Fixes

Here is the log of improvements applied to stabilize and polish the application:

1. **Fixed Spinner Text Contrast:** Standardized custom spinner items to use high-contrast dark text (`#1F2328`) on white/transparent backgrounds.
2. **Added Device Spinner Icons:** Created `DeviceSpinnerAdapter` and loaded vector icons corresponding to the detected Bluetooth Major Class.
3. **Optimized Startup Permissions:** Paired device discovery is now triggered instantly upon receiving Bluetooth permissions.
4. **Resolved Radio Button Mode Bug:** Programmatically synced selection state during startup to prevent the app from executing the wrong connector (WiFi vs. Bluetooth).
5. **Integrated "Make Discoverable" Button:** Added an option for users to request system-level discoverability, allowing hosts to discover and initiate pairings to the phone.
6. **L2CAP QoS Registration settings:** Built a robust registration mechanism that tries custom QoS first, falling back to standard settings if the device's system lacks support.
7. **Guarded Layout Elements:** Added null checks to avoid potential crashes when updating views like `typingSection` when not fully initialized.

---

## 5. Detailed Setup Guide

Here is a step-by-step, non-technical guide on how to set up and use the three different typing modes available in the HID Keyboard app:

### 📶 WiFi Mode
**Best for:** Quick, wireless connection to your laptop when both devices are on the same WiFi network.
**What you need:** A laptop (Windows, Mac, or Linux) and the `server.py` script.

**Steps:**
1. Connect both your phone and your laptop to the **same WiFi network**.
2. On your laptop, open a terminal (or command prompt) and run the provided script by typing: `python server.py`.
3. The script will display your laptop's **IP Address** (e.g., `192.168.1.5`).
4. Open the HID Keyboard app on your phone and select the **WiFi** tab.
5. Enter the laptop's IP Address into the text box at the top.
6. Tap the **CONNECT** button. The status should turn green (✅ Connected).
7. Type your text in the text area and tap **START TYPING**.

### 🔵 Bluetooth Mode
**Best for:** Using your phone exactly like a physical wireless keyboard. No software needed on the computer!
**What you need:** A computer or device with Bluetooth enabled.

**Steps:**
1. Turn on Bluetooth on both your phone and the computer you want to type on.
2. Go to your computer's Bluetooth settings and look for new devices.
3. If you don't see your phone, open the HID Keyboard app, go to the **Bluetooth** tab, and tap the **MAKE DISCOVERABLE** button.
4. On your computer, select your phone from the Bluetooth list and **Pair** it.
5. In the HID Keyboard app on your phone, choose your computer's name from the dropdown list.
6. Tap **CONNECT**. Wait for the status to show "🔗 BT Connected".
7. Once connected, type your text and tap **START TYPING**. 
*(Note: The app will remember this device and automatically connect to it next time!)*

### 🔌 USB Mode
**Best for:** Instant, secure, lag-free typing that works even in BIOS or locked screens.
**What you need:** A USB cable and a **Rooted** Android phone (with a compatible kernel).

**Steps:**
1. Connect your phone to your computer using a standard USB data cable.
2. Open the HID Keyboard app and select the **USB** tab.
3. Tap the **SETUP USB HID** button.
4. If prompted, grant **Superuser (Root)** permissions to the app.
5. The status will update to "✅ USB HID ready!"
6. Type your text and tap **START TYPING**. Your computer will receive the text just as if you were typing on a plugged-in physical keyboard.
