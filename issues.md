# HID Keyboard v2.10 code review

Reviewed [73a82fe](https://github.com/Tejaskumarno1/HID-keybaord/tree/73a82fe) on 25 December 2026. This report covers Android input, Bluetooth HID, Wi-Fi, the Python companion, USB, lifecycle, and packaging. The findings describe v2.10 at the time of review. Severity reflects user impact. Items marked **mock** were reproduced with simulated controllers. **Code** means the implementation establishes the behavior or risk. **Device** marks behavior that needs hardware confirmation.

**Start with the Wi-Fi trust and disconnect issues.** Use Bluetooth for direct pairing. Run the companion only on a trusted private network and close it after use. Preserve the full-width keyboard and its long-press gesture through fixes.

## v2.12 follow-up

- **11 and 19** - The timing panel shows phone-side queue delay, failed sends, clipped movement and discarded reports. Diagonal overflow now keeps the direction of the original gesture. Queue capacity remains finite. The panel does not measure host delivery.
- **12 and 13** - Added momentum control, tap drift suppression, cancellation of hidden key repeats and ordered character taps. Automated tests cover crossed lifts, cancelled taps, shift labels, scroll direction changes and diagonal splitting. Hardware checks remain open.
- **20** - Android SDK packaging and simulated input tests passed. The build still depends on cached intermediates. Wi-Fi security and permissions findings remain open.

## v2.11 follow-up

- **02, 07 and 08** - The companion now releases held mouse buttons on disconnect and accepts one active client. Space, Caps Lock and Shift+Left passed simulated tests. The script shortcuts now use named commands. Wi-Fi brightness and host-specific behavior remain open.
- **03, 04 and 16** - Mode switches retire the previous pointer worker. Live jobs check a session number. Bluetooth keyboard actions share a lock with Shift-wheel, retry failed releases and use the normal release reports during cleanup. Verify in-flight reconnects, cancellation, overlapping scripts and disconnects on devices.
- **10 through 13** - Left-button holds have separate ownership. The dispatcher alternates pending wheel axes and sheds motion before clicks under overload. Hidden pads cancel gestures. The keyboard invalidates overlapping touches when a hold activates. Extreme congestion and physical multi-touch behavior still need testing.
- **19 and 20** - The README includes a repeatable local scheduling benchmark. This does not measure radio or end-to-end latency. The remaining review items, especially Wi-Fi authentication, are still open.

## High priority

### 01. Laptop input is open by default / Code

[server L199](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/server.py#L199) [server L269](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/server.py#L269) [NetworkManager L54](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/NetworkManager.java#L54)

The companion listens on all interfaces by default, accepts input without authentication and runs multiple clients against shared controllers. The optional PIN has no corresponding Android exchange. The TCP stream also carries typed content in plaintext. Anyone who can reach an unprotected listener could control the laptop.

**Fix and verify** - Require explicit pairing and an authenticated, encrypted connection using a maintained library. Limit control to one approved session. Verify an unpaired client cannot produce input, and test pairing, rejection, revocation and reconnect from the app. Until then, avoid shared networks.

### 02. A dropped Wi-Fi connection can leave the mouse down / Mock

[server L151](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/server.py#L151) [server L262](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/server.py#L262) [NetworkManager L117](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/NetworkManager.java#L117)

The handler presses the mouse button but only closes the socket on exit. A simulated left press followed by EOF produced one press and zero releases. Reconnecting clears the phone's tracked state without repairing the laptop state.

**Fix and verify** - Track each session's held input and release it on EOF, timeout, error and shutdown. Test each button, interrupted drag, and reconnect. Prevent a departing client from releasing another session's input.

### 03. Queued input can reach the wrong computer / Code

[MainActivity L860](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L860) [MainActivity L2368](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L2368) [MainActivity L2629](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L2629) [MainActivity L3496](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L3496)

The transport switch stops a script but leaves pending pointer events, drag state and live keyboard jobs intact. Workers select the current transport at send time. A paste can start on one host and finish on another. A release may miss the host that received its press.

**Fix and verify** - Bind each job to an immutable connection generation. Invalidate old jobs, reset gestures and release the old host before switching. Simulate a blocked send, a paste and a drag while changing mode or reconnecting to a different host. Assert zero old input on the new host.

### 04. Concurrent keyboard and horizontal scroll reports can collide / Code

[BluetoothHidManager L531](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/BluetoothHidManager.java#L531) [BluetoothHidManager L564](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/BluetoothHidManager.java#L564) [BluetoothHidManager L597](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/BluetoothHidManager.java#L597) [MainActivity L1673](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L1673)

The Bluetooth lock protects individual writes. During the gap between key down and release, another sender can replace the keyboard report. Horizontal scroll sends Shift and then an empty keyboard report. Script and live input also run separately. Release return values are ignored. This can shorten a key hold, drop a modifier or leave a key held after a failed release.

**Fix and verify** - Give keyboard state one owner, serialize complete actions and handle failed releases. Keep ordinary pointer motion independent. Test modified typing during horizontal scroll, script and live overlap, and failed key-up writes using a recording HID sink.

### 05. Stopping and restarting a script can cancel the new run / Code

[MainActivity L1673](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L1673) [MainActivity L1727](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L1727) [MainActivity L1795](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L1795) [MainActivity L1007](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L1007)

Stop interrupts a thread and immediately re-enables the UI. The old worker can still post completion that resets shared flags and controls. Both paths issue cleanup. A Wi-Fi disconnect also stops typing even if the active script uses a different transport.

**Fix and verify** - Scope flags, transport, cleanup and completion callbacks to a run ID. In tests, delay the old completion until after a new run starts. Check exactly one stop per run and that inactive transports cannot interrupt it.

### 06. USB interruption can skip key release / Code

[UsbHidManager L266](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/UsbHidManager.java#L266) [UsbHidManager L293](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/UsbHidManager.java#L293) [UsbHidManager L387](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/UsbHidManager.java#L387) [UsbHidManager L438](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/UsbHidManager.java#L438)

Direct writes sleep after pressing. An interrupt or exception can bypass the release. The persistent script shell sends press and release back-to-back, ignores the hold setting and treats a pipe write as success. Cleanup closes the stream but leaves the gadget configured and the setup flag unchanged.

**Fix and verify** - Guarantee a best-effort release in a finally block, serialize writes, honor the configured hold in batch mode, and distinguish stream closure from actual gadget teardown. Test interruption at each step with a fake stream before checking a rooted device.

## Medium priority

### 07. Wi-Fi Space, Caps Lock and brightness commands are incorrect / Mock and code

[MainActivity L4009](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L4009) [MainActivity L4039](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L4039) [server L48](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/server.py#L48) [server L169](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/server.py#L169)

Landscape Space sends a literal space as a combo name. Caps sends ESC. Neither brightness name is mapped. The server consumes unknown combo names as successes. Mock calls confirmed zero events for Space and both brightness names. ESC produced one press and one release.

**Fix and verify** - Define shared command names for Space and Caps Lock. Implement supported brightness actions or disable them by platform. Reject unknown names visibly. Check every Android command against the companion's dispatch table.

### 08. Wi-Fi loses modifiers on navigation and special keys / Code

[MainActivity L625](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L625) [MainActivity L1562](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L1562) [MainActivity L3506](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L3506) [NetworkManager L99](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/NetworkManager.java#L99) [server L169](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/server.py#L169)

The special-key Wi-Fi branch ignores the modifier byte. Shift plus Left can become plain Left. The script Ctrl+C shortcut sends a control character and GUI has an empty fallback. Consumer actions show a success message before checking the result, even when disconnected or using USB.

**Fix and verify** - Send explicit key-plus-modifier events and surface unsupported actions. Test Ctrl+C, GUI, Shift+Arrow, Cmd+Tab and media controls per transport, including offline behavior.

### 09. Wi-Fi connection status can be stale or assigned to the wrong attempt / Code

[NetworkManager L54](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/NetworkManager.java#L54) [NetworkManager L171](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/NetworkManager.java#L171) [NetworkManager L187](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/NetworkManager.java#L187) [MainActivity L974](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L974)

Success is posted before the ping. There is no response reader, so the app cannot validate the peer, surface PIN rejection or promptly detect idle EOF. Parallel connect attempts mutate the same socket field. A delayed connection can outlive a disconnect. Failed writes mark the link down without closing all resources.

**Fix and verify** - Use an attempt-local socket, connection generation, bounded handshake and a single close path. Test double connect, cancellation, wrong service, silent server, EOF and reconnect. Shut down the control executor during cleanup.

### 10. Multiple left-button controls release each other / Code

[MainActivity L2791](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L2791) [MainActivity L2880](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L2880) [MainActivity L2984](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L2984) [MouseDispatcher L64](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MouseDispatcher.java#L64)

Tap-drag, drag lock and physical on-screen buttons share one bit. Releasing one source can clear another source's hold. Ending a drag while a shoulder button is still pressed can drop the object.

**Fix and verify** - Keep a mask per source and dispatch their union. Test each two-source overlap in both release orders, then cancel and pause. Require exactly one final release.

### 11. Congestion can erase clicks, clip motion or starve horizontal scrolling / Code

[MouseDispatcher L48](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MouseDispatcher.java#L48) [MouseDispatcher L67](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MouseDispatcher.java#L67) [MouseDispatcher L82](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MouseDispatcher.java#L82) [MouseDispatcher L106](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MouseDispatcher.java#L106) [MouseDispatcher L129](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MouseDispatcher.java#L129)

Movement is capped at 381 counts per axis. At 32 queued reports, a button change clears the queue. Motion flushed at button boundaries bypasses pacing, and horizontal ticks wait for zero vertical and pointer movement. Sustained diagonal input can defer one axis. After repeated failures, only the latest button state survives.

**Fix and verify** - Separate edge capacity from coalesced motion, bound wheel wait time and count drops, retries and backlog. Use a deliberately slow fake sink with bursts exceeding 32 transitions, diagonal scrolling and failed releases. Check ordering, final state and maximum queue age.

### 12. Switching surfaces can leave motion callbacks running / Code

[TrackpadSurfaceView L113](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/TrackpadSurfaceView.java#L113) [TrackpadSurfaceView L245](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/TrackpadSurfaceView.java#L245) [TrackpadSurfaceView L597](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/TrackpadSurfaceView.java#L597) [MainActivity L2175](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L2175) [MainActivity L2445](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L2445)

Inertia and edge glide use a view handler. Detach cancels callbacks, but switching workspaces only changes visibility. Pause clears buttons without explicitly stopping each pad's inertia. A recent flick can keep scrolling after switching screens.

**Fix and verify** - Add a shared cancel-gesture path on hide, pause, mode change and detach. Switch from a flick to Keys or Gyro and assert that no later wheel event escapes.

### 13. Full-keyboard gesture ownership needs multi-finger tests / Code and device

[MainActivity L3856](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L3856) [MainActivity L3890](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L3890) [MainActivity L3919](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L3919)

Character keys and Space each schedule a 180 ms hold. A second key released during the owner's drag is suppressed, but one released just after the owner can type unexpectedly. A fast swipe can also activate the pad before the hold expires. Normal typing sends on release, so the 4 ms HID gap cannot represent total tap latency.

**Fix and verify** - Track whether each touch participated in a pad session. Keep long-press anywhere on supported keys and preserve the full-width layout. Test crossed lifts, fast thumb rolls, early swipes, release at 179/180/181 ms, drag plus shoulder click and cancellation. Require no accidental characters after steering.

### 14. Gyro response depends on UI load and orientation / Device

[MainActivity L3245](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L3245) [MainActivity L3314](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L3314) [MainActivity L3340](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L3340) [MainActivity L3406](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L3406) [MainActivity L3447](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L3447)

The 5,000 microsecond request uses the default callback thread. UI work can delay processing. Gaps above 100 ms reset filters and tilt calibration. Changing screen rotation can mix samples from different frames. Tilt mode subtracts two angles without wrapping around the discontinuity. A failed sensor registration goes directly to tilt instead of trying the remaining rotation sensors.

**Fix and verify** - Record callback age and orientation, reset baselines on rotation, wrap angle differences and try sensors in order. If delays are measurable, move sensor processing to a dedicated handler. Test fixed pose, slow aim, quick reversal, both landscape orientations, recenter, clutch release and fallback-only phones.

### 15. Keyboard input can be corrupted or delayed by long pastes / Code

[MainActivity L1696](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L1696) [MainActivity L2612](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L2612) [NetworkManager L95](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/NetworkManager.java#L95) [KeyboardTranslator L126](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/KeyboardTranslator.java#L126)

The app iterates UTF-16 code units. Wi-Fi encodes each unit separately, breaking supplementary characters. HID supports a limited mapping. The live watcher clears composing text and applies one modifier to every pasted character. One large paste occupies the single live executor, delaying subsequent keys.

**Fix and verify** - Process committed text by code point, report unsupported input, define sticky modifier consumption and make queued pastes cancellable. Test emoji, accented text, IME composition, pasted newlines and a shortcut immediately after a large paste.

### 16. Bluetooth cleanup uses inconsistent report IDs / Code

[BluetoothHidManager L659](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/BluetoothHidManager.java#L659) [BluetoothHidManager L724](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/BluetoothHidManager.java#L724) [MainActivity L2223](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L2223)

Normal release sends keyboard, mouse and consumer reports on IDs 1, 2 and 3. Cleanup sends only an empty keyboard report on ID 0. Dispatcher shutdown can also exit before a queued release reaches the host.

**Fix and verify** - Use one bounded neutralization path while the device is connected. Verify all three release reports precede disconnect during activity destruction and reconnect.

### 17. Permission denial still takes the ready path / Code

[MainActivity L2004](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L2004) [MainActivity L2028](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L2028) [AndroidManifest L9](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/AndroidManifest.xml#L9)

The permission callback ignores grant results and proceeds to Bluetooth setup and a ready message. Location is requested alongside other permissions. The manifest requires Bluetooth even though Wi-Fi can work independently.

**Fix and verify** - Check permissions by selected transport and feature. Keep Wi-Fi available after denial. Review whether Bluetooth should be required for distribution. Test first launch, partial grants, denial and revocation.

### 18. Saved snippets and input diagnostics need privacy controls / Code

[MainActivity L726](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L726) [AndroidManifest L31](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/AndroidManifest.xml#L31) [BluetoothHidManager L522](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/BluetoothHidManager.java#L522) [server L256](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/server.py#L256)

Saved snippets are stored as preferences and backup is enabled without a snippet exclusion in the manifest. Unmapped characters and failed characters may be logged. Backup exposure depends on device settings and platform behavior.

**Fix and verify** - Exclude sensitive snippets from backup, provide deletion and avoid logging typed characters. Inspect logs and a test backup with synthetic input.

## Release and test gaps

### 19. Report pacing has no end-to-end measurements / Device

[MainActivity L2479](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L2479) [MouseDispatcher L98](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MouseDispatcher.java#L98) [MainActivity L3253](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/src/main/java/com/tejas/hidkeyboard/MainActivity.java#L3253)

Four milliseconds is the fastest configured motion interval. The keyboard setting controls press duration. Sensor sampling, gesture recognition, Android scheduling, transport congestion and host processing contribute separately. No two-digit end-to-end guarantee has been established.

**Verify** - Record median and 95th/99th percentile times for at least 100 taps, clicks, swipes and aim changes per configuration. Compare Bluetooth 4/8/14 ms and Wi-Fi on Windows, macOS and Linux. Use high-speed video of the finger and display or synchronized clocks. Measure gesture activation separately. Include cold start, idle wake, concurrent typing, jitter and missed releases.

### 20. Build and test coverage is incomplete / Code

[test_input L1](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/test_input.py#L1) [test_hid L1](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/test_hid.py#L1) [build L1](https://github.com/Tejaskumarno1/HID-keybaord/blob/v2.10/HIDKeyboard/app/build.gradle#L1)

The JVM test uses Android clock and priority stubs. It covers dispatcher ordering, overflow splitting, wheel retries and a synthetic filter step. It does not exercise Android touch routing, sensor registration, actual transports or host behavior. The descriptor script uses a separate byte array. The repository lacks wrapper launchers and the wrapper JAR. The v2.10 debug APK used locally compiled Java and cached resources and dependency DEX files after offline Gradle resolution failed.

**Fix and verify** - Restore a complete Gradle wrapper, pin the build toolchain and Python dependencies, and build from a clean checkout in CI. Test actual descriptor bytes and protocol mappings. Add Android gesture tests and physical-host release checks. Establish a managed signing plan before production distribution.

## Checks performed

- Ran `python HIDKeyboard/test_input.py` successfully against the release checkout.
- Replaced pynput and the socket with in-memory mocks. Checked Space, ESC, brightness, Left, Ctrl+C and disconnect during a held click. No actual laptop input was generated.
- Verified APK version 2.10, code 12, alignment and signing. The signer matched v2.9. GitHub's uploaded SHA-256 digests matched both local assets.
- No phone, host latency run, rooted USB session or operating-system compatibility test was performed. This review documents findings without changing the release.
