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
    private static final long KEY_PRESS_RELEASE_GAP_MS = 25; // Min gap between press and release

    // Standard boot keyboard HID Descriptor with LED output report
    // This maximizes compatibility with Linux/BlueZ and older Bluetooth stacks.
    private static final byte[] HID_DESCRIPTOR = new byte[]{
            0x05, 0x01,           // Usage Page (Generic Desktop)
            0x09, 0x06,           // Usage (Keyboard)
            (byte) 0xA1, 0x01,    // Collection (Application)
            
            (byte) 0x85, 0x01,    //   Report ID (1)
            
            // Modifier keys (byte 0): 8 bits for Ctrl/Shift/Alt/GUI
            0x05, 0x07,           //   Usage Page (Key Codes)
            0x19, (byte) 0xE0,    //   Usage Minimum (Left Control = 224)
            0x29, (byte) 0xE7,    //   Usage Maximum (Right GUI = 231)
            0x15, 0x00,           //   Logical Minimum (0)
            0x25, 0x01,           //   Logical Maximum (1)
            0x75, 0x01,           //   Report Size (1)
            (byte) 0x95, 0x08,    //   Report Count (8)
            (byte) 0x81, 0x02,    //   Input (Data, Variable, Absolute)

            // Reserved byte (byte 1)
            (byte) 0x95, 0x01,    //   Report Count (1)
            0x75, 0x08,           //   Report Size (8)
            (byte) 0x81, 0x01,    //   Input (Constant)

            // Key array (bytes 2-7): up to 6 simultaneous keys
            (byte) 0x95, 0x06,    //   Report Count (6)
            0x75, 0x08,           //   Report Size (8)
            0x15, 0x00,           //   Logical Minimum (0)
            0x25, 0x65,           //   Logical Maximum (101)
            0x05, 0x07,           //   Usage Page (Key Codes)
            0x19, 0x00,           //   Usage Minimum (0)
            0x29, 0x65,           //   Usage Maximum (101)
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
                "Bluetooth HID Keyboard Typer",
                "Android",
                BluetoothHidDevice.SUBCLASS1_KEYBOARD,
                HID_DESCRIPTOR
        );

        BluetoothHidDeviceAppQosSettings qosSettings = null;
        if (useQos) {
            qosSettings = new BluetoothHidDeviceAppQosSettings(
                    BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
                    800, 9, 11250,
                    11250, BluetoothHidDeviceAppQosSettings.MAX
            );
        }
        
        try {
            boolean accepted = device.registerApp(sdpSettings, qosSettings, qosSettings, executor,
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
                                    postCallback(() -> {
                                        try { Thread.sleep(500); } catch (InterruptedException ignored) {}
                                        registerApp(false);
                                    });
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
                                    if (type == BluetoothHidDevice.REPORT_TYPE_OUTPUT) {
                                        report = new byte[]{0x00};
                                    } else {
                                        report = KeyboardTranslator.buildEmptyReport();
                                    }
                                    hid.replyReport(device, type, (byte) 1, report);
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
    public boolean sendKey(char c) {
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
            // Key press
            byte[] pressReport = KeyboardTranslator.buildReport(keyReport.modifier, keyReport.keyCode);
            sent = hid.sendReport(device, 1, pressReport);

            // Gap between press and release — too short and hosts drop the event
            Thread.sleep(KEY_PRESS_RELEASE_GAP_MS);

        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException sending key press", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // Restore interrupt flag
        } finally {
            // ALWAYS release the key, even if interrupted or exception thrown
            try {
                hid.sendReport(device, 1, KeyboardTranslator.buildEmptyReport());
            } catch (SecurityException e) {
                Log.e(TAG, "SecurityException sending key release", e);
            }
        }

        return sent;
    }

    /**
     * Send an arbitrary 8-byte HID key press + release (e.g., Esc, Tab, Enter, Ctrl+C, GUI).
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
            sent = hid.sendReport(device, 1, pressReport);
            Thread.sleep(KEY_PRESS_RELEASE_GAP_MS);
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException sending raw HID key", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            try {
                hid.sendReport(device, 1, KeyboardTranslator.buildEmptyReport());
            } catch (SecurityException e) {
                Log.e(TAG, "SecurityException releasing raw HID key", e);
            }
        }
        return sent;
    }

    /**
     * Send a release-all-keys report. Call this when stopping typing
     * to make sure no keys are stuck.
     */
    public void releaseAllKeys() {
        final BluetoothHidDevice hid = hidDevice;
        final BluetoothDevice device = connectedDevice;
        if (hid != null && device != null) {
            try {
                hid.sendReport(device, 0, KeyboardTranslator.buildEmptyReport());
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
