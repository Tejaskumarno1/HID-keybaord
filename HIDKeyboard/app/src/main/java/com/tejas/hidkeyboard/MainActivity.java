package com.tejas.hidkeyboard;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.SeekBar;

import com.google.android.material.slider.Slider;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "HIDKeyboard";
    private static final int REQUEST_PERMISSIONS = 100;
    private static final int REQUEST_ENABLE_BT = 101;
    private static final String PREFS = "hid_prefs";
    private static final String PREF_LAST_IP = "last_ip";
    private static final String PREF_LAST_MODE = "last_mode";
    private static final String PREF_LAST_BT_MAC = "last_bt_mac";

    // Mode constants
    private static final int MODE_WIFI = 0;
    private static final int MODE_BLUETOOTH = 1;
    private static final int MODE_USB = 2;

    // UI
    private EditText textInput, ipInput;
    private Button btnStartStop, btnPauseResume, btnConnect, btnRefreshDevices, btnDiscoverable;
    private View btnClear, btnClearLog, btnCopyLog;
    private View helpWifi, helpBt, helpUsb;
    private Spinner deviceSpinner;
    private TextView statusText, connectionStatus, progressText, charCountText, speedLabel;
    private ProgressBar progressBar;
    private Slider speedSlider;
    private LinearLayout btSection, wifiSection, usbSection;
    private View typingSection;
    private ScrollView logScrollView;
    private TextView logText;
    private RadioGroup modeRadioGroup;

    // Managers
    private BluetoothHidManager hidManager;
    private UsbHidManager usbManager;
    private NetworkManager networkManager;
    private List<BluetoothDevice> pairedDevicesList = new ArrayList<>();

    // State
    private volatile boolean isTyping = false;
    private volatile boolean isPaused = false;
    private Thread typingThread;
    private int typingDelayMs = 50;
    private int currentMode = MODE_BLUETOOTH; // Default matches XML checked state
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        initViews();
        setupListeners();
        loadPreferences();
        requestAllPermissions();
    }

    private void initViews() {
        textInput = findViewById(R.id.text_input);
        ipInput = findViewById(R.id.ip_input);
        btnStartStop = findViewById(R.id.btn_start_stop);
        btnPauseResume = findViewById(R.id.btn_pause_resume);
        btnConnect = findViewById(R.id.btn_connect);
        btnClear = findViewById(R.id.btn_clear);
        btnClearLog = findViewById(R.id.btn_clear_log);
        btnCopyLog = findViewById(R.id.btn_copy_log);
        helpWifi = findViewById(R.id.help_wifi);
        helpBt = findViewById(R.id.help_bt);
        helpUsb = findViewById(R.id.help_usb);
        btnRefreshDevices = findViewById(R.id.btn_refresh_devices);
        btnDiscoverable = findViewById(R.id.btn_discoverable);
        deviceSpinner = findViewById(R.id.device_spinner);
        statusText = findViewById(R.id.status_text);
        connectionStatus = findViewById(R.id.connection_status);
        progressText = findViewById(R.id.progress_text);
        charCountText = findViewById(R.id.char_count_text);
        speedLabel = findViewById(R.id.speed_label);
        progressBar = findViewById(R.id.progress_bar);
        speedSlider = findViewById(R.id.speed_seekbar);
        typingSection = findViewById(R.id.typing_section);
        btSection = findViewById(R.id.bt_section);
        wifiSection = findViewById(R.id.wifi_section);
        usbSection = findViewById(R.id.usb_section);
        logScrollView = findViewById(R.id.log_scroll_view);
        logText = findViewById(R.id.log_text);
        modeRadioGroup = findViewById(R.id.mode_radio_group);

        btnStartStop.setEnabled(false);
        if (btnPauseResume != null) {
            btnPauseResume.setEnabled(false);
            btnPauseResume.setVisibility(View.GONE);
        }
        typingSection.setAlpha(0.5f);
    }

    private void setupListeners() {
        textInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(android.text.Editable s) {
                charCountText.setText(s.length() + " chars");
            }
        });


        updateSpeedLabel(50);
        speedSlider.addOnChangeListener((slider, value, fromUser) -> {
            int delay = Math.max(5, (int) value);
            typingDelayMs = delay;
            updateSpeedLabel(delay);
        });

        modeRadioGroup.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.radio_wifi) {
                setMode(MODE_WIFI);
            } else if (checkedId == R.id.radio_bluetooth) {
                setMode(MODE_BLUETOOTH);
            } else if (checkedId == R.id.radio_usb) {
                setMode(MODE_USB);
            }
        });

        btnConnect.setOnClickListener(v -> handleConnect());

        btnStartStop.setOnClickListener(v -> {
            if (isTyping) stopTyping(); else startTyping();
        });

        if (btnPauseResume != null) {
            btnPauseResume.setOnClickListener(v -> {
                if (isTyping) {
                    isPaused = !isPaused;
                    if (isPaused) {
                        btnPauseResume.setText("RESUME");
                        btnPauseResume.setBackgroundResource(R.drawable.bg_gradient_button);
                        btnPauseResume.setTextColor(android.graphics.Color.parseColor("#1F2328"));
                        updateStatus("Paused");
                        appendLog("Paused");
                    } else {
                        btnPauseResume.setText("PAUSE");
                        btnPauseResume.setBackgroundResource(R.drawable.bg_card);
                        btnPauseResume.setTextColor(android.graphics.Color.parseColor("#1F2328"));
                        updateStatus("Resumed");
                        appendLog("Resumed");
                    }
                }
            });
        }

        if (btnClear != null) {
            btnClear.setOnClickListener(v -> {
                textInput.setText("");
                progressBar.setProgress(0);
                progressText.setText("Ready");
            });
        }
        
        if (btnClearLog != null) {
            btnClearLog.setOnClickListener(v -> {
                logText.setText("");
            });
        }
        
        if (btnCopyLog != null) {
            btnCopyLog.setOnClickListener(v -> {
                String log = logText.getText().toString();
                if (!log.isEmpty()) {
                    android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                    android.content.ClipData clip = android.content.ClipData.newPlainText("HID Logs", log);
                    clipboard.setPrimaryClip(clip);
                    android.widget.Toast.makeText(this, "Logs copied to clipboard", android.widget.Toast.LENGTH_SHORT).show();
                }
            });
        }

        if (helpWifi != null) {
            helpWifi.setOnClickListener(v -> showHelpDialog("WiFi Setup Guide", 
                    "1. Connect both your phone and laptop to the same WiFi network.\n\n" +
                    "2. On your laptop, run the provided script: 'python server.py'.\n\n" +
                    "3. The script will show your laptop's IP Address (e.g., 192.168.1.5).\n\n" +
                    "4. Enter that IP Address in the field above.\n\n" +
                    "5. Tap CONNECT. The status will turn green (✅ Connected)."));
        }
        
        if (helpBt != null) {
            helpBt.setOnClickListener(v -> showHelpDialog("Bluetooth Setup Guide", 
                    "1. Turn on Bluetooth on both your phone and computer.\n\n" +
                    "2. Look for new devices in your computer's Bluetooth settings.\n\n" +
                    "3. If you don't see your phone, tap the MAKE DISCOVERABLE button here.\n\n" +
                    "4. Select your phone from the computer's Bluetooth list and Pair it.\n\n" +
                    "5. In this app, select your computer's name from the dropdown list.\n\n" +
                    "6. Tap CONNECT. Wait for the status to show '🔗 BT Connected'.\n\n" +
                    "(Note: The app will remember this device and auto-connect next time!)"));
        }
        
        if (helpUsb != null) {
            helpUsb.setOnClickListener(v -> showHelpDialog("USB Setup Guide", 
                    "1. Connect your phone to your computer using a USB data cable.\n\n" +
                    "2. Tap the SETUP USB HID button.\n\n" +
                    "3. If prompted, grant Superuser (Root) permissions to this app.\n\n" +
                    "4. The status will update to '✅ USB HID ready!'\n\n" +
                    "5. Your computer will receive text just like a physical wired keyboard.\n\n" +
                    "(Note: Requires a Rooted phone with a compatible kernel.)"));
        }

        btnRefreshDevices.setOnClickListener(v -> {
            loadPairedDevices();
            appendLog("Refreshed device list");
        });

        if (btnDiscoverable != null) {
            btnDiscoverable.setOnClickListener(v -> requestDiscoverable());
        }
    }

    private void requestDiscoverable() {
        BluetoothAdapter btAdapter = BluetoothAdapter.getDefaultAdapter();
        if (btAdapter == null) return;

        if (!btAdapter.isEnabled()) {
            appendLog("Please enable Bluetooth first!");
            return;
        }

        try {
            Intent discoverableIntent = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            discoverableIntent.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
            startActivity(discoverableIntent);
            appendLog("Requesting Bluetooth discoverability (120s)...");
        } catch (SecurityException e) {
            appendLog("Permission denied to make device discoverable");
        } catch (Exception e) {
            appendLog("Error: " + e.getMessage());
        }
    }

    private void setMode(int mode) {
        currentMode = mode;
        wifiSection.setVisibility(mode == MODE_WIFI ? View.VISIBLE : View.GONE);
        btSection.setVisibility(mode == MODE_BLUETOOTH ? View.VISIBLE : View.GONE);
        usbSection.setVisibility(mode == MODE_USB ? View.VISIBLE : View.GONE);

        // Update radio button styling
        updateRadioStyles(mode);

        // Disconnect previous
        btnStartStop.setEnabled(false);
        if (typingSection != null) typingSection.setAlpha(0.5f);
        btnConnect.setBackgroundResource(R.drawable.bg_gradient_button);
        btnConnect.setTextColor(android.graphics.Color.WHITE);

        switch (mode) {
            case MODE_WIFI:
                btnConnect.setText("CONNECT");
                updateStatus("WiFi Mode");
                updateConnectionStatus("Enter laptop IP and tap Connect");
                break;
            case MODE_BLUETOOTH:
                btnConnect.setText("CONNECT");
                updateStatus("Bluetooth Mode");
                updateConnectionStatus("Select a paired device");
                loadPairedDevices();
                break;
            case MODE_USB:
                btnConnect.setText("SETUP USB HID");
                updateStatus("USB Mode (root required)");
                updateConnectionStatus("Connect phone via USB cable first");
                break;
        }

        savePreferences();
    }

    private void showHelpDialog(String title, String message) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    private void updateRadioStyles(int mode) {
        RadioButton radioWifi = findViewById(R.id.radio_wifi);
        RadioButton radioBt = findViewById(R.id.radio_bluetooth);
        RadioButton radioUsb = findViewById(R.id.radio_usb);

        radioWifi.setBackgroundResource(mode == MODE_WIFI ? R.drawable.bg_tab_selected : R.drawable.bg_tab_unselected);
        radioWifi.setTextColor(mode == MODE_WIFI ? 0xFF0061A4 : 0xFF656D76);

        radioBt.setBackgroundResource(mode == MODE_BLUETOOTH ? R.drawable.bg_tab_selected : R.drawable.bg_tab_unselected);
        radioBt.setTextColor(mode == MODE_BLUETOOTH ? 0xFF0061A4 : 0xFF656D76);

        radioUsb.setBackgroundResource(mode == MODE_USB ? R.drawable.bg_tab_selected : R.drawable.bg_tab_unselected);
        radioUsb.setTextColor(mode == MODE_USB ? 0xFF0061A4 : 0xFF656D76);
    }

    private void updateSpeedLabel(int delayMs) {
        if (delayMs <= 5) {
            speedLabel.setText("⚡ Maximum (~200 chars/sec)");
        } else {
            int cps = 1000 / Math.max(5, delayMs);
            speedLabel.setText("🕐 " + delayMs + "ms delay (~" + cps + " chars/sec)");
        }
    }

    // ==================== PREFERENCES ====================

    private void loadPreferences() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String lastIp = prefs.getString(PREF_LAST_IP, "");
        int lastMode = prefs.getInt(PREF_LAST_MODE, MODE_BLUETOOTH);

        if (!lastIp.isEmpty() && ipInput != null) {
            ipInput.setText(lastIp);
        }

        // Set radio button checked state
        switch (lastMode) {
            case MODE_WIFI:
                ((RadioButton) findViewById(R.id.radio_wifi)).setChecked(true);
                break;
            case MODE_USB:
                ((RadioButton) findViewById(R.id.radio_usb)).setChecked(true);
                break;
            default:
                ((RadioButton) findViewById(R.id.radio_bluetooth)).setChecked(true);
                break;
        }
        // CRITICAL: Always call setMode() directly, because if the radio button
        // was already checked (e.g. BT checked in XML + saved pref is BT),
        // the RadioGroup listener does NOT fire, leaving currentMode wrong.
        setMode(lastMode);
    }

    private void savePreferences() {
        SharedPreferences.Editor editor = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
        editor.putString(PREF_LAST_IP, ipInput.getText().toString().trim());
        editor.putInt(PREF_LAST_MODE, currentMode);
        editor.apply();
    }

    // ==================== PERMISSIONS ====================

    private void requestAllPermissions() {
        List<String> perms = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT);
            perms.add(Manifest.permission.BLUETOOTH_SCAN);
            perms.add(Manifest.permission.BLUETOOTH_ADVERTISE);
        }
        perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        perms.add(Manifest.permission.INTERNET);
        perms.add(Manifest.permission.ACCESS_NETWORK_STATE);
        perms.add(Manifest.permission.ACCESS_WIFI_STATE);

        List<String> needed = new ArrayList<>();
        for (String p : perms) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                needed.add(p);
            }
        }

        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), REQUEST_PERMISSIONS);
        } else {
            onPermissionsReady();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_PERMISSIONS) onPermissionsReady();
    }

    private void onPermissionsReady() {
        networkManager = new NetworkManager();
        usbManager = new UsbHidManager();
        initBluetooth();
        // Auto-load paired devices now that permissions are granted
        loadPairedDevices();
        appendLog("Ready. Select mode and connect.");
    }

    // ==================== CONNECTION ====================

    private void handleConnect() {
        switch (currentMode) {
            case MODE_WIFI:
                handleWifiConnect();
                break;
            case MODE_BLUETOOTH:
                handleBtConnect();
                break;
            case MODE_USB:
                handleUsbConnect();
                break;
        }
    }

    // --- WiFi ---
    private void handleWifiConnect() {
        if (networkManager != null && networkManager.isConnected()) {
            networkManager.disconnect();
            btnConnect.setText("CONNECT");
            btnConnect.setBackgroundResource(R.drawable.bg_gradient_button);
            btnStartStop.setEnabled(false);
            typingSection.setAlpha(0.5f);
            updateStatus("📶 Disconnected");
            appendLog("WiFi disconnected by user");
            return;
        }

        String ip = ipInput.getText().toString().trim();
        if (ip.isEmpty()) {
            updateStatus("⚠️ Enter your laptop's IP address");
            return;
        }

        savePreferences();
        updateStatus("⏳ Connecting to " + ip + "...");
        appendLog("Connecting to " + ip + ":7654...");

        networkManager.setCallback(new NetworkManager.NetworkCallback() {
            @Override
            public void onConnected(String host) {
                updateStatus("✅ Connected to " + host);
                updateConnectionStatus("WiFi connected — ready to type!");
                btnConnect.setText("DISCONNECT");
                btnConnect.setBackgroundResource(R.drawable.bg_button_danger);
                btnStartStop.setEnabled(true);
                typingSection.setAlpha(1.0f);
                appendLog("✅ Connected to " + host);
                vibrate();
            }

            @Override
            public void onDisconnected() {
                updateStatus("🔌 WiFi disconnected");
                updateConnectionStatus("Disconnected");
                btnConnect.setText("CONNECT");
                btnConnect.setBackgroundResource(R.drawable.bg_gradient_button);
                btnStartStop.setEnabled(false);
                typingSection.setAlpha(0.5f);
                if (isTyping) stopTyping();
            }

            @Override
            public void onError(String error) {
                updateStatus("❌ Connection failed");
                updateConnectionStatus(error);
                appendLog("❌ " + error);
            }

            @Override
            public void onStatus(String status) {
                appendLog("WiFi: " + status);
            }
        });

        networkManager.connect(ip);
    }

    // --- Bluetooth ---
    private void handleBtConnect() {
        if (hidManager != null && hidManager.isConnected()) {
            hidManager.disconnect();
            btnConnect.setText("CONNECT");
            btnConnect.setBackgroundResource(R.drawable.bg_gradient_button);
            btnStartStop.setEnabled(false);
            if (typingSection != null) typingSection.setAlpha(0.5f);
            appendLog("BT disconnected by user");
            return;
        }

        if (hidManager == null || !hidManager.isRegistered()) {
            updateStatus("⚠️ BT HID not registered — wait or restart");
            appendLog("Error: BT HID not registered yet");
            return;
        }

        int pos = deviceSpinner.getSelectedItemPosition();
        if (pos < 0 || pos >= pairedDevicesList.size()) {
            updateStatus("⚠️ Select a device first");
            appendLog("Error: No device selected");
            return;
        }

        BluetoothDevice device = pairedDevicesList.get(pos);
        String name = hidManager.getDeviceName(device);
        updateStatus("⏳ Connecting to " + name + "...");
        appendLog("Connecting to " + name + "...");

        if (!hidManager.connectToDevice(device)) {
            updateStatus("Connection failed");
            appendLog("TIP: On Linux/Mac, try connecting FROM the host's BT settings");
            appendLog("TIP: Or tap 'Wait for Host' below");
            btnConnect.setEnabled(true);
        }
    }

    // --- USB ---
    private void handleUsbConnect() {
        if (usbManager != null && usbManager.isSetup()) {
            usbManager.cleanup();
            btnConnect.setText("SETUP USB HID");
            btnConnect.setBackgroundResource(R.drawable.bg_gradient_button);
            btnStartStop.setEnabled(false);
            if (typingSection != null) typingSection.setAlpha(0.5f);
            appendLog("USB disconnected by user");
            return;
        }

        updateStatus("⏳ Setting up USB HID (needs root)...");
        usbManager.setCallback(new UsbHidManager.UsbCallback() {
            @Override
            public void onUsbReady() {
                updateStatus("✅ USB HID ready!");
                updateConnectionStatus("USB HID active");
                btnConnect.setText("DISABLE USB");
                btnConnect.setBackgroundResource(R.drawable.bg_button_danger);
                btnStartStop.setEnabled(true);
                if (typingSection != null) typingSection.setAlpha(1.0f);
                vibrate();
            }

            @Override
            public void onUsbError(String error) {
                updateStatus("❌ USB Error");
                updateConnectionStatus(error);
                appendLog("❌ " + error);
            }

            @Override
            public void onUsbStatusChanged(String status) {
                appendLog("USB: " + status);
            }
        });
        usbManager.setupUsbGadget();
    }

    // ==================== BLUETOOTH INIT ====================

    private void initBluetooth() {
        hidManager = new BluetoothHidManager(this);
        if (!hidManager.isBluetoothAvailable() || !hidManager.isBluetoothEnabled()) {
            appendLog("Bluetooth not available/enabled");
            return;
        }

        hidManager.setCallback(new BluetoothHidManager.ConnectionCallback() {
            @Override
            public void onAppRegistered() {
                appendLog("BT HID registered");
                updateStatus("✅ BT HID registered");
                if (currentMode == MODE_BLUETOOTH) {
                    loadPairedDevices();
                    // Auto-connect to the last successfully connected device
                    SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
                    String lastMac = prefs.getString(PREF_LAST_BT_MAC, null);
                    int pos = -1;
                    if (lastMac != null) {
                        for (int i = 0; i < pairedDevicesList.size(); i++) {
                            if (pairedDevicesList.get(i).getAddress().equals(lastMac)) {
                                pos = i;
                                break;
                            }
                        }
                    }

                    if (pos >= 0 && pos < pairedDevicesList.size()) {
                        deviceSpinner.setSelection(pos);
                        BluetoothDevice device = pairedDevicesList.get(pos);
                        appendLog("Auto-connecting to last device: " + hidManager.getDeviceName(device) + "...");
                        if (!hidManager.connectToDevice(device)) {
                            appendLog("Auto-connect failed. Please select manually.");
                        }
                    } else if (!pairedDevicesList.isEmpty()) {
                        deviceSpinner.setSelection(0);
                    }
                }
            }

            @Override
            public void onAppRegistrationFailed(String reason) {
                appendLog("BT HID registration failed: " + reason);
                updateStatus("❌ BT Registration Failed");
            }

            @Override
            public void onDeviceConnected(BluetoothDevice device) {
                String name = hidManager.getDeviceName(device);
                updateStatus("🔗 BT Connected: " + name);
                updateConnectionStatus("Connected: " + name);
                btnConnect.setText("DISCONNECT");
                btnConnect.setBackgroundResource(R.drawable.bg_button_danger);
                btnStartStop.setEnabled(true);
                if (typingSection != null) typingSection.setAlpha(1.0f);
                appendLog("🔗 Connected to " + name);

                // Save last connected MAC
                SharedPreferences.Editor editor = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
                editor.putString(PREF_LAST_BT_MAC, device.getAddress());
                editor.apply();

                vibrate();
            }

            @Override
            public void onDeviceDisconnected(BluetoothDevice device) {
                updateStatus("BT Disconnected");
                updateConnectionStatus("Disconnected");
                appendLog("🔌 BT Disconnected from " + hidManager.getDeviceName(device));
                btnConnect.setText("CONNECT");
                btnConnect.setBackgroundResource(R.drawable.bg_gradient_button);
                btnConnect.setEnabled(true);
                btnStartStop.setEnabled(false);
                if (typingSection != null) typingSection.setAlpha(0.5f);
                if (isTyping) stopTyping();
            }

            @Override
            public void onDeviceConnecting(BluetoothDevice device) {
                updateStatus("⏳ BT Connecting...");
                appendLog("⏳ BT Connecting to " + hidManager.getDeviceName(device));
                btnConnect.setEnabled(false);
            }

            @Override
            public void onProfileReady() {
                appendLog("BT HID profile ready");
                btnConnect.setEnabled(true);
            }

            @Override
            public void onProfileDisconnected() {
                appendLog("BT HID profile lost");
                btnConnect.setEnabled(true);
            }

            @Override
            public void onLog(String message) {
                appendLog("[BT] " + message);
            }
        });

        hidManager.init();
    }

    private void loadPairedDevices() {
        pairedDevicesList.clear();

        BluetoothAdapter btAdapter = BluetoothAdapter.getDefaultAdapter();
        java.util.Set<BluetoothDevice> paired = null;
        if (btAdapter != null && btAdapter.isEnabled()) {
            try {
                paired = btAdapter.getBondedDevices();
            } catch (SecurityException e) {
                appendLog("BT permission denied — grant in Settings");
            }
        }

        if (paired != null && !paired.isEmpty()) {
            for (BluetoothDevice d : paired) {
                pairedDevicesList.add(d);
            }
        }

        if (pairedDevicesList.isEmpty()) {
            // Show a simple "no devices" entry
            List<String> names = new ArrayList<>();
            names.add("No paired devices found");
            ArrayAdapter<String> emptyAdapter = new ArrayAdapter<>(this,
                    R.layout.spinner_item, names);
            emptyAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
            deviceSpinner.setAdapter(emptyAdapter);
        } else {
            DeviceSpinnerAdapter adapter = new DeviceSpinnerAdapter(this, pairedDevicesList);
            deviceSpinner.setAdapter(adapter);
        }
    }

    // ==================== TYPING ====================

    private void startTyping() {
        String text = textInput.getText().toString();
        if (text.isEmpty()) {
            updateStatus("⚠️ Enter text first");
            return;
        }

        // Verify connection
        switch (currentMode) {
            case MODE_WIFI:
                if (networkManager == null || !networkManager.isConnected()) {
                    updateStatus("⚠️ Not connected — tap Connect first");
                    appendLog("Typing failed: WiFi not connected");
                    return;
                }
                break;
            case MODE_BLUETOOTH:
                if (hidManager == null || !hidManager.isConnected()) {
                    updateStatus("⚠️ BT not connected");
                    appendLog("Typing failed: BT not connected");
                    return;
                }
                break;
            case MODE_USB:
                if (usbManager == null || !usbManager.isSetup()) {
                    updateStatus("⚠️ USB not ready");
                    appendLog("Typing failed: USB not ready");
                    return;
                }
                break;
        }

        isTyping = true;
        isPaused = false;
        btnStartStop.setText("STOP");
        btnStartStop.setBackgroundResource(R.drawable.bg_button_danger);
        btnStartStop.setTextColor(android.graphics.Color.WHITE);
        if (btnPauseResume != null) {
            btnPauseResume.setVisibility(View.VISIBLE);
            btnPauseResume.setEnabled(true);
            btnPauseResume.setText("PAUSE");
            btnPauseResume.setBackgroundResource(R.drawable.bg_card);
            ((Button)btnPauseResume).setTextColor(android.graphics.Color.WHITE);
        }
        textInput.setEnabled(false);
        progressBar.setMax(text.length());
        progressBar.setProgress(0);

        String modeName = currentMode == MODE_WIFI ? "WiFi" : currentMode == MODE_BLUETOOTH ? "BT" : "USB";
        appendLog("▶ Typing " + text.length() + " chars via " + modeName);
        vibrate();

        if (currentMode == MODE_WIFI) {
            networkManager.notifyStart();
        }

        typingThread = new Thread(() -> {
            int total = text.length();
            int sent = 0, skipped = 0;

            UsbHidManager.BatchSender batchSender = null;
            if (currentMode == MODE_USB) {
                batchSender = usbManager.createBatchSender();
                if (!batchSender.open()) {
                    mainHandler.post(() -> { updateStatus("❌ USB batch failed"); stopTyping(); });
                    return;
                }
            }

            try {
                for (int i = 0; i < total && isTyping; i++) {
                    while (isPaused && isTyping) {
                        try { Thread.sleep(100); } catch (InterruptedException e) { break; }
                    }
                    if (!isTyping) break;

                    char c = text.charAt(i);
                    boolean ok = false;

                    switch (currentMode) {
                        case MODE_WIFI:
                            ok = networkManager.sendKey(c);
                            break;
                        case MODE_BLUETOOTH:
                            ok = hidManager.sendKey(c);
                            break;
                        case MODE_USB:
                            ok = batchSender.sendKey(c);
                            break;
                    }

                    if (ok) sent++; else skipped++;

                    final int prog = i + 1, fS = sent, fK = skipped;
                    final char cc = c;
                    mainHandler.post(() -> {
                        progressBar.setProgress(prog);
                        String ch = cc == '\n' ? "↵" : cc == '\t' ? "⇥" : cc == ' ' ? "␣" : String.valueOf(cc);
                        progressText.setText(prog + "/" + total + "  ✓" + fS + " ✗" + fK + "  " + ch);
                    });

                    try { Thread.sleep(typingDelayMs); } catch (InterruptedException e) { break; }
                }
            } finally {
                if (batchSender != null) batchSender.close();
                if (currentMode == MODE_BLUETOOTH && hidManager != null) hidManager.releaseAllKeys();
                if (currentMode == MODE_WIFI && networkManager != null) networkManager.notifyStop();
            }

            final int fS = sent, fK = skipped;
            mainHandler.post(() -> {
                isTyping = false;
                isPaused = false;
                btnStartStop.setText("START TYPING");
                btnStartStop.setBackgroundResource(R.drawable.bg_gradient_button);
                btnStartStop.setTextColor(android.graphics.Color.WHITE);
                if (btnPauseResume != null) {
                    btnPauseResume.setVisibility(View.GONE);
                }
                textInput.setEnabled(true);
                progressText.setText("✅ Done! ✓" + fS + " sent, ✗" + fK + " skipped");
                appendLog("✅ Done. " + fS + " sent, " + fK + " skipped.");
                vibrate();
            });
        });
        typingThread.start();
    }

    private void stopTyping() {
        isTyping = false;
        isPaused = false;
        if (typingThread != null) typingThread.interrupt();
        if (currentMode == MODE_BLUETOOTH && hidManager != null) hidManager.releaseAllKeys();
        if (currentMode == MODE_WIFI && networkManager != null) networkManager.notifyStop();

        btnStartStop.setText("START TYPING");
        btnStartStop.setBackgroundResource(R.drawable.bg_gradient_button);
        btnStartStop.setTextColor(android.graphics.Color.WHITE);
        if (btnPauseResume != null) {
            btnPauseResume.setVisibility(View.GONE);
        }
        textInput.setEnabled(true);
        appendLog("⏸ Stopped");
        updateStatus("⏸ Stopped");
    }

    // ==================== HELPERS ====================

    private void updateStatus(String msg) {
        int iconRes = 0;
        if (msg.contains("✅")) { iconRes = R.drawable.ic_success; msg = msg.replace("✅", "").trim(); }
        else if (msg.contains("❌")) { iconRes = R.drawable.ic_error; msg = msg.replace("❌", "").trim(); }
        else if (msg.contains("⚠️")) { iconRes = R.drawable.ic_warning; msg = msg.replace("⚠️", "").trim(); }
        else if (msg.contains("🔌") || msg.contains("🔗") || msg.contains("📶")) { iconRes = R.drawable.ic_info; msg = msg.replace("🔌", "").replace("🔗", "").replace("📶", "").trim(); }
        else if (msg.contains("⏳")) { iconRes = R.drawable.ic_info; msg = msg.replace("⏳", "").trim(); }
        else if (msg.contains("⏸")) { iconRes = R.drawable.ic_warning; msg = msg.replace("⏸", "").trim(); }
        
        statusText.setText(msg);
        if (iconRes != 0) {
            statusText.setCompoundDrawablesWithIntrinsicBounds(iconRes, 0, 0, 0);
            statusText.setCompoundDrawablePadding(8);
        } else {
            statusText.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, 0);
        }
    }

    private void updateConnectionStatus(String msg) { connectionStatus.setText(msg); }

    private void appendLog(String msg) {
        // Strip emojis from the log text as requested
        msg = msg.replace("✅", "[OK]")
                 .replace("❌", "[ERR]")
                 .replace("⚠️", "[WARN]")
                 .replace("🔌", "[DISC]")
                 .replace("🔗", "[CONN]")
                 .replace("📶", "[DISC]")
                 .replace("⏳", "[WAIT]")
                 .replace("⏸", "[PAUSED]")
                 .replace("▶", "[START]");
                 
        final String finalMsg = msg;
        mainHandler.post(() -> {
            String time = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(new java.util.Date());
            logText.append("[" + time + "] " + finalMsg + "\n");
            logScrollView.post(() -> logScrollView.fullScroll(View.FOCUS_DOWN));
        });
    }

    private void vibrate() {
        try {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v != null) v.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (Exception ignored) {}
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isTyping) { isTyping = false; if (typingThread != null) typingThread.interrupt(); }
        if (hidManager != null) hidManager.cleanup();
        if (usbManager != null) usbManager.cleanup();
        if (networkManager != null) networkManager.cleanup();
    }
}
