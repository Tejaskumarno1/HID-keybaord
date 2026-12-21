# HID Keyboard App — Graphite & Signal Amber UI Specification

This document describes the unslopped **Graphite & Signal Amber** bench-instrument interface implemented across the Android application (adapted using the [heydamir/unslop](https://github.com/heydamir/unslop) design methodology by Damir Sokolovsky, CC BY 4.0).

## 1. Color & Surface System (`values/colors.xml` & `values-night/colors.xml`)
- **Graphite Dark (Default):**
  - Page background: `#141415` (`@color/g_page`)
  - Card surface (`12dp` radius): `#19191B` (`@color/g_card`) with `8%` hairline (`#14EDEDED`)
  - Raised / input surface (`8dp` radius): `#232325` (`@color/g_raised`)
  - Text roles: Primary `#EDEDED`, Secondary `#A1A1A6`, Muted `#85858B`
  - Primary action: Deliberate off-white `#EDEDED` fill with `#141415` text
- **Graphite Light:**
  - Page background: `#FAFAFA`, Card `#FFFFFF`, Raised `#F4F4F5`, Primary text `#171717`
  - Primary action: `#171717` fill with `#FFFFFF` text
- **Accent & Semantics:**
  - **Signal Amber** (`#F59E0B` dark / `#D97706` & `#B45309` light) reserved exclusively for the velocity gauge arc/needle, slider fill/thumb, active cadence dot, and live transmitted character cursor
  - Toned positive (`#4CC38A` / `#16A34A`) and negative (`#E5484D` / `#DC2626`)

## 2. Top App Bar & Status Pill
- **Brand Header:** `"HID Keyboard"` (`16sp`, medium) + dynamic subtitle (`"Keystroke bridge"`, `"Bluetooth HID active"`, etc.). Long-pressing the header toggles between **Graphite Dark** and **Graphite Light**.
- **Quiet Status Pill:** `32dp` raised container with a `6dp` semantic dot and current host/link state, paired with a `32dp` `?` Setup Guide trigger button (`16dp`, `1.5`-stroke line icon).

## 3. Connection & Multi-Device Hub (`u_bg_card`, `12dp` radius)
- **3-Segment Protocol Bar:** `WiFi`, `Bluetooth`, `USB` (`32dp` segments, `6dp` active radius with top hairline highlight).
- **Bluetooth Section:**
  - `44dp` Active Host Row with device-class icon (`Computer`, `Phone`, `Audio`, `Wearable`), connection state, and `28dp` `Connect` / `Disconnect` button.
  - Automatic L2CAP Recovery Banner when macOS/BlueZ rejects phone-initiated HID handshakes.
  - **Other Paired Devices:** Collapsible `2-column` quick-switch tiles (`36dp`) expanding to uniform `44dp` rows (`item_paired_host_row.xml`), plus `Refresh` and `Pair new (120s)` with live visibility countdown.
- **WiFi Section:** `40dp` monospace IP input (`:7654`), persistent 3-slot **Recent LAN hosts** chips, `WiFi setup guide` sheet trigger, and `Connect WiFi` / `Disconnect WiFi` CTA.
- **USB Section:** ConfigFS `/dev/hidg0` root telemetry table (`8-byte boot keyboard`, `Pre-OS / BIOS Supported`), `USB setup guide` sheet trigger, and `Setup USB HID` / `Disable USB gadget` CTA.

## 4. Calibrated Typing Velocity Instrument
- **`VelocityGaugeView`:** Custom `120x92`-mapped Canvas instrument inside a `128dp x 96dp` raised socket with 7 radial calibration ticks, Signal Amber arc & needle, and tabular `CPS` readout.
- **Molded Keycap Steppers:** `36dp` `-5` and `+5` molded keycaps (`6dp` radius with `1dp` bottom lip), `ms` readout box, `WPM` Signal Amber figure, and live payload `ETA`.
- **4-Zone Cadence Backdrop & `ZoneVelocitySliderView`:** Interactive `Turbo (5–20ms)`, `Fast (25–45ms)`, `Human (50–95ms)`, and `BIOS (100ms+)` zones synced to a 60fps custom Canvas slider featuring a floating hover/touch readout popover (`"45ms · 22 CPS"`).

## 5. Payload Studio, Armed Countdown & Live Keystroke Stream
- **Compact & Expanded Editor:** Monospace input with live character count, `Paste` from clipboard, and `Expand` / `Compact` toggle revealing 3 customizable snippet slots (long-press to save) and **5 Molded Hardware Keycaps** (`Esc`, `Tab`, `Enter`, `Ctrl+C`, `GUI`) sending real 8-byte HID reports.
- **Window Focus Delay (`0s` / `3s` / `5s`):** Arms a dedicated `countdown_card` giving time to focus the host computer window before transmission begins.
- **Live Keystroke Stream:** Highlights the active transmitted character in Signal Amber alongside a live progress bar, `active_key_cap` molded keycap badge, `Pause` / `Resume` / `Stop` controls, and tabular `Sent / Skipped / Duration` completion cards.

## 6. Bottom Log Ticker, Diagnostics Console & Bottom Sheets
- **Bottom Bar:** `36dp` live monospace event ticker (`Log (N)`) expanding the filterable `All / LINK / BT / ERR` Diagnostics Console (`Copy` + `Clear`), paired with the molded **`Speed dial`** keycap button (`sheet_speed_dial.xml` with `D1–D3` host quick-switch keycaps, `Paste clipboard & type`, `Send Enter keystroke`, `Make discoverable`, `Switch Graphite theme`, and `Stop & release all keys`).
