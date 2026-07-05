#!/usr/bin/env python3
"""
HID Keyboard Companion Server
==============================
Run this on your LAPTOP. Your phone connects to this server
and sends characters. This script types them as real keyboard events.

Install:
    pip install pynput

Run:
    python3 server.py

Then enter your laptop's IP address in the phone app (WiFi mode).
"""

import socket
import sys
import time
import struct
import threading

try:
    from pynput.keyboard import Key, Controller
except ImportError:
    print("=" * 50)
    print("ERROR: pynput not installed!")
    print("Run: pip install pynput")
    print("=" * 50)
    sys.exit(1)

PORT = 7654
keyboard = Controller()

SPECIAL_KEYS = {
    "\\n": Key.enter,
    "\\t": Key.tab,
    "\\b": Key.backspace,
}


def get_local_ip():
    """Get the local IP address of this machine."""
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


def handle_client(conn, addr):
    """Handle a connected phone client."""
    print(f"\n✅ Phone connected: {addr[0]}:{addr[1]}")
    print("Waiting for keystrokes...")
    
    total_typed = 0
    buffer = b""
    
    try:
        while True:
            data = conn.recv(4096)
            if not data:
                break
            
            buffer += data
            
            # Process complete messages
            # Protocol: each message is a UTF-8 string terminated by 0x00
            while b'\x00' in buffer:
                msg, buffer = buffer.split(b'\x00', 1)
                text = msg.decode('utf-8', errors='replace')
                
                if text == "__PING__":
                    conn.sendall(b"PONG\x00")
                    continue
                
                if text == "__STOP__":
                    print(f"\n⏸  Typing stopped by phone. Total: {total_typed} chars")
                    continue
                
                if text == "__START__":
                    print(f"\n▶  Typing started...")
                    continue
                
                # Type each character
                for char in text:
                    try:
                        if char == '\n':
                            keyboard.press(Key.enter)
                            keyboard.release(Key.enter)
                        elif char == '\t':
                            keyboard.press(Key.tab)
                            keyboard.release(Key.tab)
                        elif char == '\b':
                            keyboard.press(Key.backspace)
                            keyboard.release(Key.backspace)
                        else:
                            keyboard.press(char)
                            keyboard.release(char)
                        total_typed += 1
                    except Exception as e:
                        print(f"  ⚠ Couldn't type '{repr(char)}': {e}")
    
    except (ConnectionResetError, BrokenPipeError):
        pass
    except Exception as e:
        print(f"Error: {e}")
    finally:
        conn.close()
        print(f"\n🔌 Phone disconnected. Total typed: {total_typed} characters")
        print(f"\nWaiting for next connection on port {PORT}...")


def main():
    local_ip = get_local_ip()
    
    print("=" * 55)
    print("  ⌨️  HID Keyboard Companion Server")
    print("=" * 55)
    print(f"\n  Your laptop IP:  {local_ip}")
    print(f"  Port:            {PORT}")
    print(f"\n  Enter this IP in the phone app (WiFi mode)")
    print("=" * 55)
    
    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    
    try:
        server.bind(("0.0.0.0", PORT))
    except OSError as e:
        print(f"\n❌ Cannot bind to port {PORT}: {e}")
        print(f"   Is another instance already running?")
        sys.exit(1)
    
    server.listen(1)
    print(f"\n⏳ Waiting for phone connection on port {PORT}...\n")
    
    try:
        while True:
            conn, addr = server.accept()
            # Handle each client in a thread (one at a time typically)
            client_thread = threading.Thread(target=handle_client, args=(conn, addr))
            client_thread.daemon = True
            client_thread.start()
    except KeyboardInterrupt:
        print("\n\n👋 Server stopped.")
    finally:
        server.close()


if __name__ == "__main__":
    main()
