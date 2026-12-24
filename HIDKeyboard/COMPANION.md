# HID Keyboard laptop companion v2.11

Bluetooth users can skip this package. Pair your Android phone directly with your laptop.

Use the matching v2.11 phone and companion together for Caps Lock and modified navigation keys. The companion allows one phone at a time. Disconnect the current phone before switching.

## Wi-Fi setup

Use a trusted private network only. The default server accepts keyboard and mouse commands without authentication on TCP port 7654. Anyone with network access to that port could control your laptop. Do not expose the port to the internet. The Android app does not send the optional server PIN.

1. Install Python 3 and extract the ZIP. Open a terminal in the extracted folder.
2. Run the commands below for your system.
3. On Android select Wi-Fi, enter the laptop IP shown by the server and connect.
4. Press Ctrl+C in the terminal to stop the server when finished.

### Windows PowerShell

```powershell
py -3 -m venv .venv
.venv\Scripts\python.exe -m pip install pynput
.venv\Scripts\python.exe server.py
```

### macOS and Linux

```sh
python3 -m venv .venv
.venv/bin/python -m pip install pynput
.venv/bin/python server.py
```

On macOS allow Accessibility access for the terminal or Python if prompted. Linux desktop input support depends on your display server. Wayland may limit control. For later launches run only the final command.
