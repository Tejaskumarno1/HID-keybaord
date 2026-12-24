package com.tejas.hidkeyboard;

import android.util.Log;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Manages USB HID Gadget keyboard emulation.
 * 
 * This requires ROOT access on the Android device.
 * It configures the Linux USB Gadget subsystem to create a HID keyboard device,
 * then writes 8-byte HID reports to /dev/hidg0.
 * 
 * When the phone is connected via USB cable to a laptop,
 * the laptop sees it as a real USB keyboard.
 */
public class UsbHidManager {

    private static final String TAG = "UsbHidManager";
    private static final String HID_DEVICE = "/dev/hidg0";
    
    // ConfigFS paths for USB gadget
    private static final String GADGET_BASE = "/config/usb_gadget/g1";
    private static final String CONFIGFS_PATH = "/sys/kernel/config/usb_gadget/g1";

    public interface UsbCallback {
        void onUsbReady();
        void onUsbError(String error);
        void onUsbStatusChanged(String status);
    }

    private UsbCallback callback;
    private boolean isSetup = false;
    private boolean hasRoot = false;
    private OutputStream hidOutputStream = null;

    public void setCallback(UsbCallback callback) {
        this.callback = callback;
    }

    /**
     * Check if the device has root access.
     */
    public boolean checkRoot() {
        try {
            Process process = Runtime.getRuntime().exec("su -c echo root_check");
            int exitCode = process.waitFor();
            hasRoot = (exitCode == 0);
            return hasRoot;
        } catch (Exception e) {
            Log.e(TAG, "Root check failed", e);
            hasRoot = false;
            return false;
        }
    }

    /**
     * Setup the USB HID gadget.
     * This creates a USB HID keyboard function via ConfigFS.
     */
    public void setupUsbGadget() {
        new Thread(() -> {
            notifyStatus("Checking root access...");

            if (!checkRoot()) {
                notifyError("Root access is required for USB HID mode.\n\nPlease root your device or use Bluetooth mode instead.");
                return;
            }

            notifyStatus("Root access confirmed. Setting up USB HID gadget...");

            try {
                // First check if /dev/hidg0 already exists (gadget may already be configured)
                if (new File(HID_DEVICE).exists()) {
                    notifyStatus("USB HID device already exists at " + HID_DEVICE);
                    isSetup = true;
                    openHidDevice();
                    if (callback != null) {
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> callback.onUsbReady());
                    }
                    return;
                }

                // Configure USB Gadget via ConfigFS
                String configScript = buildGadgetConfigScript();
                boolean success = executeRootCommand(configScript);

                if (success && new File(HID_DEVICE).exists()) {
                    isSetup = true;
                    openHidDevice();
                    notifyStatus("USB HID keyboard ready!");
                    if (callback != null) {
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> callback.onUsbReady());
                    }
                } else {
                    // Try alternative legacy method
                    notifyStatus("ConfigFS method failed, trying legacy gadget...");
                    success = setupLegacyGadget();
                    
                    if (success) {
                        isSetup = true;
                        openHidDevice();
                        notifyStatus("USB HID keyboard ready (legacy mode)!");
                        if (callback != null) {
                            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> callback.onUsbReady());
                        }
                    } else {
                        notifyError("Failed to setup USB HID gadget.\n\nYour kernel may not support USB gadget/ConfigFS.\nTry Bluetooth mode instead.");
                    }
                }

            } catch (Exception e) {
                Log.e(TAG, "USB Gadget setup failed", e);
                notifyError("USB setup error: " + e.getMessage());
            }
        }).start();
    }

    /**
     * Build the shell script to configure USB HID gadget via ConfigFS.
     */
    private String buildGadgetConfigScript() {
        // HID Report Descriptor for a standard keyboard (same as Bluetooth version)
        String hidDescriptorHex = 
                "\\x05\\x01" +  // Usage Page (Generic Desktop)
                "\\x09\\x06" +  // Usage (Keyboard)
                "\\xa1\\x01" +  // Collection (Application)
                "\\x05\\x07" +  // Usage Page (Key Codes)
                "\\x19\\xe0" +  // Usage Min (Left Control)
                "\\x29\\xe7" +  // Usage Max (Right GUI)
                "\\x15\\x00" +  // Logical Min (0)
                "\\x25\\x01" +  // Logical Max (1)
                "\\x75\\x01" +  // Report Size (1)
                "\\x95\\x08" +  // Report Count (8)
                "\\x81\\x02" +  // Input (Data, Variable, Absolute) - Modifiers
                "\\x95\\x01" +  // Report Count (1)
                "\\x75\\x08" +  // Report Size (8)
                "\\x81\\x01" +  // Input (Constant) - Reserved byte
                "\\x95\\x06" +  // Report Count (6)
                "\\x75\\x08" +  // Report Size (8)
                "\\x15\\x00" +  // Logical Min (0)
                "\\x25\\x65" +  // Logical Max (101)
                "\\x05\\x07" +  // Usage Page (Key Codes)
                "\\x19\\x00" +  // Usage Min (0)
                "\\x29\\x65" +  // Usage Max (101)
                "\\x81\\x00" +  // Input (Data, Array) - Keys
                "\\xc0";        // End Collection

        StringBuilder sb = new StringBuilder();

        // Mount ConfigFS if not already mounted
        sb.append("mount -t configfs none /sys/kernel/config 2>/dev/null\n");

        // Create gadget directory
        sb.append("mkdir -p ").append(CONFIGFS_PATH).append("\n");

        // Set USB IDs (use generic HID keyboard IDs)
        sb.append("echo 0x1d6b > ").append(CONFIGFS_PATH).append("/idVendor\n");   // Linux Foundation
        sb.append("echo 0x0104 > ").append(CONFIGFS_PATH).append("/idProduct\n");  // Multifunction Composite Gadget
        sb.append("echo 0x0100 > ").append(CONFIGFS_PATH).append("/bcdDevice\n");
        sb.append("echo 0x0200 > ").append(CONFIGFS_PATH).append("/bcdUSB\n");

        // Create English strings
        sb.append("mkdir -p ").append(CONFIGFS_PATH).append("/strings/0x409\n");
        sb.append("echo 'HIDKeyboardTyper' > ").append(CONFIGFS_PATH).append("/strings/0x409/serialnumber\n");
        sb.append("echo 'Android' > ").append(CONFIGFS_PATH).append("/strings/0x409/manufacturer\n");
        sb.append("echo 'HID Keyboard' > ").append(CONFIGFS_PATH).append("/strings/0x409/product\n");

        // Create HID function
        sb.append("mkdir -p ").append(CONFIGFS_PATH).append("/functions/hid.usb0\n");
        sb.append("echo 1 > ").append(CONFIGFS_PATH).append("/functions/hid.usb0/protocol\n");    // Keyboard
        sb.append("echo 1 > ").append(CONFIGFS_PATH).append("/functions/hid.usb0/subclass\n");    // Boot Interface
        sb.append("echo 8 > ").append(CONFIGFS_PATH).append("/functions/hid.usb0/report_length\n"); // 8 bytes

        // Write HID report descriptor
        sb.append("echo -ne '").append(hidDescriptorHex).append("' > ")
          .append(CONFIGFS_PATH).append("/functions/hid.usb0/report_desc\n");

        // Create configuration
        sb.append("mkdir -p ").append(CONFIGFS_PATH).append("/configs/c.1/strings/0x409\n");
        sb.append("echo 'HID Keyboard Config' > ").append(CONFIGFS_PATH).append("/configs/c.1/strings/0x409/configuration\n");
        sb.append("echo 120 > ").append(CONFIGFS_PATH).append("/configs/c.1/MaxPower\n");

        // Link HID function to configuration
        sb.append("ln -sf ").append(CONFIGFS_PATH).append("/functions/hid.usb0 ")
          .append(CONFIGFS_PATH).append("/configs/c.1/hid.usb0 2>/dev/null\n");

        // Bind to UDC (USB Device Controller)
        sb.append("ls /sys/class/udc/ | head -1 | xargs -I{} sh -c 'echo {} > ")
          .append(CONFIGFS_PATH).append("/UDC'\n");

        // Set permissions on /dev/hidg0
        sb.append("sleep 1\n");
        sb.append("chmod 666 /dev/hidg0 2>/dev/null\n");

        return sb.toString();
    }

    /**
     * Try legacy gadget setup (for older kernels).
     */
    private boolean setupLegacyGadget() {
        String script = 
                "# Try loading g_hid module\n" +
                "modprobe g_hid 2>/dev/null || insmod /system/lib/modules/g_hid.ko 2>/dev/null\n" +
                "sleep 1\n" +
                "chmod 666 /dev/hidg0 2>/dev/null\n" +
                "test -e /dev/hidg0\n";
        
        return executeRootCommand(script);
    }

    /**
     * Execute a command as root.
     */
    private boolean executeRootCommand(String command) {
        try {
            Process process = Runtime.getRuntime().exec("su");
            DataOutputStream os = new DataOutputStream(process.getOutputStream());
            os.writeBytes(command);
            os.writeBytes("\nexit\n");
            os.flush();
            os.close();
            int exitCode = process.waitFor();
            Log.d(TAG, "Root command exit code: " + exitCode);
            return exitCode == 0;
        } catch (Exception e) {
            Log.e(TAG, "Root command execution failed", e);
            return false;
        }
    }

    /**
     * Open the HID device file for writing.
     */
    private void openHidDevice() {
        try {
            // Try direct access first
            File hidFile = new File(HID_DEVICE);
            if (hidFile.canWrite()) {
                hidOutputStream = new FileOutputStream(hidFile);
                Log.i(TAG, "Opened " + HID_DEVICE + " directly");
            } else {
                // Need root to write
                Log.i(TAG, "Will use root to write to " + HID_DEVICE);
                // We'll use su for each write in sendKey
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to open HID device", e);
        }
    }

    private volatile long keyPressReleaseGapMs = 8;

    public void setPressReleaseGapMs(long ms) {
        this.keyPressReleaseGapMs = Math.max(4, Math.min(40, ms));
    }

    /**
     * Send an arbitrary 8-byte HID key press + release via USB /dev/hidg0.
     */
    public boolean sendRawHidKey(byte modifier, byte keyCode) {
        try {
            byte[] pressReport = KeyboardTranslator.buildReport(modifier, keyCode);
            byte[] releaseReport = KeyboardTranslator.buildEmptyReport();
            if (hidOutputStream != null) {
                hidOutputStream.write(pressReport);
                hidOutputStream.flush();
                Thread.sleep(keyPressReleaseGapMs);
                hidOutputStream.write(releaseReport);
                hidOutputStream.flush();
                return true;
            } else {
                return sendKeyViaRoot(pressReport, releaseReport);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to send raw USB HID key", e);
            return false;
        }
    }

    /**
     * Send a single key press + release for a character via USB HID.
     */
    public boolean sendKey(char c) {
        return sendKeyWithModifier(c, (byte) 0x00);
    }

    public boolean sendKeyWithModifier(char c, byte extraModifier) {
        KeyboardTranslator.KeyReport keyReport = KeyboardTranslator.getKeyReport(c);
        if (keyReport == null) {
            Log.w(TAG, "No mapping for character: " + c);
            return false;
        }

        try {
            byte combinedMod = (byte) (keyReport.modifier | extraModifier);
            byte[] pressReport = KeyboardTranslator.buildReport(combinedMod, keyReport.keyCode);
            byte[] releaseReport = KeyboardTranslator.buildEmptyReport();

            if (hidOutputStream != null) {
                hidOutputStream.write(pressReport);
                hidOutputStream.flush();
                Thread.sleep(keyPressReleaseGapMs);
                hidOutputStream.write(releaseReport);
                hidOutputStream.flush();
                return true;
            } else {
                return sendKeyViaRoot(pressReport, releaseReport);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to send key", e);
            return false;
        }
    }

    /**
     * Send key reports via root shell (fallback method).
     */
    private boolean sendKeyViaRoot(byte[] pressReport, byte[] releaseReport) {
        try {
            // Build hex string for printf
            String pressHex = bytesToPrintfHex(pressReport);
            String releaseHex = bytesToPrintfHex(releaseReport);

            String cmd = String.format(java.util.Locale.ROOT,
                    "printf '%s' > %s && sleep 0.%03d && printf '%s' > %s",
                    pressHex, HID_DEVICE, keyPressReleaseGapMs, releaseHex, HID_DEVICE
            );

            Process process = Runtime.getRuntime().exec("su");
            DataOutputStream os = new DataOutputStream(process.getOutputStream());
            os.writeBytes(cmd + "\n");
            os.writeBytes("exit\n");
            os.flush();
            os.close();
            int exitCode = process.waitFor();
            return exitCode == 0;
        } catch (Exception e) {
            Log.e(TAG, "Root key send failed", e);
            return false;
        }
    }

    /**
     * Convert byte array to printf-compatible hex string.
     */
    private String bytesToPrintfHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("\\x%02x", b & 0xFF));
        }
        return sb.toString();
    }

    /**
     * Optimized batch key sending: keeps a persistent root shell open.
     */
    public BatchSender createBatchSender() {
        return new BatchSender();
    }

    /**
     * Persistent root shell for high-performance key sending.
     */
    public class BatchSender {
        private Process rootProcess;
        private DataOutputStream rootOs;
        private boolean isOpen = false;

        public boolean open() {
            try {
                rootProcess = Runtime.getRuntime().exec("su");
                rootOs = new DataOutputStream(rootProcess.getOutputStream());
                isOpen = true;
                return true;
            } catch (Exception e) {
                Log.e(TAG, "Failed to open batch sender", e);
                return false;
            }
        }

        public boolean sendKey(char c) {
            if (!isOpen || rootOs == null) return false;

            KeyboardTranslator.KeyReport keyReport = KeyboardTranslator.getKeyReport(c);
            if (keyReport == null) return false;

            try {
                byte[] pressReport = KeyboardTranslator.buildReport(keyReport.modifier, keyReport.keyCode);
                byte[] releaseReport = KeyboardTranslator.buildEmptyReport();

                String pressHex = bytesToPrintfHex(pressReport);
                String releaseHex = bytesToPrintfHex(releaseReport);

                rootOs.writeBytes(String.format("printf '%s' > %s\n", pressHex, HID_DEVICE));
                rootOs.writeBytes(String.format("printf '%s' > %s\n", releaseHex, HID_DEVICE));
                rootOs.flush();
                return true;
            } catch (Exception e) {
                Log.e(TAG, "Batch send failed", e);
                return false;
            }
        }

        public void close() {
            try {
                if (rootOs != null) {
                    rootOs.writeBytes("exit\n");
                    rootOs.flush();
                    rootOs.close();
                }
                if (rootProcess != null) {
                    rootProcess.waitFor();
                }
            } catch (Exception e) {
                Log.e(TAG, "Error closing batch sender", e);
            }
            isOpen = false;
        }
    }

    public boolean isSetup() {
        return isSetup;
    }

    public boolean hasRoot() {
        return hasRoot;
    }

    /**
     * Tear down the USB HID gadget.
     */
    public void cleanup() {
        try {
            if (hidOutputStream != null) {
                // Send empty report to release all keys
                hidOutputStream.write(KeyboardTranslator.buildEmptyReport());
                hidOutputStream.flush();
                hidOutputStream.close();
                hidOutputStream = null;
            }
        } catch (Exception e) {
            Log.e(TAG, "Error during cleanup", e);
        }

        // Optionally tear down gadget (uncomment if you want to clean up)
        // teardownGadget();
    }

    /**
     * Remove the USB HID gadget configuration.
     */
    @SuppressWarnings("unused")
    private void teardownGadget() {
        String script =
                "echo '' > " + CONFIGFS_PATH + "/UDC 2>/dev/null\n" +
                "rm " + CONFIGFS_PATH + "/configs/c.1/hid.usb0 2>/dev/null\n" +
                "rmdir " + CONFIGFS_PATH + "/configs/c.1/strings/0x409 2>/dev/null\n" +
                "rmdir " + CONFIGFS_PATH + "/configs/c.1 2>/dev/null\n" +
                "rmdir " + CONFIGFS_PATH + "/functions/hid.usb0 2>/dev/null\n" +
                "rmdir " + CONFIGFS_PATH + "/strings/0x409 2>/dev/null\n" +
                "rmdir " + CONFIGFS_PATH + " 2>/dev/null\n";
        executeRootCommand(script);
    }

    private void notifyStatus(String status) {
        Log.i(TAG, status);
        if (callback != null) {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> callback.onUsbStatusChanged(status));
        }
    }

    private void notifyError(String error) {
        Log.e(TAG, error);
        if (callback != null) {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> callback.onUsbError(error));
        }
    }
}
