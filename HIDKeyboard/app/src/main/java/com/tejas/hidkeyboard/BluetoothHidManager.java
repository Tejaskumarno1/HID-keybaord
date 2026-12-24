package com.tejas.hidkeyboard;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppQosSettings;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Manages the Bluetooth HID Device profile connection.
 * Registers this Android device as a Bluetooth HID keyboard.
 *
 * Fixed issues:
 * - Guaranteed key release via finally block (prevents stuck keys)
 * - Volatile/atomic state for thread safety
 * - Guard against double init / re-registration
 * - Removed problematic QoS settings (null = system default, works on all devices)
 * - Proper connection state tracking including CONNECTING state
 * - Increased press-release gap to 25ms (some hosts drop faster reports)
 * - Safe cleanup with null checks throughout
 */
public class BluetoothHidManager {

    private static final String TAG = "BluetoothHidManager";
    private volatile long keyPressReleaseGapMs = 8; // Configurable: 8ms fast, 16ms std, 25ms BlueZ

    // 3-Report Composite HID Descriptor (100% USB-IF standard for Windows, macOS & Linux):
    //   Report ID 1: 8-byte Boot Keyboard
    //   Report ID 2: 4-byte Standard Relative Mouse (3 buttons + X + Y + Wheel)
    //   Report ID 3: 2-byte Consumer Control (Volume, Mute, Play/Pause, Next/Prev, Brightness)
    private static final byte[] HID_DESCRIPTOR = new byte[]{
            // === Report ID 1: Keyboard ===
            0x05, 0x01,           // Usage Page (Generic Desktop)
            0x09, 0x06,           // Usage (Keyboard)
            (byte) 0xA1, 0x01,    // Collection (Application)
            (byte) 0x85, 0x01,    //   Report ID (1)
            0x05, 0x07,           //   Usage Page (Key Codes)
            0x19, (byte) 0xE0,    //   Usage Minimum (Left Control = 224)
            0x29, (byte) 0xE7,    //   Usage Maximum (Right GUI = 231)
            0x15, 0x00,           //   Logical Minimum (0)
            0x25, 0x01,           //   Logical Maximum (1)
            0x75, 0x01,           //   Report Size (1)
            (byte) 0x95, 0x08,    //   Report Count (8)
            (byte) 0x81, 0x02,    //   Input (Data, Variable, Absolute)
            (byte) 0x95, 0x01,    //   Report Count (1)
            0x75, 0x08,           //   Report Size (8)
            (byte) 0x81, 0x01,    //   Input (Constant)
            (byte) 0x95, 0x06,    //   Report Count (6)
            0x75, 0x08,           //   Report Size (8)
            0x15, 0x00,           //   Logical Minimum (0)
            0x25, 0x65,           //   Logical Maximum (101)
            0x05, 0x07,           //   Usage Page (Key Codes)
            0x19, 0x00,           //   Usage Minimum (0)
            0x29, 0x65,           //   Usage Maximum (101)
            (byte) 0x81, 0x00,    //   Input (Data, Array)
            (byte) 0xC0,          // End Collection

            // === Report ID 2: Standard 4-Byte Relative Mouse ===
            0x05, 0x01,           // Usage Page (Generic Desktop)
            0x09, 0x02,           // Usage (Mouse)
            (byte) 0xA1, 0x01,    // Collection (Application)
            (byte) 0x85, 0x02,    //   Report ID (2)
            0x09, 0x01,           //   Usage (Pointer)
            (byte) 0xA1, 0x00,    //   Collection (Physical)
            0x05, 0x09,           //     Usage Page (Buttons)
            0x19, 0x01,           //     Usage Minimum (Button 1)
            0x29, 0x03,           //     Usage Maximum (Button 3)
            0x15, 0x00,           //     Logical Minimum (0)
            0x25, 0x01,           //     Logical Maximum (1)
            (byte) 0x95, 0x03,    //     Report Count (3)
            0x75, 0x01,           //     Report Size (1)
            (byte) 0x81, 0x02,    //     Input (Data, Variable, Absolute)
            (byte) 0x95, 0x01,    //     Report Count (1)
            0x75, 0x05,           //     Report Size (5)
            (byte) 0x81, 0x01,    //     Input (Constant)
            0x05, 0x01,           //     Usage Page (Generic Desktop)
            0x09, 0x30,           //     Usage (X)
            0x09, 0x31,           //     Usage (Y)
            0x09, 0x38,           //     Usage (Wheel)
            0x15, (byte) 0x81,    //     Logical Minimum (-127)
            0x25, 0x7F,           //     Logical Maximum (127)
            0x75, 0x08,           //     Report Size (8)
            (byte) 0x95, 0x03,    //     Report Count (3)
            (byte) 0x81, 0x06,    //     Input (Data, Variable, Relative)
            (byte) 0xC0,          //   End Collection
            (byte) 0xC0,          // End Collection

            // === Report ID 3: Consumer Control (Media & Brightness) ===
            0x05, 0x0C,           // Usage Page (Consumer)
            0x09, 0x01,           // Usage (Consumer Control)
            (byte) 0xA1, 0x01,    // Collection (Application)
            (byte) 0x85, 0x03,    //   Report ID (3)
            0x19, 0x00,           //   Usage Minimum (0)
            0x2A, (byte) 0xFF, 0x03, // Usage Maximum (0x03FF)
            0x15, 0x00,           //   Logical Minimum (0)
            0x26, (byte) 0xFF, 0x03, // Logical Maximum (0x03FF)
            (byte) 0x95, 0x01,    //   Report Count (1)
            0x75, 0x10,           //   Report Size (16)
            (byte) 0x81, 0x00,    //   Input (Data, Array)
            (byte) 0xC0           // End Collection
    };

    public interface ConnectionCallback {
        void onAppRegistered();
        void onAppRegistrationFailed(String reason);
        void onDeviceConnected(BluetoothDevice device);
        void onDeviceDisconnected(BluetoothDevice device);
        void onDeviceConnecting(BluetoothDevice device);
        void onProfileReady();
        void onProfileDisconnected();
        void onLog(String message);
    }

    private final Context context;
    private final BluetoothAdapter bluetoothAdapter;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Executor executor = Executors.newSingleThreadExecutor();

    // Thread-safe state
    private final Object reportLock = new Object();
    private final byte[] mouseReportBuf = new byte[4];
    private volatile BluetoothHidDevice hidDevice;
    private volatile BluetoothDevice connectedDevice;
    private volatile ConnectionCallback callback;
    private final AtomicBoolean isRegistered = new AtomicBoolean(false);
    private final AtomicBoolean isInitialized = new AtomicBoolean(false);
    private final AtomicBoolean isConnecting = new AtomicBoolean(false);

    // Keep reference to service listener so we can track proxy lifecycle
    private BluetoothProfile.ServiceListener serviceListener;

    public BluetoothHidManager(Context context) {
        this.context = context.getApplicationContext(); // Use app context to avoid activity leaks
        this.bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
    }

    public void setCallback(ConnectionCallback callback) {
        this.callback = callback;
    }

    public boolean isBluetoothAvailable() {
        return bluetoothAdapter != null;
    }

    public boolean isBluetoothEnabled() {
        try {
            return bluetoothAdapter != null && bluetoothAdapter.isEnabled();
        } catch (SecurityException e) {
            Log.e(TAG, "Permission denied checking BT state", e);
            return false;
        }
    }

    /**
     * Initialize the HID profile proxy connection.
     * Safe to call multiple times — will clean up previous state first.
     */
    public void init() {
        if (bluetoothAdapter == null) {
            Log.e(TAG, "Bluetooth adapter is null");
            postCallback(() -> {
                if (callback != null) callback.onAppRegistrationFailed("Bluetooth not available");
            });
            return;
        }

        // Clean up previous state if re-initializing
        if (isInitialized.getAndSet(true)) {
            Log.w(TAG, "Re-initializing — cleaning up previous state");
            cleanupInternal(false); // Don't reset isInitialized flag
        }

        serviceListener = new BluetoothProfile.ServiceListener() {
            @Override
            public void onServiceConnected(int profile, BluetoothProfile proxy) {
                if (profile == BluetoothProfile.HID_DEVICE) {
                    hidDevice = (BluetoothHidDevice) proxy;
                    Log.i(TAG, "HID Device profile proxy connected");
                    sendLog("HID profile proxy connected");
                    postCallback(() -> {
                        if (callback != null) callback.onProfileReady();
                    });
                    
                    // Delay registration slightly to allow Android's Bluetooth stack to settle
                    executor.execute(() -> {
                        try { Thread.sleep(500); } catch (InterruptedException ignored) {}
                        registerApp(true); // Attempt registration with custom QoS first
                    });
                }
            }

            @Override
            public void onServiceDisconnected(int profile) {
                if (profile == BluetoothProfile.HID_DEVICE) {
                    Log.w(TAG, "HID Device profile proxy disconnected unexpectedly");
                    sendLog("HID profile proxy disconnected");
                    hidDevice = null;
                    isRegistered.set(false);
                    connectedDevice = null;
                    isConnecting.set(false);
                    postCallback(() -> {
                        if (callback != null) callback.onProfileDisconnected();
                    });
                }
            }
        };

        try {
            boolean proxyRequested = bluetoothAdapter.getProfileProxy(
                    context, serviceListener, BluetoothProfile.HID_DEVICE);
            sendLog("Requested profile proxy: " + proxyRequested);
            if (!proxyRequested) {
                Log.e(TAG, "Failed to request HID_DEVICE profile proxy");
                isInitialized.set(false);
                postCallback(() -> {
                    if (callback != null) callback.onAppRegistrationFailed(
                            "Device doesn't support Bluetooth HID profile");
                });
            }
        } catch (SecurityException e) {
            Log.e(TAG, "Permission denied for getProfileProxy", e);
            isInitialized.set(false);
            postCallback(() -> {
                if (callback != null) callback.onAppRegistrationFailed("Bluetooth permission denied");
            });
        }
    }

    /**
     * Register this app as a Bluetooth HID keyboard device.
     */
    private void registerApp(final boolean useQos) {
        final BluetoothHidDevice device = hidDevice;
        if (device == null) {
            Log.e(TAG, "Cannot register: hidDevice is null");
            sendLog("Cannot register: hidDevice is null");
            return;
        }

        sendLog("Registering app with QoS=" + useQos);

        BluetoothHidDeviceAppSdpSettings sdpSettings = new BluetoothHidDeviceAppSdpSettings(
                "HID Keyboard",
                "Composite HID Keyboard, Mouse & Media",
                "Android",
                BluetoothHidDevice.SUBCLASS1_COMBO,
                HID_DESCRIPTOR
        );

        BluetoothHidDeviceAppQosSettings outQos = null;
        if (useQos) {
            // AOSP/Bluetooth-HID 1.1 recommended 11.25ms (11250us) outQoS (phone -> host).
            // Keeping inQos null prevents Windows/macOS hosts from rejecting QoS negotiation.
            outQos = new BluetoothHidDeviceAppQosSettings(
                    BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
                    800, 9, 11250,
                    11250, BluetoothHidDeviceAppQosSettings.MAX
            );
        }
        
        try {
            boolean accepted = device.registerApp(sdpSettings, null, outQos, executor,
                    new BluetoothHidDevice.Callback() {
                        @Override
                        public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) {
                            Log.i(TAG, "onAppStatusChanged: registered=" + registered +
                                    ", pluggedDevice=" + (pluggedDevice != null ? pluggedDevice.getAddress() : "null"));
                            sendLog("onAppStatusChanged: registered=" + registered);

                            isRegistered.set(registered);
                            if (registered) {
                                postCallback(() -> {
                                    if (callback != null) callback.onAppRegistered();
                                });
                            } else {
                                if (useQos) {
                                    Log.w(TAG, "Registration failed with QoS in callback. Retrying without QoS.");
                                    sendLog("Registration failed with QoS. Retrying without QoS in 500ms.");
                                    mainHandler.postDelayed(() -> executor.execute(() -> registerApp(false)), 500);
                                } else {
                                    if (isInitialized.get()) {
                                        postCallback(() -> {
                                            if (callback != null) callback.onAppRegistrationFailed(
                                                    "HID app was unregistered by the system");
                                        });
                                    }
                                }
                            }
                        }

                        @Override
                        public void onConnectionStateChanged(BluetoothDevice device, int state) {
                            String stateStr;
                            switch (state) {
                                case BluetoothProfile.STATE_CONNECTED: stateStr = "CONNECTED"; break;
                                case BluetoothProfile.STATE_CONNECTING: stateStr = "CONNECTING"; break;
                                case BluetoothProfile.STATE_DISCONNECTED: stateStr = "DISCONNECTED"; break;
                                case BluetoothProfile.STATE_DISCONNECTING: stateStr = "DISCONNECTING"; break;
                                default: stateStr = "UNKNOWN(" + state + ")"; break;
                            }
                            Log.i(TAG, "onConnectionStateChanged: " + stateStr +
                                    " device=" + (device != null ? device.getAddress() : "null"));
                            sendLog("Connection state: " + stateStr + " (" + (device != null ? device.getAddress() : "null") + ")");

                            postCallback(() -> {
                                switch (state) {
                                    case BluetoothProfile.STATE_CONNECTED:
                                        connectedDevice = device;
                                        isConnecting.set(false);
                                        if (callback != null) callback.onDeviceConnected(device);
                                        break;
                                    case BluetoothProfile.STATE_CONNECTING:
                                        isConnecting.set(true);
                                        if (callback != null) callback.onDeviceConnecting(device);
                                        break;
                                    case BluetoothProfile.STATE_DISCONNECTED:
                                        connectedDevice = null;
                                        isConnecting.set(false);
                                        if (callback != null) callback.onDeviceDisconnected(device);
                                        break;
                                    case BluetoothProfile.STATE_DISCONNECTING:
                                        isConnecting.set(false);
                                        break;
                                }
                            });
                        }

                        @Override
                        public void onGetReport(BluetoothDevice device, byte type, byte id, int bufferSize) {
                            Log.d(TAG, "onGetReport: type=" + type + " id=" + id);
                            sendLog("Host requested GET_REPORT (type=" + type + ")");
                            BluetoothHidDevice hid = hidDevice;
                            if (hid != null) {
                                try {
                                    byte[] report;
                                    byte replyId = (id == 0) ? (byte) 1 : id;
                                    if (type == BluetoothHidDevice.REPORT_TYPE_OUTPUT) {
                                        report = new byte[]{0x00};
                                    } else if (replyId == 2) {
                                        report = new byte[]{0, 0, 0, 0};
                                    } else if (replyId == 3) {
                                        report = new byte[]{0, 0};
                                    } else {
                                        report = KeyboardTranslator.buildEmptyReport();
                                    }
                                    hid.replyReport(device, type, replyId, report);
                                } catch (SecurityException e) {
                                    Log.e(TAG, "SecurityException in onGetReport", e);
                                }
                            }
                        }

                        @Override
                        public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {
                            Log.d(TAG, "onSetReport: type=" + type + " id=" + id);
                            sendLog("Host requested SET_REPORT (type=" + type + ")");
                            BluetoothHidDevice hid = hidDevice;
                            if (hid != null) {
                                try {
                                    hid.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS);
                                } catch (SecurityException e) {
                                    Log.e(TAG, "SecurityException in onSetReport", e);
                                }
                            }
                        }

                        @Override
                        public void onSetProtocol(BluetoothDevice device, byte protocol) {
                            Log.d(TAG, "onSetProtocol: protocol=" + protocol);
                            sendLog("Host requested SET_PROTOCOL (protocol=" + protocol + ")");
                            BluetoothHidDevice hid = hidDevice;
                            if (hid != null) {
                                try {
                                    hid.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS);
                                } catch (SecurityException e) {
                                    Log.e(TAG, "SecurityException in onSetProtocol", e);
                                }
                            }
                        }

                        @Override
                        public void onInterruptData(BluetoothDevice device, byte reportId, byte[] data) {
                            Log.d(TAG, "onInterruptData: reportId=" + reportId +
                                    " dataLen=" + (data != null ? data.length : 0));
                        }
                    });
            
            Log.i(TAG, "registerApp() accepted=" + accepted);
            sendLog("registerApp() framework accepted: " + accepted);
            if (!accepted) {
                if (useQos) {
                    Log.w(TAG, "device.registerApp returned false with QoS. Falling back to no QoS immediately.");
                    sendLog("device.registerApp returned false with QoS. Retrying without QoS.");
                    postCallback(() -> registerApp(false));
                } else {
                    postCallback(() -> {
                        if (callback != null) callback.onAppRegistrationFailed("Framework rejected HID registration (returned false)");
                    });
                }
            }
        } catch (SecurityException e) {
            Log.e(TAG, "Permission denied in registerApp", e);
            postCallback(() -> {
                if (callback != null) callback.onAppRegistrationFailed("Bluetooth permission denied");
            });
        } catch (Exception e) {
            Log.e(TAG, "Unexpected error in registerApp", e);
            postCallback(() -> {
                if (callback != null) callback.onAppRegistrationFailed("Error: " + e.getMessage());
            });
        }
    }

    /**
     * Connect to a paired Bluetooth device.
     * Returns true if the connection was initiated (does NOT mean connected yet).
     */
    public boolean connectToDevice(BluetoothDevice device) {
        final BluetoothHidDevice hid = hidDevice;
        if (hid == null) {
            Log.e(TAG, "Cannot connect: HID profile not available");
            return false;
        }
        if (!isRegistered.get()) {
            Log.e(TAG, "Cannot connect: HID app not registered");
            return false;
        }
        if (isConnecting.get()) {
            Log.w(TAG, "Connection already in progress");
            return false;
        }
        // If already connected to a different device, disconnect first
        BluetoothDevice current = connectedDevice;
        if (current != null) {
            Log.w(TAG, "Disconnecting from current device before connecting to new one");
            try {
                hid.disconnect(current);
            } catch (SecurityException e) {
                Log.e(TAG, "Failed to disconnect current device", e);
            }
            connectedDevice = null;
            try { Thread.sleep(300); } catch (InterruptedException ignored) {}
        }

        isConnecting.set(true);
        try {
            boolean initiated = hid.connect(device);
            Log.i(TAG, "connect() initiated=" + initiated + " to " + device.getAddress());
            if (!initiated) {
                isConnecting.set(false);
            }
            return initiated;
        } catch (SecurityException e) {
            Log.e(TAG, "Permission denied in connect()", e);
            isConnecting.set(false);
            return false;
        }
    }

    /**
     * Disconnect from the currently connected device.
     */
    public void disconnect() {
        final BluetoothHidDevice hid = hidDevice;
        final BluetoothDevice device = connectedDevice;

        if (hid != null && device != null) {
            try {
                // Send an empty report first to release all keys
                hid.sendReport(device, 1, KeyboardTranslator.buildEmptyReport());
            } catch (SecurityException e) {
                Log.e(TAG, "Failed to send release report", e);
            }
            try {
                hid.disconnect(device);
            } catch (SecurityException e) {
                Log.e(TAG, "Permission denied in disconnect()", e);
            }
        }
        // Don't null out connectedDevice here — let the callback handle it
        // to avoid race conditions with the onConnectionStateChanged callback
        isConnecting.set(false);
    }

    /**
     * Send a single key press + release for a character.
     * 
     * IMPORTANT: The key release is in a finally block to guarantee
     * we never leave a key "stuck" on the host even if interrupted.
     */
    public void setPressReleaseGapMs(long ms) {
        this.keyPressReleaseGapMs = Math.max(4, Math.min(40, ms));
    }

    public long getPressReleaseGapMs() {
        return keyPressReleaseGapMs;
    }

    public boolean sendKey(char c) {
        return sendKeyWithModifier(c, (byte) 0x00);
    }

    public boolean sendKeyWithModifier(char c, byte extraModifier) {
        final BluetoothHidDevice hid = hidDevice;
        final BluetoothDevice device = connectedDevice;

        if (hid == null || device == null) {
            return false;
        }

        KeyboardTranslator.KeyReport keyReport = KeyboardTranslator.getKeyReport(c);
        if (keyReport == null) {
            Log.w(TAG, "No HID mapping for char: '" + c + "' (U+" +
                    String.format("%04X", (int) c) + ")");
            return false;
        }

        boolean sent = false;
        try {
            byte combinedMod = (byte) (keyReport.modifier | extraModifier);
            byte[] pressReport = KeyboardTranslator.buildReport(combinedMod, keyReport.keyCode);
            synchronized (reportLock) {
                sent = hid.sendReport(device, 1, pressReport);
            }
            Thread.sleep(keyPressReleaseGapMs);
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException sending key press", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            try {
                synchronized (reportLock) {
                    hid.sendReport(device, 1, KeyboardTranslator.buildEmptyReport());
                }
            } catch (SecurityException e) {
                Log.e(TAG, "SecurityException sending key release", e);
            }
        }

        return sent;
    }

    /**
     * Send an arbitrary 8-byte HID key press + release (e.g., Esc, Tab, Enter, Ctrl+C, Cmd+Space).
     */
    public boolean sendRawHidKey(byte modifier, byte keyCode) {
        final BluetoothHidDevice hid = hidDevice;
        final BluetoothDevice device = connectedDevice;
        if (hid == null || device == null) {
            return false;
        }
        boolean sent = false;
        try {
            byte[] pressReport = KeyboardTranslator.buildReport(modifier, keyCode);
            synchronized (reportLock) {
                sent = hid.sendReport(device, 1, pressReport);
            }
            Thread.sleep(keyPressReleaseGapMs);
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException sending raw HID key", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            try {
                synchronized (reportLock) {
                    hid.sendReport(device, 1, KeyboardTranslator.buildEmptyReport());
                }
            } catch (SecurityException e) {
                Log.e(TAG, "SecurityException releasing raw HID key", e);
            }
        }
        return sent;
    }

    /**
     * Send a standard 4-byte relative mouse report (Report ID 2: buttons, dx, dy, wheel).
     * Synchronized to prevent concurrent L2CAP interleaving with keyboard reports.
     * Supports horizontal scroll emulation via Shift+Wheel when wheelH != 0 and wheelV == 0.
     */
    public boolean sendMouseReport(int buttons, int dx, int dy, int wheelV, int wheelH) {
        final BluetoothHidDevice hid = hidDevice;
        final BluetoothDevice device = connectedDevice;
        if (hid == null || device == null) return false;

        boolean hScrollEmulate = (wheelH != 0 && wheelV == 0 && dx == 0 && dy == 0);
        int effWheel = hScrollEmulate ? wheelH : wheelV;
        try {
            synchronized (reportLock) {
                mouseReportBuf[0] = (byte) (buttons & 0x07);
                mouseReportBuf[1] = (byte) Math.max(-127, Math.min(127, dx));
                mouseReportBuf[2] = (byte) Math.max(-127, Math.min(127, dy));
                mouseReportBuf[3] = (byte) Math.max(-127, Math.min(127, effWheel));
                if (hScrollEmulate) {
                    hid.sendReport(device, 1, KeyboardTranslator.buildReport((byte) 0x02, (byte) 0x00));
                }
                boolean ok = hid.sendReport(device, 2, mouseReportBuf);
                if (hScrollEmulate) {
                    hid.sendReport(device, 1, KeyboardTranslator.buildEmptyReport());
                }
                return ok;
            }
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException sending mouse report", e);
            return false;
        }
    }

    public boolean sendMouseClick(int buttonMask) {
        if (!sendMouseReport(buttonMask, 0, 0, 0, 0)) return false;
        try {
            Thread.sleep(10);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return sendMouseReport(0, 0, 0, 0, 0);
    }

    /**
     * Send a 16-bit Consumer Control usage (Report ID 3) for MacBook/Windows media & brightness keys.
     */
    public boolean sendConsumerKey(int usage16) {
        final BluetoothHidDevice hid = hidDevice;
        final BluetoothDevice device = connectedDevice;
        if (hid == null || device == null) return false;
        byte[] press = new byte[]{(byte) (usage16 & 0xFF), (byte) ((usage16 >> 8) & 0xFF)};
        byte[] release = new byte[]{0x00, 0x00};
        boolean sent = false;
        try {
            synchronized (reportLock) {
                sent = hid.sendReport(device, 3, press);
            }
            Thread.sleep(14);
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException sending consumer key", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            try {
                synchronized (reportLock) {
                    hid.sendReport(device, 3, release);
                }
            } catch (SecurityException ignored) {}
        }
        return sent;
    }

    /**
     * Send a release-all-keys report across Keyboard (ID 1), Mouse (ID 2), and Consumer (ID 3).
     */
    public void releaseAllKeys() {
        final BluetoothHidDevice hid = hidDevice;
        final BluetoothDevice device = connectedDevice;
        if (hid != null && device != null) {
            try {
                synchronized (reportLock) {
                    hid.sendReport(device, 1, KeyboardTranslator.buildEmptyReport());
                    hid.sendReport(device, 2, new byte[]{0, 0, 0, 0});
                    hid.sendReport(device, 3, new byte[]{0, 0});
                }
            } catch (SecurityException e) {
                Log.e(TAG, "Failed to release all keys", e);
            }
        }
    }

    /**
     * Get the set of currently paired Bluetooth devices.
     */
    public java.util.Set<BluetoothDevice> getPairedDevices() {
        try {
            if (bluetoothAdapter != null) {
                return bluetoothAdapter.getBondedDevices();
            }
        } catch (SecurityException e) {
            Log.e(TAG, "Permission denied getting paired devices", e);
        }
        return null;
    }

    /**
     * Get device name safely (handles SecurityException).
     */
    public String getDeviceName(BluetoothDevice device) {
        if (device == null) return "Unknown";
        try {
            String name = device.getName();
            return (name != null && !name.isEmpty()) ? name : device.getAddress();
        } catch (SecurityException e) {
            return device.getAddress();
        }
    }

    public boolean isConnected() {
        return connectedDevice != null;
    }

    public boolean isConnecting() {
        return isConnecting.get();
    }

    public boolean isRegistered() {
        return isRegistered.get();
    }

    public BluetoothDevice getConnectedDevice() {
        return connectedDevice;
    }

    /**
     * Full cleanup: disconnect, unregister, close proxy.
     */
    public void cleanup() {
        cleanupInternal(true);
    }

    private void cleanupInternal(boolean resetInitFlag) {
        final BluetoothHidDevice hid = hidDevice;
        if (hid != null) {
            // Release all keys first
            BluetoothDevice device = connectedDevice;
            if (device != null) {
                try {
                    hid.sendReport(device, 0, KeyboardTranslator.buildEmptyReport());
                } catch (SecurityException ignored) {}
                try {
                    hid.disconnect(device);
                } catch (SecurityException ignored) {}
            }
            try {
                hid.unregisterApp();
            } catch (SecurityException ignored) {}

            if (bluetoothAdapter != null) {
                try {
                    bluetoothAdapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid);
                } catch (Exception ignored) {}
            }
        }

        hidDevice = null;
        connectedDevice = null;
        isRegistered.set(false);
        isConnecting.set(false);
        if (resetInitFlag) {
            isInitialized.set(false);
        }

        Log.i(TAG, "Cleanup complete");
    }

    /**
     * Post a callback to the main thread safely.
     */
    private void postCallback(Runnable r) {
        mainHandler.post(r);
    }
    
    /**
     * Send log message to UI.
     */
    private void sendLog(String message) {
        postCallback(() -> {
            if (callback != null) callback.onLog(message);
        });
    }
}
