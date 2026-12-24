#!/usr/bin/env python3
"""
HID Keyboard & Mouse Companion Server (WiFi LAN v2.11)
=====================================================
Run this on your laptop (Windows, macOS / MacBook, or Linux).
Your phone connects over TCP_NODELAY (port 7654) and streams:
  - Auto-typer payloads & live manual keystrokes (with sticky modifiers)
  - MacBook & Windows/Linux shortcuts, arrows, function, and media keys
  - Multi-touch trackpad & gyroscope air-mouse movement, clicks, and scroll

Install:
    pip install pynput

Run:
    python server.py
    python server.py --pin 4829          # Optional PIN auth for shared WiFi
    python server.py --host 127.0.0.1    # Localhost-only (e.g. adb reverse)
"""

import argparse
import platform
import socket
import sys
import threading

try:
    from pynput.keyboard import Key, Controller as KeyboardController
    from pynput.mouse import Button, Controller as MouseController
except ImportError:
    print("=" * 55)
    print("ERROR: pynput not installed!")
    print("Run: pip install pynput")
    print("=" * 55)
    sys.exit(1)

PORT = 7654
MAX_BUFFER_BYTES = 1_048_576  # 1 MB receive cap to prevent unbounded memory growth
IS_MAC = platform.system() == "Darwin"
keyboard = KeyboardController()
mouse = MouseController()

BUTTON_MAP = {
    "left": Button.left,
    "right": Button.right,
    "middle": Button.middle,
}

SINGLE_KEYS = {
    "ESC": Key.esc,
    "CAPS": Key.caps_lock,
    "TAB": Key.tab,
    "ENTER": Key.enter,
    "BKSP": Key.backspace,
    "DEL": Key.delete,
    "UP": Key.up,
    "DOWN": Key.down,
    "LEFT": Key.left,
    "RIGHT": Key.right,
    "HOME": Key.home,
    "END": Key.end,
    "PGUP": Key.page_up,
    "PGDN": Key.page_down,
    "GUI": Key.cmd,
    "CMD": Key.cmd,
    "VOL_UP": getattr(Key, "media_volume_up", None),
    "VOL_DOWN": getattr(Key, "media_volume_down", None),
    "VOL_MUTE": getattr(Key, "media_volume_mute", None),
    "MEDIA_PLAY": getattr(Key, "media_play_pause", None),
    "MEDIA_NEXT": getattr(Key, "media_next", None),
    "MEDIA_PREV": getattr(Key, "media_previous", None),
    "F1": Key.f1, "F2": Key.f2, "F3": Key.f3, "F4": Key.f4,
    "F5": Key.f5, "F6": Key.f6, "F7": Key.f7, "F8": Key.f8,
    "F9": Key.f9, "F10": Key.f10, "F11": Key.f11, "F12": Key.f12,
}

COMBO_MAP = {
    "CMD_SPACE": (Key.cmd, Key.space),
    "CMD_C": (Key.cmd, "c"),
    "CMD_V": (Key.cmd, "v"),
    "CMD_Z": (Key.cmd, "z"),
    "CMD_W": (Key.cmd, "w"),
    "CMD_Q": (Key.cmd, "q"),
    "CMD_TAB": (Key.cmd, Key.tab),
    "CMD_SHOT": (Key.cmd, Key.shift, "4"),
    "CMD_LOCK": (Key.ctrl, Key.cmd, "q"),
    "CMD_FORCE_QUIT": (Key.alt, Key.cmd, Key.esc),
    "CMD_PLUS": (Key.cmd, "="),
    "CMD_MINUS": (Key.cmd, "-"),
    "MISSION_CTRL": (Key.ctrl, Key.up),
    "APP_EXPOSE": (Key.ctrl, Key.down),
    "DESK_LEFT": (Key.ctrl, Key.left) if IS_MAC else (Key.ctrl, Key.cmd, Key.left),
    "DESK_RIGHT": (Key.ctrl, Key.right) if IS_MAC else (Key.ctrl, Key.cmd, Key.right),
    "CTRL_C": (Key.ctrl, "c"),
    "CTRL_V": (Key.ctrl, "v"),
    "CTRL_Z": (Key.ctrl, "z"),
    "CTRL_PLUS": (Key.ctrl, "="),
    "CTRL_MINUS": (Key.ctrl, "-"),
    "ALT_TAB": (Key.alt, Key.tab),
    "ALT_SHIFT_TAB": (Key.alt, Key.shift, Key.tab),
    "WIN_A": (Key.cmd, "a"),
    "WIN_D": (Key.cmd, "d"),
    "WIN_L": (Key.cmd, "l"),
    "TASK_VIEW": (Key.cmd, Key.tab),
}


def press_combo(keys):
    """Press and release a multi-key chord safely."""
    valid = [k for k in keys if k is not None]
    if not valid:
        return
    try:
        for k in valid[:-1]:
            keyboard.press(k)
        keyboard.press(valid[-1])
        keyboard.release(valid[-1])
    finally:
        for k in reversed(valid[:-1]):
            try:
                keyboard.release(k)
            except Exception:
                pass


def handle_char_with_mod(mod_mask, ch):
    mods = []
    if mod_mask & 0x01:
        mods.append(Key.ctrl)
    if mod_mask & 0x02:
        mods.append(Key.shift)
    if mod_mask & 0x04:
        mods.append(Key.alt)
    if mod_mask & 0x08:
        mods.append(Key.cmd)
    if not mods:
        keyboard.press(ch)
        keyboard.release(ch)
    else:
        press_combo(mods + [ch])


def handle_control(text, held_buttons):
    if text.startswith("__MOUSE_MOVE__:"):
        parts = text.split(":")
        if len(parts) == 3:
            mouse.move(int(parts[1]), int(parts[2]))
        return True

    if text.startswith("__MOUSE_CLICK__:"):
        btn = BUTTON_MAP.get(text.split(":", 1)[1], Button.left)
        mouse.click(btn, 1)
        return True

    if text.startswith("__MOUSE_BTN__:"):
        parts = text.split(":")
        if len(parts) == 3:
            btn = BUTTON_MAP.get(parts[1], Button.left)
            if parts[2] == "1":
                mouse.press(btn)
                held_buttons.add(btn)
            else:
                mouse.release(btn)
                held_buttons.discard(btn)
        return True

    if text.startswith("__MOUSE_SCROLL__:"):
        parts = text.split(":")
        if len(parts) == 3:
            mouse.scroll(int(parts[1]), int(parts[2]))
        return True

    if text.startswith("__COMBO__:"):
        name = text.split(":", 1)[1]
        if name.startswith("MOD_"):
            _, mask, key_name = name.split("_", 2)
            key = SINGLE_KEYS.get(key_name)
            if key is not None:
                handle_char_with_mod(int(mask), key)
        elif name in SINGLE_KEYS and SINGLE_KEYS[name] is not None:
            k = SINGLE_KEYS[name]
            keyboard.press(k)
            keyboard.release(k)
        elif name in COMBO_MAP:
            press_combo(COMBO_MAP[name])
        return True

    if text.startswith("__CHAR_MOD__:"):
        parts = text.split(":", 2)
        if len(parts) == 3 and parts[2]:
            handle_char_with_mod(int(parts[1]), parts[2][0])
        return True

    return False


def get_local_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


def handle_client(conn, addr, required_pin=None):
    try:
        conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    except OSError:
        pass
    print(f"\n[CONNECTED] Phone {addr[0]}:{addr[1]} (Host OS: {platform.system()})")
    held_buttons = set()
    total_typed = 0
    buffer = b""
    authenticated = required_pin is None
    try:
        while True:
            data = conn.recv(4096)
            if not data:
                break
            buffer += data
            if len(buffer) > MAX_BUFFER_BYTES:
                print(f"[WARN] Receive buffer exceeded {MAX_BUFFER_BYTES} bytes from {addr[0]}; disconnecting")
                break
            while b"\x00" in buffer:
                msg, buffer = buffer.split(b"\x00", 1)
                text = msg.decode("utf-8", errors="replace")
                if text == "__PING__":
                    conn.sendall(b"PONG\x00")
                    continue
                if not authenticated:
                    if text == f"__AUTH__:{required_pin}":
                        authenticated = True
                        conn.sendall(b"AUTH_OK\x00")
                        print(f"[AUTH] Client {addr[0]} authenticated")
                        continue
                    else:
                        conn.sendall(b"AUTH_ERR\x00")
                        print(f"[AUTH] Rejected unauthenticated packet from {addr[0]}")
                        return
                if text == "__START__":
                    print("[START] Payload streaming...")
                    continue
                if text == "__STOP__":
                    print(f"[STOP] Total typed: {total_typed} chars")
                    continue
                if text.startswith("__") and handle_control(text, held_buttons):
                    continue
                for char in text:
                    try:
                        if char == "\n":
                            keyboard.press(Key.enter)
                            keyboard.release(Key.enter)
                        elif char == "\t":
                            keyboard.press(Key.tab)
                            keyboard.release(Key.tab)
                        elif char == "\b":
                            keyboard.press(Key.backspace)
                            keyboard.release(Key.backspace)
                        else:
                            keyboard.press(char)
                            keyboard.release(char)
                        total_typed += 1
                    except Exception as e:
                        print(f"[WARN] Skipped {repr(char)}: {e}")
    except (ConnectionResetError, BrokenPipeError):
        pass
    except Exception as e:
        print(f"[ERR] {e}")
    finally:
        for button in held_buttons:
            try:
                mouse.release(button)
            except Exception as error:
                print(f"[WARN] Mouse release failed: {error}")
        conn.close()
        print(f"[DISCONNECTED] Total typed: {total_typed} chars")


def main():
    parser = argparse.ArgumentParser(description="HID Keyboard & Mouse Companion Server (WiFi LAN)")
    parser.add_argument("--host", default="0.0.0.0", help="Bind address (default: 0.0.0.0)")
    parser.add_argument("--port", type=int, default=PORT, help=f"TCP port (default: {PORT})")
    parser.add_argument("--pin", default=None, help="Optional PIN required via __AUTH__:<pin> on shared WiFi")
    args = parser.parse_args()

    local_ip = get_local_ip()
    print("=" * 58)
    print("  HID Keyboard & Mouse Companion Server (WiFi LAN v2.11)")
    print("=" * 58)
    print(f"  Host OS:     {platform.system()}")
    print(f"  Laptop IP:   {local_ip}")
    print(f"  Bind:        {args.host}:{args.port} (TCP_NODELAY)")
    print(f"  Auth PIN:    {'ENABLED' if args.pin else 'OFF (use --pin on shared WiFi)'}")
    print("  Supports:    Keyboard, Trackpad, Gyro Mouse, Media Keys")
    print("=" * 58)

    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    try:
        server.bind((args.host, args.port))
    except OSError as e:
        print(f"[ERR] Cannot bind {args.host}:{args.port}: {e}")
        sys.exit(1)

    active = None
    server.listen(1)
    print(f"Waiting for phone on port {args.port}...\n")
    try:
        while True:
            conn, addr = server.accept()
            # One controller owns the laptop until its held inputs are released.
            if active is not None and active.is_alive():
                conn.close()
                continue
            active = threading.Thread(target=handle_client, args=(conn, addr, args.pin), daemon=True)
            active.start()
    except KeyboardInterrupt:
        print("\nServer stopped.")
    finally:
        server.close()


if __name__ == "__main__":
    main()
