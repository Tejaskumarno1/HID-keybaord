package com.tejas.hidkeyboard;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements SensorEventListener {

    private static final int REQUEST_PERMISSIONS = 100;

    private static final String PREFS = "hid_prefs";
    private static final String PREF_LAST_IP = "last_ip";
    private static final String PREF_RECENT_IPS = "recent_ips";
    private static final String PREF_LAST_MODE = "last_mode";
    private static final String PREF_LAST_BT_MAC = "last_bt_mac";
    private static final String PREF_DELAY_MS = "delay_ms";
    private static final String PREF_FOCUS_SEC = "focus_sec";
    private static final String PREF_NIGHT_MODE = "night_mode_v2";
    private static final String PREF_SNIPPET_1 = "snippet_1";
    private static final String PREF_SNIPPET_2 = "snippet_2";
    private static final String PREF_SNIPPET_3 = "snippet_3";
    private static final String PREF_HOST_OS = "host_os_default";
    private static final String PREF_HOST_OS_PREFIX = "host_os_for_";
    private static final String PREF_HOLD_GAP_MS = "hold_gap_ms";
    private static final String PREF_NATURAL_SCROLL = "natural_scroll";
    private static final String PREF_TRACKPAD_GAIN = "trackpad_gain";
    private static final String PREF_TRACKPAD_SCROLL_SPEED = "trackpad_scroll_speed";
    private static final String PREF_PAD_TAP_CLICK = "pad_tap_click";
    private static final String PREF_PAD_2F_RIGHT = "pad_2f_right";
    private static final String PREF_PAD_PINCH_ZOOM = "pad_pinch_zoom";
    private static final String PREF_PAD_3F_GESTURES = "pad_3f_gestures";
    private static final String PREF_PAD_EDGE_GLIDE = "pad_edge_glide";
    private static final String PREF_PAD_TAP_DRAG = "pad_tap_drag";
    private static final String PREF_GYRO_INVERT_Y = "gyro_invert_y";
    private static final String PREF_GYRO_TILT_SCROLL = "gyro_tilt_scroll";
    private static final String PREF_LAND_VOL_CLICKS = "land_vol_clicks";
    private static final String PREF_BT_MOUSE_INTERVAL_MS = "bt_mouse_interval_ms";

    private static final int WS_SCRIPT = 0;
    private static final int WS_KEYBOARD = 1;
    private static final int WS_MOUSE = 2;
    private static final int WS_SPLIT = 3;

    private static final int MODE_WIFI = 0;
    private static final int MODE_BLUETOOTH = 1;
    private static final int MODE_USB = 2;

    private static final String DEFAULT_SNIPPET_1 = "ssh deploy@192.168.1.42 \"docker compose pull && docker compose up -d\"\n";
    private static final String DEFAULT_SNIPPET_2 = "#!/bin/bash\nsudo nginx -t && sudo systemctl reload nginx\nsystemctl status nginx --no-pager\n";
    private static final String DEFAULT_SNIPPET_3 = "fs0:\\EFI\\BOOT\\BOOTX64.EFI -v\n";

    private static class LogEntry {
        final String time;
        final String tag;
        final String message;

        LogEntry(String time, String tag, String message) {
            this.time = time;
            this.tag = tag;
            this.message = message;
        }
    }

    // Header & Toast
    private View statusDot, btnOpenGuide, brandHeaderBox;
    private TextView statusText, connectionStatus, btnHostOs;
    private View topToastBanner;
    private TextView topToastText;

    // Workspace & Compact Transport Views
    private View workspaceScript, workspaceKeyboard, workspaceMouse, workspaceSplit;
    private View compactTransportBar;
    private ImageView iconTabWifi, iconTabBt, iconTabUsb;
    private LinearLayout miniTabWifi, miniTabBt, miniTabUsb;
    private ImageView miniIconWifi, miniIconBt, miniIconUsb;
    private TextView miniTextWifi, miniTextBt, miniTextUsb;
    private LinearLayout wsTabScript, wsTabKeyboard, wsTabMouse, wsTabSplit;
    private ImageView wsIconScript, wsIconKeyboard, wsIconMouse, wsIconSplit;
    private TextView wsTextScript, wsTextKeyboard, wsTextMouse, wsTextSplit;

    // Landscape Full-Screen Hardware Keyboard + Active Gyroscope Views & State
    private View landscapeDeckOverlay;
    private LinearLayout landKeyboardRows, landBtnGyroToggle;
    private ImageView landGyroIcon;
    private TextView landGyroText, landSensValue, landBtnEditDone;
    private boolean isLandscapeDeckOpen = false;
    private boolean landGyroActive = false; // OFF by default; user explicitly enables Gyro in Landscape
    private boolean landAutoFreezeOnType = true;
    private volatile boolean landGyroFrozenNow = false;
    private float landGyroSensitivity = 1.6f;
    private boolean landVolMirrorClicks = true;
    private boolean landFnLayer = false;
    private boolean landShiftActive = false;
    private byte landLatchedMod = 0x00;
    private boolean landEditMode = false;
    private static class LandKeyHolder {
        final TextView view;
        final String label;
        final boolean isCustom;
        LandKeyHolder(TextView view, String label, boolean isCustom) {
            this.view = view;
            this.label = label;
            this.isCustom = isCustom;
        }
    }
    private final List<LandKeyHolder> landKeyHolders = new ArrayList<>();
    private final Runnable unfreezeLandGyroRunnable = () -> {
        landGyroFrozenNow = false;
        updateLandscapeGyroBadge();
    };

    // Manual Keyboard Views
    private TextView kbdSurfaceTitle, kbdModIndicator, kbdStreamTape;
    private EditText kbdLiveInput;
    private TextView kbdMod1, kbdMod2, kbdMod3, kbdMod4;
    private TextView kbdSc1, kbdSc2, kbdSc3, kbdSc4, kbdSc5, kbdSc6, kbdSc7, kbdSc8;

    // Mouse / Trackpad / Gyro Views
    private LinearLayout mouseTabTrackpad, mouseTabGyro;
    private ImageView mouseTabTrackpadIcon, mouseTabGyroIcon;
    private TextView mouseTabTrackpadText, mouseTabGyroText;
    private View mouseTrackpadSection, mouseGyroSection;
    private TrackpadSurfaceView trackpadSurface, splitTrackpadSurface;
    private TextView padGesture1, padGesture2, padGesture3, padGesture4;
    private TextView padBtnDrag, padToggleNatural, padGain10, padGain15, padGain22;
    private GyroHorizonView gyroHorizonView;
    private TextView gyroAttitudeReadout, gyroClutchTitle;
    private View gyroClutchBtn;
    private TextView gyroToggleInvert, gyroToggleTiltScroll, gyroTogglePresent;
    private EditText splitLiveInput;

    // Live Input, OS Profile, Trackpad & Gyro State
    private volatile long inputSession;
    private final ExecutorService liveInputExecutor = Executors.newSingleThreadExecutor(job ->
            new Thread(() -> {
                try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY); }
                catch (SecurityException ignored) {}
                job.run();
            }, "HID-LiveKeys"));
    private int currentWorkspace = WS_SCRIPT;
    private boolean isMacHost = true;
    private boolean isGyroSubMode = false;
    private boolean isNaturalScroll = true;
    private float trackpadGain = 1.5f;
    private float trackpadScrollSpeed = 1.5f;
    private boolean padTapClickEnabled = true;
    private boolean padTwoFingerRightEnabled = true;
    private boolean padPinchZoomEnabled = true;
    private boolean padThreeFingerEnabled = true;
    private boolean padEdgeGlideEnabled = true;
    private boolean momentumEnabled;
    private static final String PREF_MOMENTUM = "pad_momentum";
    private boolean padTapDragEnabled = true;
    private boolean dragLocked = false;
    private long holdGapMs = 2L;
    private long btMouseIntervalMs = 0L; // 0 = Auto (12ms macOS / 8ms Win-Linux), or explicit ms override
    private final boolean[] latchedMods = new boolean[4];
    private final StringBuilder liveStreamBuffer = new StringBuilder();
    private boolean suppressLiveWatcher = false;

    // Gyroscope, Gravity (PUBG world-frame) & Zero-Queue MouseDispatcher
    private MouseDispatcher mouseDispatcher;
    private SensorManager sensorManager;
    private Sensor gyroSensor;
    private boolean sensorsRunning, foreground, tiltFallback, tiltCalibrated;
    private float neutralX, neutralY;
    private long lastHorizonNs, lastReadoutNs;
    private View clutchOwner;
    private Sensor gravitySensor;
    private boolean gravityFromAccelFallback = false;
    private float gravUpX = 0f;
    private float gravUpY = 0f;
    private float gravUpZ = 1f;
    private boolean hasGravitySample = false;
    private boolean usingRotationVectorFallback = false;
    private boolean hasPrevRotAngles = false;
    private float prevRotAzimuth = 0f;
    private float prevRotPitch = 0f;
    private final float[] rotMatrix = new float[9];
    private final float[] remappedRotMatrix = new float[9];
    private final float[] rotOrientation = new float[3];
    private final OneEuroFilter gyroFilterX = new OneEuroFilter(12f, 0.18f, 5f);
    private final OneEuroFilter gyroFilterY = new OneEuroFilter(12f, 0.18f, 5f);
    private boolean gyroClutchHeld = false;
    private boolean gyroInvertY = false;
    private boolean gyroTiltScroll = false;
    private boolean gyroPresentMode = false;
    private float gyroYawDeg = 0f;
    private float gyroPitchDeg = 0f;
    private long lastGyroNs = 0L;
    private float gyroFracDx = 0f;
    private float gyroFracDy = 0f;
    private float gyroScrollAccum = 0f;

    // Landscape Hold-Any-Key -> Instant Trackpad state
    private View landPadOwner;
    private long padGeneration;
    private final TapOrder landscapeTaps = new TapOrder(this::handleLandscapeKeyPress);
    private long repeatGeneration;
    private int holdToPadMs;
    private boolean linearPointer;
    private static final String PREF_LINEAR = "linear_pointer";
    private static final String PREF_HOLD_PAD = "hold_pad_ms";

    // Background BT persistence & tactile key feedback
    private static final String PREF_KEY_FEEDBACK = "key_tick_haptics";
    private boolean keyFeedbackEnabled = true;
    private boolean userExplicitlyDisconnectedBt = false;
    private AudioManager audioManager;
    private Vibrator cachedVibrator;

    // Protocol Tabs
    private LinearLayout tabWifi, tabBt, tabUsb;
    private TextView textTabWifi, textTabBt, textTabUsb;
    private LinearLayout btSection, wifiSection, usbSection;

    // Bluetooth Views
    private LinearLayout activeHostRow, btRecoveryBanner;
    private ImageView activeHostIcon, otherDevicesChevron;
    private TextView activeHostName, activeHostSub, btnBtConnect;
    private View otherDevicesHeader, btnToggleOtherDevices, btnRefreshDevices;
    private TextView otherDevicesLabel, otherDevicesToggleText, btnDiscoverable;
    private LinearLayout otherDevicesQuickRow, otherDevicesFullList;
    private View btnRecoveryDiscoverable, btnRecoveryRetry;

    // WiFi & USB Views
    private EditText ipInput;
    private TextView wifiStateBadge, wifiSocketCaption, btnWifiConnect, helpWifi;
    private View wifiRecentSection;
    private LinearLayout wifiRecentRow;
    private TextView usbRootStatus, btnUsbConnect, helpUsb;

    // Countdown Card
    private View countdownCard, btnCancelCountdown;
    private TextView countdownTimerText, countdownSubtitle;

    // Velocity Instrument
    private VelocityGaugeView velocityGauge;
    private ZoneVelocitySliderView zoneSlider;
    private TextView speedLabel, wpmLabel, etaLabel, msBoxLabel, cadenceNameLabel;
    private View btnStepFaster, btnStepSlower;
    private LinearLayout zoneTurbo, zoneFast, zoneHuman, zoneBios;
    private View dotZoneTurbo, dotZoneFast, dotZoneHuman, dotZoneBios;
    private TextView titleZoneTurbo, titleZoneFast, titleZoneHuman, titleZoneBios;

    // Payload & Stream Views
    private TextView payloadHeaderTitle, charCountText, expandPayloadLabel;
    private View btnPastePayload, btnExpandPayload, snippetsRow, keycapsSection;
    private TextView btnSnippet1, btnSnippet2, btnSnippet3;
    private EditText textInput;
    private TextView liveStreamView;
    private View keyEsc, keyTab, keyEnter, keyCtrlC, keyGui;
    private TextView focus0s, focus3s, focus5s;
    private LinearLayout btnStartStop, btnPauseResume;
    private ImageView iconStartStop, iconPauseResume;
    private TextView textStartStop, textPauseResume;
    private View btnClear;
    private ProgressBar progressBar;
    private TextView progressText, activeKeyCap;
    private View activeKeyGroup, completionStatsRow;
    private TextView statSentVal, statSkippedVal, statDurationVal;

    // Log & Speed Dial
    private View btnToggleLog, btnSpeedDial, logCard;
    private TextView logTickerText, logCountText, logText;
    private ImageView logChevronIcon;
    private ScrollView logScrollView;
    private View btnCopyLog, btnClearLog;
    private TextView logFilterAll, logFilterLink, logFilterBt, logFilterErr;

    // Managers & State
    private volatile BluetoothHidManager hidManager;
    private volatile UsbHidManager usbManager;
    private volatile NetworkManager networkManager;
    private final List<BluetoothDevice> pairedDevicesList = new ArrayList<>();
    private final List<LogEntry> logEntries = new ArrayList<>();

    private volatile int currentMode = MODE_BLUETOOTH;
    private int selectedBtIndex = 0;
    private boolean showAllOtherDevices = false;
    private boolean payloadExpanded = false;
    private boolean logExpanded = false;
    private String activeLogFilter = "ALL";
    private int typingDelayMs = 45;
    private int focusDelaySec = 3;
    private int discoverableLeftSec = 0;

    private volatile boolean isCountingDown = false;
    private volatile boolean isTyping = false;
    private volatile boolean isPaused = false;
    private int countdownRemaining = 0;
    private Thread typingThread;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable hideToastRunnable = () -> {
        if (topToastBanner != null) topToastBanner.setVisibility(View.GONE);
    };
    private final Runnable countdownTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isCountingDown) return;
            countdownRemaining--;
            if (countdownRemaining > 0) {
                countdownTimerText.setText(countdownRemaining + "s");
                setHeaderStatus("Starting in " + countdownRemaining + "s", 1);
                textStartStop.setText("Focus host (" + countdownRemaining + "s)");
                mainHandler.postDelayed(this, 1000);
            } else {
                isCountingDown = false;
                countdownCard.setVisibility(View.GONE);
                beginKeystrokeThread();
            }
        }
    };
    private final Runnable discoverableTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (discoverableLeftSec <= 0) {
                btnDiscoverable.setText("Pair new (120s)");
                btnDiscoverable.setTextColor(getColorCompat(R.color.g_text_primary));
                return;
            }
            btnDiscoverable.setText(discoverableLeftSec + "s visible");
            btnDiscoverable.setTextColor(getColorCompat(R.color.g_accent_ink));
            discoverableLeftSec--;
            mainHandler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        int savedNightMode = prefs.getInt(PREF_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        if (AppCompatDelegate.getDefaultNightMode() != savedNightMode) {
            AppCompatDelegate.setDefaultNightMode(savedNightMode);
        }

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initViews();
        setupListeners();
        initWorkspacesAndSensors();
        loadPreferences();
        requestAllPermissions();
    }

    private void initViews() {
        brandHeaderBox = findViewById(R.id.brand_header_box);
        statusDot = findViewById(R.id.status_dot);
        statusText = findViewById(R.id.status_text);
        connectionStatus = findViewById(R.id.connection_status);
        btnOpenGuide = findViewById(R.id.btn_open_guide);
        topToastBanner = findViewById(R.id.top_toast_banner);
        topToastText = findViewById(R.id.top_toast_text);

        tabWifi = findViewById(R.id.tab_wifi);
        tabBt = findViewById(R.id.tab_bt);
        tabUsb = findViewById(R.id.tab_usb);
        textTabWifi = findViewById(R.id.text_tab_wifi);
        textTabBt = findViewById(R.id.text_tab_bt);
        textTabUsb = findViewById(R.id.text_tab_usb);

        btSection = findViewById(R.id.bt_section);
        wifiSection = findViewById(R.id.wifi_section);
        usbSection = findViewById(R.id.usb_section);

        activeHostRow = findViewById(R.id.active_host_row);
        activeHostIcon = findViewById(R.id.active_host_icon);
        activeHostName = findViewById(R.id.active_host_name);
        activeHostSub = findViewById(R.id.active_host_sub);
        btnBtConnect = findViewById(R.id.btn_bt_connect);
        btRecoveryBanner = findViewById(R.id.bt_recovery_banner);
        btnRecoveryDiscoverable = findViewById(R.id.btn_recovery_discoverable);
        btnRecoveryRetry = findViewById(R.id.btn_recovery_retry);

        otherDevicesHeader = findViewById(R.id.other_devices_header);
        otherDevicesLabel = findViewById(R.id.other_devices_label);
        btnToggleOtherDevices = findViewById(R.id.btn_toggle_other_devices);
        otherDevicesToggleText = findViewById(R.id.other_devices_toggle_text);
        otherDevicesChevron = findViewById(R.id.other_devices_chevron);
        otherDevicesQuickRow = findViewById(R.id.other_devices_quick_row);
        otherDevicesFullList = findViewById(R.id.other_devices_full_list);
        btnRefreshDevices = findViewById(R.id.btn_refresh_devices);
        btnDiscoverable = findViewById(R.id.btn_discoverable);

        ipInput = findViewById(R.id.ip_input);
        wifiStateBadge = findViewById(R.id.wifi_state_badge);
        wifiSocketCaption = findViewById(R.id.wifi_socket_caption);
        wifiRecentSection = findViewById(R.id.wifi_recent_section);
        wifiRecentRow = findViewById(R.id.wifi_recent_row);
        helpWifi = findViewById(R.id.help_wifi);
        btnWifiConnect = findViewById(R.id.btn_wifi_connect);

        usbRootStatus = findViewById(R.id.usb_root_status);
        helpUsb = findViewById(R.id.help_usb);
        btnUsbConnect = findViewById(R.id.btn_usb_connect);

        countdownCard = findViewById(R.id.countdown_card);
        countdownTimerText = findViewById(R.id.countdown_timer_text);
        countdownSubtitle = findViewById(R.id.countdown_subtitle);
        btnCancelCountdown = findViewById(R.id.btn_cancel_countdown);

        velocityGauge = findViewById(R.id.velocity_gauge);
        zoneSlider = findViewById(R.id.zone_slider);
        speedLabel = findViewById(R.id.speed_label);
        wpmLabel = findViewById(R.id.wpm_label);
        etaLabel = findViewById(R.id.eta_label);
        msBoxLabel = findViewById(R.id.ms_box_label);
        cadenceNameLabel = findViewById(R.id.cadence_name_label);
        btnStepFaster = findViewById(R.id.btn_step_faster);
        btnStepSlower = findViewById(R.id.btn_step_slower);

        zoneTurbo = findViewById(R.id.zone_turbo);
        zoneFast = findViewById(R.id.zone_fast);
        zoneHuman = findViewById(R.id.zone_human);
        zoneBios = findViewById(R.id.zone_bios);
        dotZoneTurbo = findViewById(R.id.dot_zone_turbo);
        dotZoneFast = findViewById(R.id.dot_zone_fast);
        dotZoneHuman = findViewById(R.id.dot_zone_human);
        dotZoneBios = findViewById(R.id.dot_zone_bios);
        titleZoneTurbo = findViewById(R.id.title_zone_turbo);
        titleZoneFast = findViewById(R.id.title_zone_fast);
        titleZoneHuman = findViewById(R.id.title_zone_human);
        titleZoneBios = findViewById(R.id.title_zone_bios);

        payloadHeaderTitle = findViewById(R.id.payload_header_title);
        charCountText = findViewById(R.id.char_count_text);
        btnPastePayload = findViewById(R.id.btn_paste_payload);
        btnExpandPayload = findViewById(R.id.btn_expand_payload);
        expandPayloadLabel = findViewById(R.id.expand_payload_label);
        snippetsRow = findViewById(R.id.snippets_row);
        btnSnippet1 = findViewById(R.id.btn_snippet_1);
        btnSnippet2 = findViewById(R.id.btn_snippet_2);
        btnSnippet3 = findViewById(R.id.btn_snippet_3);
        textInput = findViewById(R.id.text_input);
        liveStreamView = findViewById(R.id.live_stream_view);
        keycapsSection = findViewById(R.id.keycaps_section);
        keyEsc = findViewById(R.id.key_esc);
        keyTab = findViewById(R.id.key_tab);
        keyEnter = findViewById(R.id.key_enter);
        keyCtrlC = findViewById(R.id.key_ctrl_c);
        keyGui = findViewById(R.id.key_gui);

        focus0s = findViewById(R.id.focus_0s);
        focus3s = findViewById(R.id.focus_3s);
        focus5s = findViewById(R.id.focus_5s);

        btnStartStop = findViewById(R.id.btn_start_stop);
        iconStartStop = findViewById(R.id.icon_start_stop);
        textStartStop = findViewById(R.id.text_start_stop);
        btnPauseResume = findViewById(R.id.btn_pause_resume);
        iconPauseResume = findViewById(R.id.icon_pause_resume);
        textPauseResume = findViewById(R.id.text_pause_resume);
        btnClear = findViewById(R.id.btn_clear);
        progressBar = findViewById(R.id.progress_bar);
        progressText = findViewById(R.id.progress_text);
        activeKeyGroup = findViewById(R.id.active_key_group);
        activeKeyCap = findViewById(R.id.active_key_cap);
        completionStatsRow = findViewById(R.id.completion_stats_row);
        statSentVal = findViewById(R.id.stat_sent_val);
        statSkippedVal = findViewById(R.id.stat_skipped_val);
        statDurationVal = findViewById(R.id.stat_duration_val);

        btnToggleLog = findViewById(R.id.btn_toggle_log);
        btnSpeedDial = findViewById(R.id.btn_speed_dial);
        logCard = findViewById(R.id.log_card);
        logTickerText = findViewById(R.id.log_ticker_text);
        logCountText = findViewById(R.id.log_count_text);
        logChevronIcon = findViewById(R.id.log_chevron_icon);
        logScrollView = findViewById(R.id.log_scroll_view);
        logText = findViewById(R.id.log_text);
        btnCopyLog = findViewById(R.id.btn_copy_log);
        btnClearLog = findViewById(R.id.btn_clear_log);
        logFilterAll = findViewById(R.id.log_filter_all);
        logFilterLink = findViewById(R.id.log_filter_link);
        logFilterBt = findViewById(R.id.log_filter_bt);
        logFilterErr = findViewById(R.id.log_filter_err);

        updateStartButtonReadyState();
    }

    private void setupListeners() {
        brandHeaderBox.setOnLongClickListener(v -> {
            toggleGraphiteTheme();
            return true;
        });

        btnOpenGuide.setOnClickListener(v -> showSetupGuideSheet(currentMode));
        helpWifi.setOnClickListener(v -> showSetupGuideSheet(MODE_WIFI));
        helpUsb.setOnClickListener(v -> showSetupGuideSheet(MODE_USB));

        tabWifi.setOnClickListener(v -> setMode(MODE_WIFI));
        tabBt.setOnClickListener(v -> setMode(MODE_BLUETOOTH));
        tabUsb.setOnClickListener(v -> setMode(MODE_USB));

        btnBtConnect.setOnClickListener(v -> handleBtConnect());
        btnWifiConnect.setOnClickListener(v -> handleWifiConnect());
        btnUsbConnect.setOnClickListener(v -> handleUsbConnect());

        btnRecoveryDiscoverable.setOnClickListener(v -> {
            btRecoveryBanner.setVisibility(View.GONE);
            requestDiscoverable();
        });
        btnRecoveryRetry.setOnClickListener(v -> {
            btRecoveryBanner.setVisibility(View.GONE);
            handleBtConnect();
        });

        btnToggleOtherDevices.setOnClickListener(v -> {
            showAllOtherDevices = !showAllOtherDevices;
            renderPairedDevicesUI();
        });

        btnRefreshDevices.setOnClickListener(v -> {
            loadPairedDevices();
            appendLog("BT", "Refreshed paired devices (" + pairedDevicesList.size() + ")");
            showTopToast("Device list refreshed");
        });

        btnDiscoverable.setOnClickListener(v -> requestDiscoverable());

        // Velocity Instrument & 4-Zone Slider
        zoneSlider.setOnDelayChangeListener(new ZoneVelocitySliderView.OnDelayChangeListener() {
            @Override
            public void onDelayChanged(int delayMs, boolean fromUser) {
                applyVelocity(delayMs, false, false);
            }

            @Override
            public void onDelayCommitted(int delayMs) {
                savePreferences();
                appendLog("RATE", "Delay set to " + delayMs + "ms (" + getCadenceName(delayMs) + ")");
            }
        });

        btnStepFaster.setOnClickListener(v -> {
            int next = Math.max(5, typingDelayMs - 5);
            applyVelocity(next, true, true);
            savePreferences();
        });
        btnStepSlower.setOnClickListener(v -> {
            int next = Math.min(200, typingDelayMs + 5);
            applyVelocity(next, true, true);
            savePreferences();
        });

        zoneTurbo.setOnClickListener(v -> snapVelocityZone(10));
        zoneFast.setOnClickListener(v -> snapVelocityZone(35));
        zoneHuman.setOnClickListener(v -> snapVelocityZone(60));
        zoneBios.setOnClickListener(v -> snapVelocityZone(140));

        // Payload & Editor
        textInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                charCountText.setText(s.length() + " chars");
                updateEtaLabel();
            }
        });

        btnPastePayload.setOnClickListener(v -> pasteFromClipboard(false));

        btnExpandPayload.setOnClickListener(v -> {
            payloadExpanded = !payloadExpanded;
            payloadHeaderTitle.setText(payloadExpanded ? "Payload editor" : "Payload");
            expandPayloadLabel.setText(payloadExpanded ? "Compact" : "Expand");
            snippetsRow.setVisibility(payloadExpanded ? View.VISIBLE : View.GONE);
            keycapsSection.setVisibility(payloadExpanded ? View.VISIBLE : View.GONE);
            textInput.setMinLines(payloadExpanded ? 5 : 2);
            textInput.setMaxLines(payloadExpanded ? 9 : 4);
        });

        setupSnippetButtons();

        // Signature Molded Hardware Keycaps
        keyEsc.setOnClickListener(v -> sendInstantHidKey("Esc", (byte) 0x00, (byte) 0x29, "\u001B"));
        keyTab.setOnClickListener(v -> sendInstantHidKey("Tab", (byte) 0x00, (byte) 0x2B, "\t"));
        keyEnter.setOnClickListener(v -> sendInstantHidKey("Enter", (byte) 0x00, (byte) 0x28, "\n"));
        keyCtrlC.setOnClickListener(v -> sendInstantHidKey("Ctrl+C", (byte) 0x01, (byte) 0x06, "\u0003"));
        keyGui.setOnClickListener(v -> sendInstantHidKey("GUI", (byte) 0x08, (byte) 0x00, ""));

        focus0s.setOnClickListener(v -> setFocusDelaySec(0));
        focus3s.setOnClickListener(v -> setFocusDelaySec(3));
        focus5s.setOnClickListener(v -> setFocusDelaySec(5));

        btnCancelCountdown.setOnClickListener(v -> cancelArmedCountdown());

        btnStartStop.setOnClickListener(v -> {
            if (isCountingDown) {
                cancelArmedCountdown();
            } else if (isTyping) {
                stopTyping();
            } else {
                startTypingFlow();
            }
        });

        btnPauseResume.setOnClickListener(v -> {
            if (!isTyping) return;
            isPaused = !isPaused;
            if (isPaused) {
                if (currentMode == MODE_BLUETOOTH && hidManager != null) hidManager.releaseAllKeys();
                iconPauseResume.setImageResource(R.drawable.ic_u_play);
                textPauseResume.setText("Resume");
                setHeaderStatus("Paused", 1);
                appendLog("HOLD", "Paused mid-stream");
            } else {
                iconPauseResume.setImageResource(R.drawable.ic_u_pause);
                textPauseResume.setText("Pause");
                setHeaderStatus("Typing", 0);
                appendLog("START", "Resumed stream");
            }
        });

        btnClear.setOnClickListener(v -> {
            if (isCountingDown) cancelArmedCountdown();
            if (isTyping) stopTyping();
            textInput.setText("");
            progressBar.setProgress(0);
            progressText.setText("Ready");
            completionStatsRow.setVisibility(View.GONE);
            activeKeyGroup.setVisibility(View.GONE);
        });

        // Event Log & Speed Dial
        btnToggleLog.setOnClickListener(v -> {
            logExpanded = !logExpanded;
            logCard.setVisibility(logExpanded ? View.VISIBLE : View.GONE);
            logChevronIcon.setImageResource(logExpanded ? R.drawable.ic_u_chevron_down : R.drawable.ic_u_chevron_up);
            if (logExpanded) {
                logScrollView.post(() -> logScrollView.fullScroll(View.FOCUS_DOWN));
            }
        });

        btnCopyLog.setOnClickListener(v -> {
            String rendered = buildFilteredLogString();
            if (!rendered.isEmpty()) {
                ClipboardManager cb = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cb != null) {
                    cb.setPrimaryClip(ClipData.newPlainText("HID Event Log", rendered));
                    showTopToast("Logs copied to clipboard");
                }
            }
        });

        btnClearLog.setOnClickListener(v -> {
            logEntries.clear();
            refreshLogViews();
        });

        logFilterAll.setOnClickListener(v -> setLogFilter("ALL"));
        logFilterLink.setOnClickListener(v -> setLogFilter("LINK"));
        logFilterBt.setOnClickListener(v -> setLogFilter("BT"));
        logFilterErr.setOnClickListener(v -> setLogFilter("ERR"));

        btnSpeedDial.setOnClickListener(v -> showSpeedDialSheet());
    }

    private void setupSnippetButtons() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        btnSnippet1.setOnClickListener(v -> {
            textInput.setText(prefs.getString(PREF_SNIPPET_1, DEFAULT_SNIPPET_1));
            highlightActiveSnippet(1);
        });
        btnSnippet2.setOnClickListener(v -> {
            textInput.setText(prefs.getString(PREF_SNIPPET_2, DEFAULT_SNIPPET_2));
            highlightActiveSnippet(2);
        });
        btnSnippet3.setOnClickListener(v -> {
            textInput.setText(prefs.getString(PREF_SNIPPET_3, DEFAULT_SNIPPET_3));
            highlightActiveSnippet(3);
        });

        View.OnLongClickListener saveCurrentListener = v -> {
            String body = textInput.getText().toString();
            if (body.isEmpty()) return true;
            String key = v.getId() == R.id.btn_snippet_1 ? PREF_SNIPPET_1
                    : v.getId() == R.id.btn_snippet_2 ? PREF_SNIPPET_2 : PREF_SNIPPET_3;
            prefs.edit().putString(key, body).apply();
            showTopToast("Saved current payload to slot");
            return true;
        };
        btnSnippet1.setOnLongClickListener(saveCurrentListener);
        btnSnippet2.setOnLongClickListener(saveCurrentListener);
        btnSnippet3.setOnLongClickListener(saveCurrentListener);
    }

    private void highlightActiveSnippet(int idx) {
        TextView[] arr = {btnSnippet1, btnSnippet2, btnSnippet3};
        for (int i = 0; i < arr.length; i++) {
            boolean act = (i + 1) == idx;
            arr[i].setBackgroundResource(act ? R.drawable.u_bg_active : R.drawable.u_bg_raised_btn);
            arr[i].setTextColor(getColorCompat(act ? R.color.g_text_primary : R.color.g_text_secondary));
        }
    }

    // ==================== VELOCITY & CADENCE ZONES ====================

    private void snapVelocityZone(int targetMs) {
        applyVelocity(targetMs, true, true);
        savePreferences();
        appendLog("RATE", "Cadence band switched to " + getCadenceName(targetMs) + " (" + targetMs + "ms)");
    }

    private void applyVelocity(int delayMs, boolean animateGauge, boolean showSliderPopover) {
        int clamped = Math.max(5, Math.min(200, Math.round(delayMs / 5f) * 5));
        typingDelayMs = clamped;

        int cps = Math.max(5, (int) Math.floor(1000.0 / clamped));
        int wpm = Math.round((cps * 60f) / 5f);
        String cadence = getCadenceName(clamped);

        speedLabel.setText(clamped + "ms delay · " + cps + " c/s");
        wpmLabel.setText(wpm + " WPM");
        msBoxLabel.setText(clamped + "ms");
        cadenceNameLabel.setText(cadence);
        updateEtaLabel();

        velocityGauge.setDelayMs(clamped, animateGauge);
        if (zoneSlider.getDelayMs() != clamped) {
            zoneSlider.setDelayMs(clamped, showSliderPopover);
        }

        int zoneIdx = clamped <= 20 ? 0 : clamped <= 45 ? 1 : clamped <= 95 ? 2 : 3;
        LinearLayout[] zones = {zoneTurbo, zoneFast, zoneHuman, zoneBios};
        View[] dots = {dotZoneTurbo, dotZoneFast, dotZoneHuman, dotZoneBios};
        TextView[] titles = {titleZoneTurbo, titleZoneFast, titleZoneHuman, titleZoneBios};

        for (int i = 0; i < 4; i++) {
            boolean active = i == zoneIdx;
            zones[i].setBackgroundResource(active ? R.drawable.u_bg_active : 0);
            dots[i].setBackgroundResource(active ? R.drawable.u_dot_warn : R.drawable.u_dot_off);
            titles[i].setTextColor(getColorCompat(active ? R.color.g_text_primary : R.color.g_text_muted));
        }
    }

    private String getCadenceName(int ms) {
        if (ms <= 20) return "Turbo";
        if (ms <= 45) return "Fast";
        if (ms <= 95) return "Human";
        return "BIOS";
    }

    private void updateEtaLabel() {
        int len = textInput != null ? textInput.getText().length() : 0;
        float sec = (len * typingDelayMs) / 1000f;
        etaLabel.setText(String.format(Locale.US, "ETA %.1fs", sec));
    }

    private void setFocusDelaySec(int sec) {
        focusDelaySec = sec;
        TextView[] pills = {focus0s, focus3s, focus5s};
        int[] vals = {0, 3, 5};
        for (int i = 0; i < 3; i++) {
            boolean active = vals[i] == sec;
            pills[i].setBackgroundResource(active ? R.drawable.u_bg_active : 0);
            pills[i].setTextColor(getColorCompat(active ? R.color.g_text_primary : R.color.g_text_muted));
        }
        savePreferences();
    }

    // ==================== PREFERENCES & THEME ====================

    private void loadPreferences() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String lastIp = prefs.getString(PREF_LAST_IP, "");
        int lastMode = prefs.getInt(PREF_LAST_MODE, MODE_BLUETOOTH);
        int savedDelay = prefs.getInt(PREF_DELAY_MS, 45);
        int savedFocus = prefs.getInt(PREF_FOCUS_SEC, 3);

        if (!lastIp.isEmpty()) {
            ipInput.setText(lastIp);
        }

        applyVelocity(savedDelay, false, false);
        setFocusDelaySec(savedFocus);
        renderRecentWifiHosts();
        setMode(lastMode);
    }

    private void savePreferences() {
        SharedPreferences.Editor ed = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
        if (ipInput != null) ed.putString(PREF_LAST_IP, ipInput.getText().toString().trim());
        ed.putInt(PREF_LAST_MODE, currentMode);
        ed.putInt(PREF_DELAY_MS, typingDelayMs);
        ed.putInt(PREF_FOCUS_SEC, focusDelaySec);
        ed.apply();
    }

    private void toggleGraphiteTheme() {
        int current = AppCompatDelegate.getDefaultNightMode();
        int next;
        if (current == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM || current == AppCompatDelegate.MODE_NIGHT_UNSPECIFIED) {
            next = AppCompatDelegate.MODE_NIGHT_YES;
        } else if (current == AppCompatDelegate.MODE_NIGHT_YES) {
            next = AppCompatDelegate.MODE_NIGHT_NO;
        } else {
            next = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(PREF_NIGHT_MODE, next).apply();
        AppCompatDelegate.setDefaultNightMode(next);
    }

    private boolean isCurrentlyDarkTheme() {
        int nightMask = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return nightMask == Configuration.UI_MODE_NIGHT_YES;
    }

    // ==================== MODE & CONNECTION ====================

    private void bindPointerTransport(int mode) {
        if (isDestroyed() || isFinishing()) return;
        inputSession++;
        if (mouseDispatcher != null) {
            cancelPointerInput();
            mouseDispatcher.shutdown();
        }
        mouseDispatcher = new MouseDispatcher((buttons, dx, dy, wheelV, wheelH) -> {
            if (mode == MODE_BLUETOOTH && hidManager != null && hidManager.isConnected()) {
                return hidManager.sendMouseReport(buttons, dx, dy, wheelV, wheelH);
            } else if (mode == MODE_WIFI && networkManager != null && networkManager.isConnected()) {
                return networkManager.sendPointer(buttons, dx, dy, wheelV, wheelH);
            }
            return true;
        });

    }

    private void setMode(int mode) {
        if (isCountingDown) cancelArmedCountdown();
        if (isTyping) stopTyping();

        if (mode != currentMode) bindPointerTransport(mode);
        currentMode = mode;
        updateModifierUi();
        wifiSection.setVisibility(mode == MODE_WIFI ? View.VISIBLE : View.GONE);
        btSection.setVisibility(mode == MODE_BLUETOOTH ? View.VISIBLE : View.GONE);
        usbSection.setVisibility(mode == MODE_USB ? View.VISIBLE : View.GONE);

        LinearLayout[] tabs = {tabWifi, tabBt, tabUsb};
        ImageView[] icons = {iconTabWifi, iconTabBt, iconTabUsb};
        TextView[] labels = {textTabWifi, textTabBt, textTabUsb};
        for (int i = 0; i < 3; i++) {
            boolean active = i == mode;
            tabs[i].setBackgroundResource(active ? R.drawable.u_bg_active : 0);
            int c = getColorCompat(active ? R.color.g_text_primary : R.color.g_text_muted);
            labels[i].setTextColor(c);
            if (icons[i] != null) icons[i].setColorFilter(c);
        }

        if (miniTabWifi != null) {
            LinearLayout[] miniTabs = {miniTabWifi, miniTabBt, miniTabUsb};
            ImageView[] miniIcons = {miniIconWifi, miniIconBt, miniIconUsb};
            TextView[] miniTexts = {miniTextWifi, miniTextBt, miniTextUsb};
            for (int i = 0; i < 3; i++) {
                boolean active = i == mode;
                miniTabs[i].setBackgroundResource(active ? R.drawable.u_bg_active : 0);
                int c = getColorCompat(active ? R.color.g_text_primary : R.color.g_text_muted);
                miniTexts[i].setTextColor(c);
                miniIcons[i].setColorFilter(c);
            }
        }

        syncConnectionStatusForCurrentMode();
        syncGyroAndMousePipelineState();
        savePreferences();
    }

    private void syncConnectionStatusForCurrentMode() {
        if (currentMode == MODE_WIFI) {
            boolean conn = networkManager != null && networkManager.isConnected();
            if (conn) {
                String host = networkManager.getConnectedHost();
                setHeaderStatus(host, 0);
                connectionStatus.setText("WiFi socket connected");
                wifiStateBadge.setText("Active");
                wifiStateBadge.setTextColor(getColorCompat(R.color.g_pos));
                btnWifiConnect.setText("Disconnect WiFi");
                btnWifiConnect.setBackgroundResource(R.drawable.u_btn_danger);
                btnWifiConnect.setTextColor(getColorCompat(R.color.g_btn_danger_text));
            } else {
                setHeaderStatus("WiFi standby", 1);
                connectionStatus.setText("Enter laptop IP on port 7654");
                wifiStateBadge.setText(":7654");
                wifiStateBadge.setTextColor(getColorCompat(R.color.g_text_muted));
                btnWifiConnect.setText("Connect WiFi");
                btnWifiConnect.setBackgroundResource(R.drawable.u_btn_primary);
                btnWifiConnect.setTextColor(getColorCompat(R.color.g_btn_primary_text));
            }
        } else if (currentMode == MODE_BLUETOOTH) {
            loadPairedDevices();
            boolean conn = hidManager != null && hidManager.isConnected();
            if (conn && hidManager.getConnectedDevice() != null) {
                BluetoothDevice dev = hidManager.getConnectedDevice();
                String name = hidManager.getDeviceName(dev);
                setHeaderStatus(name, 0);
                connectionStatus.setText("Bluetooth Composite HID");
                autoLoadHostOsProfile(dev.getAddress(), name);
            } else {
                setHeaderStatus(pairedDevicesList.isEmpty() ? "No paired host" : "Standby", 1);
                connectionStatus.setText("Keystroke bridge");
            }
        } else {
            boolean ready = usbManager != null && usbManager.isSetup();
            if (ready) {
                setHeaderStatus("USB HID ready", 0);
                connectionStatus.setText("ConfigFS /dev/hidg0 active");
                usbRootStatus.setText("Root granted");
                usbRootStatus.setTextColor(getColorCompat(R.color.g_pos));
                btnUsbConnect.setText("Disable USB gadget");
                btnUsbConnect.setBackgroundResource(R.drawable.u_btn_danger);
                btnUsbConnect.setTextColor(getColorCompat(R.color.g_btn_danger_text));
            } else {
                setHeaderStatus("USB standby", 1);
                connectionStatus.setText("Connect USB data cable");
                usbRootStatus.setText("Standby");
                usbRootStatus.setTextColor(getColorCompat(R.color.g_text_muted));
                btnUsbConnect.setText("Setup USB HID");
                btnUsbConnect.setBackgroundResource(R.drawable.u_btn_primary);
                btnUsbConnect.setTextColor(getColorCompat(R.color.g_btn_primary_text));
            }
        }
        updateStartButtonReadyState();
    }

    private boolean isCurrentModeConnected() {
        if (currentMode == MODE_WIFI) return networkManager != null && networkManager.isConnected();
        if (currentMode == MODE_BLUETOOTH) return hidManager != null && hidManager.isConnected();
        return usbManager != null && usbManager.isSetup();
    }

    private void updateStartButtonReadyState() {
        if (isTyping || isCountingDown) return;
        boolean ready = isCurrentModeConnected();
        btnStartStop.setBackgroundResource(ready ? R.drawable.u_btn_primary : R.drawable.u_bg_raised_btn);
        int txtCol = getColorCompat(ready ? R.color.g_btn_primary_text : R.color.g_text_muted);
        textStartStop.setTextColor(txtCol);
        iconStartStop.setImageResource(R.drawable.ic_u_play);
        iconStartStop.setColorFilter(txtCol);
        textStartStop.setText("Start typing");
    }

    // --- WiFi Connection ---
    private void handleWifiConnect() {
        if (networkManager == null) networkManager = new NetworkManager();

        if (networkManager.isConnected()) {
            networkManager.disconnect();
            appendLog("LINK", "WiFi disconnected by user");
            syncConnectionStatusForCurrentMode();
            return;
        }

        String ip = ipInput.getText().toString().trim();
        if (ip.isEmpty()) {
            setHeaderStatus("Enter laptop IP", 1);
            showTopToast("Enter host laptop IP address");
            return;
        }

        savePreferences();
        setHeaderStatus("Connecting", 1);
        appendLog("LINK", "Connecting to " + ip + ":7654");

        networkManager.setCallback(new NetworkManager.NetworkCallback() {
            @Override
            public void onConnected(String host) {
                rememberRecentWifiIp(host);
                renderRecentWifiHosts();
                HidKeepAliveService.start(MainActivity.this, "WiFi LAN · " + host + ":7654");
                syncConnectionStatusForCurrentMode();
                appendLog("LINK", "Connected to " + host + ":7654");
                showTopToast("Connected to " + host);
                vibrate();
            }

            @Override
            public void onDisconnected() {
                if (isDestroyed() || isFinishing()) return;
                if (currentMode == MODE_WIFI) {
                    bindPointerTransport(MODE_WIFI);
                    if (isTyping) stopTyping();
                }
                if (hidManager == null || !hidManager.isConnected()) {
                    HidKeepAliveService.stop(MainActivity.this);
                }
                syncConnectionStatusForCurrentMode();
                appendLog("LINK", "WiFi socket closed");
            }

            @Override
            public void onError(String error) {
                setHeaderStatus("Connection failed", 2);
                String firstLine = error.contains("\n") ? error.substring(0, error.indexOf('\n')) : error;
                connectionStatus.setText(firstLine);
                appendLog("ERR", firstLine);
                updateStartButtonReadyState();
            }

            @Override
            public void onStatus(String status) {
                appendLog("LINK", status);
            }
        });

        networkManager.connect(ip);
    }

    private void rememberRecentWifiIp(String ip) {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String raw = prefs.getString(PREF_RECENT_IPS, "");
        List<String> list = new ArrayList<>();
        list.add(ip);
        if (!raw.isEmpty()) {
            for (String item : raw.split(",")) {
                String trimmed = item.trim();
                if (!trimmed.isEmpty() && !list.contains(trimmed) && list.size() < 3) {
                    list.add(trimmed);
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(list.get(i));
        }
        prefs.edit().putString(PREF_RECENT_IPS, sb.toString()).putString(PREF_LAST_IP, ip).apply();
    }

    private void renderRecentWifiHosts() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String raw = prefs.getString(PREF_RECENT_IPS, "");
        List<String> ips = new ArrayList<>();
        if (!raw.isEmpty()) {
            for (String s : raw.split(",")) {
                if (!s.trim().isEmpty()) ips.add(s.trim());
            }
        }
        if (ips.isEmpty()) {
            wifiRecentSection.setVisibility(View.GONE);
            return;
        }
        wifiRecentSection.setVisibility(View.VISIBLE);
        wifiRecentRow.removeAllViews();

        String activeIp = (networkManager != null && networkManager.isConnected())
                ? networkManager.getConnectedHost() : "";

        for (int i = 0; i < ips.size(); i++) {
            final String ip = ips.get(i);
            TextView chip = new TextView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(32), 1f);
            if (i < ips.size() - 1) lp.setMarginEnd(dp(8));
            chip.setLayoutParams(lp);
            chip.setGravity(Gravity.CENTER);
            chip.setTypeface(android.graphics.Typeface.MONOSPACE);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);

            String[] parts = ip.split("\\.");
            String shortLabel = parts.length == 4 ? "." + parts[2] + "." + parts[3] : ip;
            chip.setText(shortLabel);

            boolean isCurrent = ip.equals(activeIp);
            chip.setBackgroundResource(isCurrent ? R.drawable.u_bg_active : R.drawable.u_bg_raised_btn);
            chip.setTextColor(getColorCompat(isCurrent ? R.color.g_text_primary : R.color.g_text_secondary));
            chip.setOnClickListener(v -> {
                ipInput.setText(ip);
                if (networkManager != null && networkManager.isConnected()) {
                    networkManager.disconnect();
                }
                handleWifiConnect();
            });
            wifiRecentRow.addView(chip);
        }
    }

    // --- Bluetooth Connection & Multi-Device Hub ---
    private void handleBtConnect() {
        if (hidManager != null && hidManager.isConnected()) {
            userExplicitlyDisconnectedBt = true;
            hidManager.disconnect();
            if (networkManager == null || !networkManager.isConnected()) {
                HidKeepAliveService.stop(this);
            }
            appendLog("BT", "Disconnected by user");
            renderPairedDevicesUI();
            updateStartButtonReadyState();
            return;
        }

        if (hidManager == null || !hidManager.isRegistered()) {
            setHeaderStatus("BT initializing", 1);
            appendLog("ERR", "Bluetooth HID profile not registered yet");
            return;
        }

        if (pairedDevicesList.isEmpty() || selectedBtIndex < 0 || selectedBtIndex >= pairedDevicesList.size()) {
            setHeaderStatus("No host selected", 1);
            requestDiscoverable();
            return;
        }

        BluetoothDevice target = pairedDevicesList.get(selectedBtIndex);
        connectSpecificBtDevice(target);
    }

    private void connectSpecificBtDevice(BluetoothDevice device) {
        if (hidManager == null || !hidManager.isRegistered()) {
            showTopToast("Bluetooth HID profile initializing");
            return;
        }
        btRecoveryBanner.setVisibility(View.GONE);
        String name = hidManager.getDeviceName(device);
        setHeaderStatus("Connecting", 1);
        appendLog("BT", "Connecting to " + name);

        boolean initiated = hidManager.connectToDevice(device);
        if (!initiated) {
            setHeaderStatus("Link rejected", 2);
            btRecoveryBanner.setVisibility(View.VISIBLE);
            appendLog("ERR", "Host rejected incoming L2CAP connection");
        }
    }

    private void requestDiscoverable() {
        BluetoothAdapter btAdapter = BluetoothAdapter.getDefaultAdapter();
        if (btAdapter == null || !btAdapter.isEnabled()) {
            appendLog("ERR", "Enable Bluetooth in system settings first");
            showTopToast("Enable Bluetooth first");
            return;
        }
        try {
            Intent intent = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            intent.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
            startActivity(intent);
            appendLog("BT", "Requested Bluetooth discoverability (120s)");
            discoverableLeftSec = 120;
            mainHandler.removeCallbacks(discoverableTickRunnable);
            mainHandler.post(discoverableTickRunnable);
        } catch (SecurityException e) {
            appendLog("ERR", "Bluetooth advertise permission denied");
        } catch (Exception e) {
            appendLog("ERR", "Discoverable error: " + e.getMessage());
        }
    }

    // --- USB Connection ---
    private UsbHidManager createUsbManager() {
        UsbHidManager manager = new UsbHidManager();
        manager.setPressReleaseGapMs(holdGapMs);
        return manager;
    }

    private void handleUsbConnect() {
        if (usbManager == null) usbManager = createUsbManager();

        if (usbManager.isSetup()) {
            usbManager.cleanup();
            usbManager = createUsbManager();
            appendLog("LINK", "USB gadget disabled by user");
            syncConnectionStatusForCurrentMode();
            return;
        }

        setHeaderStatus("Checking root", 1);
        usbRootStatus.setText("Checking su");
        usbManager.setCallback(new UsbHidManager.UsbCallback() {
            @Override
            public void onUsbReady() {
                syncConnectionStatusForCurrentMode();
                appendLog("OK", "USB HID active on /dev/hidg0");
                showTopToast("USB HID ready");
                vibrate();
            }

            @Override
            public void onUsbError(String error) {
                setHeaderStatus("USB failed", 2);
                usbRootStatus.setText("Root required");
                usbRootStatus.setTextColor(getColorCompat(R.color.g_neg));
                String summary = error.contains("\n") ? error.substring(0, error.indexOf('\n')) : error;
                appendLog("ERR", summary);
                updateStartButtonReadyState();
            }

            @Override
            public void onUsbStatusChanged(String status) {
                appendLog("LINK", status);
            }
        });
        usbManager.setupUsbGadget();
    }

    // ==================== BLUETOOTH PROFILE & HOST ROWS ====================

    private void initBluetooth() {
        hidManager = new BluetoothHidManager(this);
        hidManager.setPressReleaseGapMs(holdGapMs);
        if (!hidManager.isBluetoothAvailable() || !hidManager.isBluetoothEnabled()) {
            appendLog("BT", "Bluetooth adapter disabled or unavailable");
            renderPairedDevicesUI();
            return;
        }

        hidManager.setCallback(new BluetoothHidManager.ConnectionCallback() {
            @Override
            public void onAppRegistered() {
                appendLog("OK", "Registered boot keyboard descriptor with QoS");
                loadPairedDevices();
                if (currentMode == MODE_BLUETOOTH && !pairedDevicesList.isEmpty()) {
                    SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
                    String lastMac = prefs.getString(PREF_LAST_BT_MAC, null);
                    if (lastMac != null) {
                        for (int i = 0; i < pairedDevicesList.size(); i++) {
                            if (pairedDevicesList.get(i).getAddress().equals(lastMac)) {
                                selectedBtIndex = i;
                                renderPairedDevicesUI();
                                appendLog("BT", "Auto-connecting to " + getSafeDeviceName(pairedDevicesList.get(i)));
                                hidManager.connectToDevice(pairedDevicesList.get(i));
                                break;
                            }
                        }
                    }
                }
            }

            @Override
            public void onAppRegistrationFailed(String reason) {
                appendLog("ERR", "BT HID registration failed: " + reason);
                if (currentMode == MODE_BLUETOOTH) setHeaderStatus("BT unavailable", 2);
            }

            @Override
            public void onDeviceConnected(BluetoothDevice device) {
                btRecoveryBanner.setVisibility(View.GONE);
                for (int i = 0; i < pairedDevicesList.size(); i++) {
                    if (pairedDevicesList.get(i).getAddress().equals(device.getAddress())) {
                        selectedBtIndex = i;
                        break;
                    }
                }
                String name = getSafeDeviceName(device);
                userExplicitlyDisconnectedBt = false;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putString(PREF_LAST_BT_MAC, device.getAddress()).apply();
                HidKeepAliveService.start(MainActivity.this, "Bluetooth HID · " + name);

                appendLog("LINK", "Connected to " + name);
                if (currentMode == MODE_BLUETOOTH) {
                    setHeaderStatus(name, 0);
                    connectionStatus.setText("Bluetooth HID active");
                }
                renderPairedDevicesUI();
                updateStartButtonReadyState();
                syncGyroAndMousePipelineState();
                showTopToast("Connected to " + name);
                vibrate();
            }

            @Override
            public void onDeviceDisconnected(BluetoothDevice device) {
                if (isDestroyed() || isFinishing()) return;
                if (currentMode == MODE_BLUETOOTH) bindPointerTransport(MODE_BLUETOOTH);
                if (isTyping && currentMode == MODE_BLUETOOTH) stopTyping();
                if (networkManager == null || !networkManager.isConnected()) {
                    HidKeepAliveService.stop(MainActivity.this);
                }
                appendLog("BT", "Disconnected from " + getSafeDeviceName(device));
                if (currentMode == MODE_BLUETOOTH) {
                    setHeaderStatus("Standby", 1);
                    connectionStatus.setText("Keystroke bridge");
                }
                renderPairedDevicesUI();
                updateStartButtonReadyState();
                syncGyroAndMousePipelineState();
            }

            @Override
            public void onDeviceConnecting(BluetoothDevice device) {
                if (currentMode == MODE_BLUETOOTH) setHeaderStatus("Connecting", 1);
                renderPairedDevicesUI();
            }

            @Override
            public void onProfileReady() {
                appendLog("BT", "HID Device profile proxy connected");
            }

            @Override
            public void onProfileDisconnected() {
                appendLog("ERR", "HID Device profile proxy lost");
                renderPairedDevicesUI();
            }

            @Override
            public void onLog(String message) {
                appendLog("BT", message);
            }
        });

        hidManager.init();
    }

    private void loadPairedDevices() {
        pairedDevicesList.clear();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter != null && adapter.isEnabled()) {
            try {
                Set<BluetoothDevice> bonded = adapter.getBondedDevices();
                if (bonded != null) {
                    pairedDevicesList.addAll(bonded);
                }
            } catch (SecurityException e) {
                appendLog("ERR", "Bluetooth permission denied");
            }
        }
        if (selectedBtIndex >= pairedDevicesList.size()) {
            selectedBtIndex = 0;
        }
        renderPairedDevicesUI();
    }

    private void renderPairedDevicesUI() {
        if (pairedDevicesList.isEmpty()) {
            activeHostRow.setBackgroundResource(R.drawable.u_bg_raised);
            activeHostIcon.setImageResource(R.drawable.ic_u_bt);
            activeHostName.setText("No paired devices");
            activeHostSub.setText("Tap Pair new below to make phone discoverable");
            btnBtConnect.setText("Pair");
            btnBtConnect.setBackgroundResource(R.drawable.u_btn_primary_sm);
            btnBtConnect.setTextColor(getColorCompat(R.color.g_btn_primary_text));
            otherDevicesHeader.setVisibility(View.GONE);
            otherDevicesQuickRow.setVisibility(View.GONE);
            otherDevicesFullList.setVisibility(View.GONE);
            return;
        }

        BluetoothDevice activeDev = pairedDevicesList.get(selectedBtIndex);
        boolean isConn = hidManager != null && hidManager.isConnected()
                && hidManager.getConnectedDevice() != null
                && hidManager.getConnectedDevice().getAddress().equals(activeDev.getAddress());

        int iconRes = getDeviceIconRes(activeDev);
        String kind = getDeviceKindLabel(activeDev);
        String savedMac = getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_LAST_BT_MAC, "");
        boolean isAuto = activeDev.getAddress().equals(savedMac);

        activeHostRow.setBackgroundResource(isConn ? R.drawable.u_bg_active_row : R.drawable.u_bg_raised);
        activeHostIcon.setImageResource(iconRes);
        activeHostName.setText(getSafeDeviceName(activeDev));
        activeHostSub.setText(kind + " · " + (isConn ? "Active" : (isAuto ? "Auto-link" : "Standby")));

        if (isConn) {
            btnBtConnect.setText("Disconnect");
            btnBtConnect.setBackgroundResource(R.drawable.u_btn_danger_sm);
            btnBtConnect.setTextColor(getColorCompat(R.color.g_btn_danger_text));
        } else {
            btnBtConnect.setText("Connect");
            btnBtConnect.setBackgroundResource(R.drawable.u_btn_primary_sm);
            btnBtConnect.setTextColor(getColorCompat(R.color.g_btn_primary_text));
        }

        int otherCount = pairedDevicesList.size() - 1;
        if (otherCount <= 0) {
            otherDevicesHeader.setVisibility(View.GONE);
            otherDevicesQuickRow.setVisibility(View.GONE);
            otherDevicesFullList.setVisibility(View.GONE);
            return;
        }

        otherDevicesHeader.setVisibility(View.VISIBLE);
        otherDevicesLabel.setText("Other paired devices (" + otherCount + ")");
        otherDevicesToggleText.setText(showAllOtherDevices ? "Collapse" : "Show all");
        otherDevicesChevron.setImageResource(showAllOtherDevices
                ? R.drawable.ic_u_chevron_up : R.drawable.ic_u_chevron_down);

        LayoutInflater inflater = LayoutInflater.from(this);
        otherDevicesQuickRow.removeAllViews();
        otherDevicesFullList.removeAllViews();

        if (showAllOtherDevices) {
            otherDevicesQuickRow.setVisibility(View.GONE);
            otherDevicesFullList.setVisibility(View.VISIBLE);

            for (int i = 0; i < pairedDevicesList.size(); i++) {
                if (i == selectedBtIndex) continue;
                final int idx = i;
                final BluetoothDevice d = pairedDevicesList.get(i);
                View row = inflater.inflate(R.layout.item_paired_host_row, otherDevicesFullList, false);
                ImageView icon = row.findViewById(R.id.row_host_icon);
                TextView name = row.findViewById(R.id.row_host_name);
                TextView meta = row.findViewById(R.id.row_host_meta);
                TextView action = row.findViewById(R.id.row_host_action);

                icon.setImageResource(getDeviceIconRes(d));
                name.setText(getSafeDeviceName(d));
                String shortMac = d.getAddress().length() >= 8 ? d.getAddress().substring(0, 8) : d.getAddress();
                meta.setText(getDeviceKindLabel(d) + " · " + shortMac);

                boolean hidCapable = isHidCapableDevice(d);
                if (hidCapable) {
                    action.setText("Connect");
                    action.setBackgroundResource(R.drawable.u_btn_primary_sm);
                    action.setTextColor(getColorCompat(R.color.g_btn_primary_text));
                    row.setOnClickListener(v -> {
                        selectedBtIndex = idx;
                        showAllOtherDevices = false;
                        renderPairedDevicesUI();
                        connectSpecificBtDevice(d);
                    });
                } else {
                    action.setText("No HID");
                    action.setBackgroundResource(0);
                    action.setTextColor(getColorCompat(R.color.g_text_muted));
                    row.setOnClickListener(v -> showTopToast("Audio and wearable profiles do not accept HID input"));
                }
                otherDevicesFullList.addView(row);
            }
        } else {
            otherDevicesFullList.setVisibility(View.GONE);
            otherDevicesQuickRow.setVisibility(View.VISIBLE);

            int added = 0;
            for (int i = 0; i < pairedDevicesList.size() && added < 2; i++) {
                if (i == selectedBtIndex) continue;
                final int idx = i;
                final BluetoothDevice d = pairedDevicesList.get(i);
                View tile = inflater.inflate(R.layout.item_quick_host_tile, otherDevicesQuickRow, false);
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) tile.getLayoutParams();
                if (added == 0 && otherCount > 1) {
                    lp.setMarginEnd(dp(8));
                }
                tile.setLayoutParams(lp);

                ImageView icon = tile.findViewById(R.id.tile_host_icon);
                TextView name = tile.findViewById(R.id.tile_host_name);
                icon.setImageResource(getDeviceIconRes(d));
                name.setText(getSafeDeviceName(d));

                tile.setOnClickListener(v -> {
                    if (!isHidCapableDevice(d)) {
                        showTopToast("Audio and wearable profiles do not accept HID input");
                        return;
                    }
                    selectedBtIndex = idx;
                    renderPairedDevicesUI();
                    connectSpecificBtDevice(d);
                });
                otherDevicesQuickRow.addView(tile);
                added++;
            }
        }
    }

    private String getSafeDeviceName(BluetoothDevice device) {
        if (device == null) return "Unknown";
        try {
            String n = device.getName();
            return (n != null && !n.isEmpty()) ? n : device.getAddress();
        } catch (SecurityException e) {
            return device.getAddress();
        }
    }

    private int getDeviceIconRes(BluetoothDevice device) {
        try {
            BluetoothClass bc = device.getBluetoothClass();
            if (bc != null) {
                switch (bc.getMajorDeviceClass()) {
                    case BluetoothClass.Device.Major.COMPUTER: return R.drawable.ic_u_laptop;
                    case BluetoothClass.Device.Major.PHONE: return R.drawable.ic_u_phone;
                    case BluetoothClass.Device.Major.AUDIO_VIDEO: return R.drawable.ic_u_headset;
                    case BluetoothClass.Device.Major.WEARABLE: return R.drawable.ic_u_watch;
                    default: return R.drawable.ic_u_bt;
                }
            }
        } catch (SecurityException ignored) {}
        return R.drawable.ic_u_laptop;
    }

    private String getDeviceKindLabel(BluetoothDevice device) {
        try {
            BluetoothClass bc = device.getBluetoothClass();
            if (bc != null) {
                switch (bc.getMajorDeviceClass()) {
                    case BluetoothClass.Device.Major.COMPUTER: return "Computer";
                    case BluetoothClass.Device.Major.PHONE: return "Phone";
                    case BluetoothClass.Device.Major.AUDIO_VIDEO: return "Audio";
                    case BluetoothClass.Device.Major.WEARABLE: return "Wearable";
                    case BluetoothClass.Device.Major.PERIPHERAL: return "Peripheral";
                    default: return "Host";
                }
            }
        } catch (SecurityException ignored) {}
        return "Host";
    }

    private boolean isHidCapableDevice(BluetoothDevice device) {
        try {
            BluetoothClass bc = device.getBluetoothClass();
            if (bc != null) {
                int major = bc.getMajorDeviceClass();
                return major != BluetoothClass.Device.Major.AUDIO_VIDEO
                        && major != BluetoothClass.Device.Major.WEARABLE;
            }
        } catch (SecurityException ignored) {}
        return true;
    }

    // ==================== TYPING, FOCUS COUNTDOWN & INSTANT KEYCAPS ====================

    private void pasteFromClipboard(boolean autoStartAfterPaste) {
        if (isTyping || isCountingDown) return;
        ClipboardManager cb = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cb == null || !cb.hasPrimaryClip() || cb.getPrimaryClip() == null
                || cb.getPrimaryClip().getItemCount() == 0) {
            showTopToast("Clipboard is empty");
            return;
        }
        CharSequence pasted = cb.getPrimaryClip().getItemAt(0).coerceToText(this);
        if (pasted == null || pasted.length() == 0) {
            showTopToast("Clipboard has no text");
            return;
        }
        textInput.setText(pasted.toString());
        textInput.setSelection(textInput.getText().length());
        showTopToast("Pasted " + pasted.length() + " chars");
        if (autoStartAfterPaste && isCurrentModeConnected()) {
            startTypingFlow();
        }
    }

    private void sendInstantHidKey(String keyLabel, byte modifier, byte keyCode, String wifiFallback) {
        if (!isCurrentModeConnected()) {
            showTopToast("Connect a host device first");
            return;
        }
        final long session = inputSession;
        final int transport = currentMode;
        liveInputExecutor.execute(() -> {
            if (session != inputSession) return;
            boolean ok = false;
            if (transport == MODE_BLUETOOTH && hidManager != null) {
                ok = hidManager.sendRawHidKey(modifier, keyCode);
            } else if (transport == MODE_USB && usbManager != null) {
                ok = usbManager.sendRawHidKey(modifier, keyCode);
            } else if (transport == MODE_WIFI && networkManager != null) {
                switch (keyLabel) {
                    case "Ctrl+C": ok = networkManager.sendCombo("CTRL_C"); break;
                    case "GUI": ok = networkManager.sendCombo("GUI"); break;
                    case "Esc": ok = networkManager.sendCombo("ESC"); break;
                    default: ok = !wifiFallback.isEmpty() && networkManager.sendKey(wifiFallback.charAt(0));
                }
            }
            final boolean sentOk = ok;
            mainHandler.post(() -> {
                if (sentOk) {
                    appendLog("OK", "Sent keystroke " + keyLabel);
                    showTopToast("Sent " + keyLabel);
                    vibrate();
                } else {
                    appendLog("ERR", "Keystroke " + keyLabel + " not supported on active transport");
                }
            });
        });
    }

    private void startTypingFlow() {
        String text = textInput.getText().toString();
        if (text.isEmpty()) {
            setHeaderStatus("Empty payload", 1);
            showTopToast("Paste or enter payload text first");
            return;
        }
        if (!isCurrentModeConnected()) {
            setHeaderStatus("Standby", 1);
            showTopToast("Connect a host device above first");
            return;
        }

        completionStatsRow.setVisibility(View.GONE);

        if (focusDelaySec > 0) {
            isCountingDown = true;
            countdownRemaining = focusDelaySec;
            textInput.setEnabled(false);
            countdownCard.setVisibility(View.VISIBLE);
            countdownTimerText.setText(countdownRemaining + "s");
            countdownSubtitle.setText("Click the target input field on your host. Transmission of "
                    + text.length() + " characters begins when the timer reaches zero.");

            btnStartStop.setBackgroundResource(R.drawable.u_btn_danger);
            int dangerText = getColorCompat(R.color.g_btn_danger_text);
            textStartStop.setTextColor(dangerText);
            iconStartStop.setImageResource(R.drawable.ic_u_stop);
            iconStartStop.setColorFilter(dangerText);
            textStartStop.setText("Focus host (" + countdownRemaining + "s)");

            setHeaderStatus("Starting in " + countdownRemaining + "s", 1);
            appendLog("WAIT", "Focus countdown " + countdownRemaining + "s armed");
            mainHandler.removeCallbacks(countdownTickRunnable);
            mainHandler.postDelayed(countdownTickRunnable, 1000);
        } else {
            beginKeystrokeThread();
        }
    }

    private void cancelArmedCountdown() {
        isCountingDown = false;
        mainHandler.removeCallbacks(countdownTickRunnable);
        countdownCard.setVisibility(View.GONE);
        textInput.setEnabled(true);
        appendLog("WAIT", "Countdown cancelled");
        syncConnectionStatusForCurrentMode();
    }

    private void beginKeystrokeThread() {
        final String text = KeyboardTranslator.normalizeText(textInput.getText().toString());
        if (text.isEmpty() || !isCurrentModeConnected()) {
            textInput.setEnabled(true);
            updateStartButtonReadyState();
            return;
        }

        isTyping = true;
        isPaused = false;
        textInput.setEnabled(false);
        textInput.setVisibility(View.GONE);
        liveStreamView.setVisibility(View.VISIBLE);
        liveStreamView.setText(text);

        btnStartStop.setBackgroundResource(R.drawable.u_btn_danger);
        int dangerCol = getColorCompat(R.color.g_btn_danger_text);
        textStartStop.setTextColor(dangerCol);
        iconStartStop.setImageResource(R.drawable.ic_u_stop);
        iconStartStop.setColorFilter(dangerCol);
        textStartStop.setText("Stop (0%)");

        btnPauseResume.setVisibility(View.VISIBLE);
        iconPauseResume.setImageResource(R.drawable.ic_u_pause);
        textPauseResume.setText("Pause");
        activeKeyGroup.setVisibility(View.VISIBLE);

        progressBar.setMax(text.length());
        progressBar.setProgress(0);

        String modeLabel = currentMode == MODE_WIFI ? "WiFi" : currentMode == MODE_BLUETOOTH ? "BT" : "USB";
        setHeaderStatus("Typing via " + modeLabel, 0);
        appendLog("START", "Sending " + text.length() + " chars via " + modeLabel);
        vibrate();

        if (currentMode == MODE_WIFI && networkManager != null) {
            networkManager.notifyStart();
        }

        final long startRealtimeMs = SystemClock.elapsedRealtime();

        typingThread = new Thread(() -> {
            int total = text.length();
            int sent = 0;
            int skipped = 0;

            UsbHidManager.BatchSender batchSender = null;
            if (currentMode == MODE_USB && usbManager != null) {
                batchSender = usbManager.createBatchSender();
                if (!batchSender.open()) {
                    mainHandler.post(() -> {
                        appendLog("ERR", "USB root batch shell failed");
                        stopTyping();
                    });
                    return;
                }
            }

            try {
                for (int i = 0; i < total && isTyping; i++) {
                    while (isPaused && isTyping) {
                        try { Thread.sleep(80); } catch (InterruptedException e) { break; }
                    }
                    if (!isTyping) break;

                    char c = text.charAt(i);
                    boolean ok = false;
                    if (currentMode == MODE_WIFI && networkManager != null) {
                        ok = networkManager.sendKey(c);
                    } else if (currentMode == MODE_BLUETOOTH && hidManager != null) {
                        ok = hidManager.sendKey(c);
                    } else if (currentMode == MODE_USB && batchSender != null) {
                        ok = batchSender.sendKey(c);
                    }

                    if (ok) sent++; else skipped++;

                    final int index = i;
                    final int prog = i + 1;
                    final int fSent = sent;
                    final int fSkip = skipped;
                    final char currentChar = c;

                    mainHandler.post(() -> {
                        if (!isTyping) return;
                        progressBar.setProgress(prog);
                        int pct = Math.round((prog * 100f) / total);
                        textStartStop.setText("Stop (" + pct + "%)");
                        progressText.setText(prog + " / " + total + " · " + fSkip + " skipped");
                        activeKeyCap.setText(formatKeycapToken(currentChar));
                        renderLiveCursorSpan(text, index);
                    });

                    try { Thread.sleep(typingDelayMs); } catch (InterruptedException e) { break; }
                }
            } finally {
                if (batchSender != null) batchSender.close();
                if (currentMode == MODE_BLUETOOTH && hidManager != null) hidManager.releaseAllKeys();
                if (currentMode == MODE_WIFI && networkManager != null) networkManager.notifyStop();
            }

            final int finalSent = sent;
            final int finalSkipped = skipped;
            final boolean finishedNaturally = isTyping;
            final float elapsedSec = (SystemClock.elapsedRealtime() - startRealtimeMs) / 1000f;

            mainHandler.post(() -> {
                isTyping = false;
                isPaused = false;
                liveStreamView.setVisibility(View.GONE);
                textInput.setVisibility(View.VISIBLE);
                textInput.setEnabled(true);
                btnPauseResume.setVisibility(View.GONE);
                activeKeyGroup.setVisibility(View.GONE);

                syncConnectionStatusForCurrentMode();

                if (finishedNaturally) {
                    progressText.setText("Sent " + finalSent + ", skipped " + finalSkipped);
                    statSentVal.setText(String.valueOf(finalSent));
                    statSkippedVal.setText(String.valueOf(finalSkipped));
                    statDurationVal.setText(String.format(Locale.US, "%.1fs", elapsedSec));
                    completionStatsRow.setVisibility(View.VISIBLE);
                    appendLog("OK", "Sent " + finalSent + ", skipped " + finalSkipped);
                    showTopToast("Sent " + finalSent + " characters");
                    vibrate();
                }
            });
        });
        typingThread.start();
    }

    private void renderLiveCursorSpan(String fullText, int activeIdx) {
        if (fullText.isEmpty() || activeIdx < 0 || activeIdx >= fullText.length()) return;
        int windowStart = Math.max(0, activeIdx - 90);
        int windowEnd = Math.min(fullText.length(), activeIdx + 90);
        String slice = fullText.substring(windowStart, windowEnd);
        int relIdx = activeIdx - windowStart;

        SpannableStringBuilder ssb = new SpannableStringBuilder(slice);
        int colSec = getColorCompat(R.color.g_text_secondary);
        int colMuted = getColorCompat(R.color.g_text_muted);
        int colAccentBg = getColorCompat(R.color.g_accent);
        int colAccentFg = getColorCompat(R.color.g_accent_on);

        if (relIdx > 0) {
            ssb.setSpan(new ForegroundColorSpan(colSec), 0, relIdx, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        ssb.setSpan(new BackgroundColorSpan(colAccentBg), relIdx, relIdx + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ssb.setSpan(new ForegroundColorSpan(colAccentFg), relIdx, relIdx + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (relIdx + 1 < slice.length()) {
            ssb.setSpan(new ForegroundColorSpan(colMuted), relIdx + 1, slice.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        liveStreamView.setText(ssb);
    }

    private String formatKeycapToken(char c) {
        if (c == '\n' || c == '\r') return "Enter";
        if (c == '\t') return "Tab";
        if (c == ' ') return "Space";
        return String.valueOf(c);
    }

    private void stopTyping() {
        isTyping = false;
        isPaused = false;
        if (typingThread != null) typingThread.interrupt();
        if (currentMode == MODE_BLUETOOTH && hidManager != null) hidManager.releaseAllKeys();
        if (currentMode == MODE_WIFI && networkManager != null) networkManager.notifyStop();

        liveStreamView.setVisibility(View.GONE);
        textInput.setVisibility(View.VISIBLE);
        textInput.setEnabled(true);
        btnPauseResume.setVisibility(View.GONE);
        activeKeyGroup.setVisibility(View.GONE);
        progressText.setText("Stopped");
        appendLog("HOLD", "Stopped transmission");
        syncConnectionStatusForCurrentMode();
    }

    // ==================== BOTTOM SHEETS (SPEED DIAL & SETUP GUIDE) ====================

    private void showSpeedDialSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(this, R.style.Theme_HIDKeyboard_BottomSheet);
        View sheet = LayoutInflater.from(this).inflate(R.layout.sheet_speed_dial, null);
        dialog.setContentView(sheet);

        sheet.findViewById(R.id.btn_close_speed_dial).setOnClickListener(v -> dialog.dismiss());

        LinearLayout hostsContainer = sheet.findViewById(R.id.speed_dial_hosts_container);
        int slotNum = 1;

        for (int i = 0; i < pairedDevicesList.size() && slotNum <= 2; i++) {
            final int idx = i;
            final BluetoothDevice dev = pairedDevicesList.get(i);
            if (!isHidCapableDevice(dev)) continue;

            boolean isActive = currentMode == MODE_BLUETOOTH && hidManager != null
                    && hidManager.isConnected() && hidManager.getConnectedDevice() != null
                    && hidManager.getConnectedDevice().getAddress().equals(dev.getAddress());

            View row = buildSpeedDialHostRow("D" + slotNum, getSafeDeviceName(dev),
                    isActive ? "Connected" : "Bluetooth HID", isActive);
            row.setOnClickListener(v -> {
                dialog.dismiss();
                if (currentMode != MODE_BLUETOOTH) setMode(MODE_BLUETOOTH);
                selectedBtIndex = idx;
                renderPairedDevicesUI();
                connectSpecificBtDevice(dev);
            });
            hostsContainer.addView(row);
            slotNum++;
        }

        String savedIp = getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_LAST_IP, "");
        if (!savedIp.isEmpty()) {
            boolean wifiActive = currentMode == MODE_WIFI && networkManager != null && networkManager.isConnected();
            View wifiRow = buildSpeedDialHostRow("D" + slotNum, savedIp + ":7654",
                    wifiActive ? "Connected" : "WiFi socket", wifiActive);
            wifiRow.setOnClickListener(v -> {
                dialog.dismiss();
                if (currentMode != MODE_WIFI) setMode(MODE_WIFI);
                ipInput.setText(savedIp);
                if (networkManager == null || !networkManager.isConnected()) {
                    handleWifiConnect();
                }
            });
            hostsContainer.addView(wifiRow);
        } else if (hostsContainer.getChildCount() == 0) {
            View emptyRow = buildSpeedDialHostRow("D1", "Pair a Bluetooth or WiFi host", "Tap to scan", false);
            emptyRow.setOnClickListener(v -> {
                dialog.dismiss();
                requestDiscoverable();
            });
            hostsContainer.addView(emptyRow);
        }

        sheet.findViewById(R.id.sd_action_paste_type).setOnClickListener(v -> {
            dialog.dismiss();
            pasteFromClipboard(true);
        });

        sheet.findViewById(R.id.sd_action_send_enter).setOnClickListener(v -> {
            dialog.dismiss();
            sendInstantHidKey("Enter", (byte) 0x00, (byte) 0x28, "\n");
        });

        sheet.findViewById(R.id.sd_action_discoverable).setOnClickListener(v -> {
            dialog.dismiss();
            requestDiscoverable();
        });

        TextView themeBadge = sheet.findViewById(R.id.sd_theme_badge);
        int mode = AppCompatDelegate.getDefaultNightMode();
        if (mode == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM || mode == AppCompatDelegate.MODE_NIGHT_UNSPECIFIED) {
            themeBadge.setText(isCurrentlyDarkTheme() ? "System (dark)" : "System (light)");
        } else if (mode == AppCompatDelegate.MODE_NIGHT_YES) {
            themeBadge.setText("Graphite dark");
        } else {
            themeBadge.setText("Graphite light");
        }
        sheet.findViewById(R.id.sd_action_toggle_theme).setOnClickListener(v -> {
            dialog.dismiss();
            toggleGraphiteTheme();
        });

        sheet.findViewById(R.id.sd_action_release_keys).setOnClickListener(v -> {
            dialog.dismiss();
            if (isCountingDown) cancelArmedCountdown();
            if (isTyping) stopTyping();
            if (hidManager != null) hidManager.releaseAllKeys();
            appendLog("OK", "Released all HID modifier and key states");
            showTopToast("Released all keys");
        });

        dialog.show();
    }

    private View buildSpeedDialHostRow(String keyCode, String hostTitle, String rightState, boolean active) {
        LinearLayout row = new LinearLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setBackgroundResource(active ? R.drawable.u_bg_active_row : R.drawable.u_bg_raised_btn);
        row.setClickable(true);
        row.setFocusable(true);

        TextView cap = new TextView(this);
        LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(22));
        capLp.setMarginEnd(dp(10));
        cap.setLayoutParams(capLp);
        cap.setPadding(dp(6), 0, dp(6), 0);
        cap.setGravity(Gravity.CENTER);
        cap.setText(keyCode);
        cap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        cap.setTypeface(android.graphics.Typeface.MONOSPACE);
        cap.setTextColor(getColorCompat(R.color.g_text_primary));
        cap.setBackgroundResource(R.drawable.u_bg_keycap);

        TextView title = new TextView(this);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        title.setText(hostTitle);
        title.setSingleLine(true);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        title.setTextColor(getColorCompat(R.color.g_text_primary));

        TextView state = new TextView(this);
        state.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        state.setText(rightState);
        state.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        state.setTextColor(getColorCompat(active ? R.color.g_pos : R.color.g_text_muted));

        row.addView(cap);
        row.addView(title);
        row.addView(state);
        return row;
    }

    private void showSetupGuideSheet(int initialMode) {
        BottomSheetDialog dialog = new BottomSheetDialog(this, R.style.Theme_HIDKeyboard_BottomSheet);
        View sheet = LayoutInflater.from(this).inflate(R.layout.sheet_setup_guide, null);
        dialog.setContentView(sheet);

        sheet.findViewById(R.id.btn_close_guide).setOnClickListener(v -> dialog.dismiss());

        TextView tWifi = sheet.findViewById(R.id.guide_tab_wifi);
        TextView tBt = sheet.findViewById(R.id.guide_tab_bt);
        TextView tUsb = sheet.findViewById(R.id.guide_tab_usb);
        TextView s1 = sheet.findViewById(R.id.guide_step_1);
        TextView s2 = sheet.findViewById(R.id.guide_step_2);
        TextView s3 = sheet.findViewById(R.id.guide_step_3);

        Runnable[] applyGuide = new Runnable[1];
        final int[] selected = {initialMode};

        applyGuide[0] = () -> {
            TextView[] tabs = {tWifi, tBt, tUsb};
            for (int i = 0; i < 3; i++) {
                boolean act = i == selected[0];
                tabs[i].setBackgroundResource(act ? R.drawable.u_bg_active : 0);
                tabs[i].setTextColor(getColorCompat(act ? R.color.g_text_primary : R.color.g_text_muted));
            }
            if (selected[0] == MODE_WIFI) {
                s1.setText("Connect both phone and computer to the same WiFi network");
                s2.setText("Run python server.py on your computer to start listening on port 7654");
                s3.setText("Enter the displayed laptop IP address and tap Connect WiFi");
            } else if (selected[0] == MODE_BLUETOOTH) {
                s1.setText("Enable Bluetooth on both your phone and target computer");
                s2.setText("Tap Pair new (120s) and initiate pairing from your computer's Bluetooth menu");
                s3.setText("Select your computer in Paired devices and tap Connect");
            } else {
                s1.setText("Connect your phone to the target PC or BIOS screen with a USB data cable");
                s2.setText("Tap Setup USB HID and grant Superuser root permission when prompted");
                s3.setText("Direct 8-byte boot keyboard reports stream through /dev/hidg0");
            }
        };

        tWifi.setOnClickListener(v -> { selected[0] = MODE_WIFI; applyGuide[0].run(); });
        tBt.setOnClickListener(v -> { selected[0] = MODE_BLUETOOTH; applyGuide[0].run(); });
        tUsb.setOnClickListener(v -> { selected[0] = MODE_USB; applyGuide[0].run(); });

        applyGuide[0].run();
        dialog.show();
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
        usbManager = createUsbManager();
        initBluetooth();
        loadPairedDevices();
        appendLog("INFO", "Ready. Select protocol and connect host");
    }

    // ==================== STATUS, LOGGING & HELPERS ====================

    /**
     * @param tone 0 = positive (green dot), 1 = warning/standby (amber dot), 2 = error (red dot)
     */
    private void setHeaderStatus(String label, int tone) {
        statusText.setText(label);
        if (tone == 0) statusDot.setBackgroundResource(R.drawable.u_dot_ok);
        else if (tone == 2) statusDot.setBackgroundResource(R.drawable.u_dot_err);
        else statusDot.setBackgroundResource(R.drawable.u_dot_warn);
    }

    private void showTopToast(String message) {
        mainHandler.removeCallbacks(hideToastRunnable);
        topToastText.setText(message);
        topToastBanner.setVisibility(View.VISIBLE);
        mainHandler.postDelayed(hideToastRunnable, 2200);
    }

    private void setLogFilter(String filter) {
        activeLogFilter = filter;
        TextView[] tabs = {logFilterAll, logFilterLink, logFilterBt, logFilterErr};
        String[] keys = {"ALL", "LINK", "BT", "ERR"};
        for (int i = 0; i < 4; i++) {
            boolean act = keys[i].equals(filter);
            tabs[i].setBackgroundResource(act ? R.drawable.u_bg_active : 0);
            tabs[i].setTextColor(getColorCompat(act ? R.color.g_text_primary : R.color.g_text_muted));
        }
        refreshLogViews();
    }

    private void appendLog(String tag, String msg) {
        String cleanMsg = msg.replace("!", "");
        String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        mainHandler.post(() -> {
            logEntries.add(new LogEntry(time, tag, cleanMsg));
            if (logEntries.size() > 120) {
                logEntries.remove(0);
            }
            refreshLogViews();
        });
    }

    private void refreshLogViews() {
        logCountText.setText("Log (" + logEntries.size() + ")");
        if (logEntries.isEmpty()) {
            logTickerText.setText("Log empty");
            logText.setText("");
            return;
        }
        LogEntry last = logEntries.get(logEntries.size() - 1);
        logTickerText.setText("[" + last.tag + "] " + last.message);

        logText.setText(buildFilteredLogString());
        if (logExpanded) {
            logScrollView.post(() -> logScrollView.fullScroll(View.FOCUS_DOWN));
        }
    }

    private String buildFilteredLogString() {
        StringBuilder sb = new StringBuilder();
        for (LogEntry e : logEntries) {
            if (!"ALL".equals(activeLogFilter)) {
                if ("LINK".equals(activeLogFilter) && !("LINK".equals(e.tag) || "OK".equals(e.tag))) continue;
                if ("BT".equals(activeLogFilter) && !"BT".equals(e.tag)) continue;
                if ("ERR".equals(activeLogFilter) && !"ERR".equals(e.tag)) continue;
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.time).append(" [").append(e.tag).append("] ").append(e.message);
        }
        return sb.toString();
    }

    private int getColorCompat(int resId) {
        return ContextCompat.getColor(this, resId);
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private void vibrate() {
        try {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v != null) v.vibrate(VibrationEffect.createOneShot(55, VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (Exception ignored) {}
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (isLandscapeDeckOpen && landVolMirrorClicks) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (code == KeyEvent.KEYCODE_VOLUME_UP) sendMouseClickAsync(0x01);
                    else sendMouseClickAsync(0x02);
                }
                return true;
            }
            if (currentWorkspace == WS_MOUSE && isGyroSubMode) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (gyroPresentMode) {
                        if (code == KeyEvent.KEYCODE_VOLUME_UP) {
                            sendLiveSpecialKey("Next slide", (byte) 0x00, (byte) 0x4F, "RIGHT");
                        } else {
                            sendLiveSpecialKey("Prev slide", (byte) 0x00, (byte) 0x50, "LEFT");
                        }
                    } else {
                        if (code == KeyEvent.KEYCODE_VOLUME_UP) {
                            sendMouseClickAsync(0x01);
                        } else {
                            sendMouseClickAsync(0x02);
                        }
                    }
                }
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (isLandscapeDeckOpen) {
            exitLandscapeDeck();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        foreground = false;
        stopGyroSensor();
        cancelPointerInput();
    }

    private void cancelPointerInput() {
        repeatGeneration++;
        padGeneration++;
        landscapeTaps.clear();
        trackpadSurface.cancelGesture();
        splitTrackpadSurface.cancelGesture();
        if (mouseDispatcher != null) mouseDispatcher.setKeepAliveEnabled(false);
        if (mouseDispatcher != null) {
            mouseDispatcher.clearAllButtons();
            if (dragLocked) {
                dragLocked = false;
                padBtnDrag.setBackgroundResource(R.drawable.u_bg_keycap);
                padBtnDrag.setTextColor(getColorCompat(R.color.g_text_primary));
            }
        }
        if (landPadOwner != null) {
            landPadOwner.setPressed(false);
            landPadOwner = null;
            if (landKeyboardRows != null) landKeyboardRows.setAlpha(1.0f);
            updateLandscapeGyroBadge();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        foreground = true;
        syncGyroAndMousePipelineState();
        syncConnectionStatusForCurrentMode();
        // Auto-recover Bluetooth HID link if Android suspended it while app was backgrounded
        if (currentMode == MODE_BLUETOOTH && !userExplicitlyDisconnectedBt && hidManager != null) {
            if (!hidManager.isRegistered()) {
                hidManager.init();
            } else if (!hidManager.isConnected() && !hidManager.isConnecting()) {
                String lastMac = getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_LAST_BT_MAC, null);
                if (lastMac != null) {
                    loadPairedDevices();
                    for (BluetoothDevice d : pairedDevicesList) {
                        if (lastMac.equals(d.getAddress())) {
                            appendLog("BT", "Reconnecting to " + getSafeDeviceName(d));
                            hidManager.connectToDevice(d);
                            break;
                        }
                    }
                }
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopGyroSensor();
        HidKeepAliveService.stop(this);
        if (mouseDispatcher != null) mouseDispatcher.shutdown();
        inputSession++;
        liveInputExecutor.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
        if (isTyping) {
            isTyping = false;
            if (typingThread != null) typingThread.interrupt();
        }
        if (hidManager != null) hidManager.cleanup();
        if (usbManager != null) usbManager.cleanup();
        if (networkManager != null) networkManager.cleanup();
    }

    private void playKeyFeedback() {
        if (keyFeedbackEnabled) mainHandler.post(this::emitKeyFeedback);
    }

    private void emitKeyFeedback() {
        try {
            if (audioManager != null) {
                audioManager.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.9f);
            }
        } catch (Exception ignored) {}
        try {
            if (cachedVibrator != null && cachedVibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cachedVibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
                } else {
                    cachedVibrator.vibrate(VibrationEffect.createOneShot(14, 110));
                }
            }
        } catch (Exception ignored) {}
    }

    // ==================== V2.1 WORKSPACES, MANUAL KEYBOARD, TRACKPAD & GYRO ====================

    private void initWorkspacesAndSensors() {
        btnHostOs = findViewById(R.id.btn_host_os);
        workspaceScript = findViewById(R.id.workspace_script);
        workspaceKeyboard = findViewById(R.id.workspace_keyboard);
        workspaceMouse = findViewById(R.id.workspace_mouse);
        workspaceSplit = findViewById(R.id.workspace_split);
        compactTransportBar = findViewById(R.id.compact_transport_bar);

        iconTabWifi = findViewById(R.id.icon_tab_wifi);
        iconTabBt = findViewById(R.id.icon_tab_bt);
        iconTabUsb = findViewById(R.id.icon_tab_usb);

        miniTabWifi = findViewById(R.id.mini_tab_wifi);
        miniTabBt = findViewById(R.id.mini_tab_bt);
        miniTabUsb = findViewById(R.id.mini_tab_usb);
        miniIconWifi = findViewById(R.id.mini_icon_wifi);
        miniIconBt = findViewById(R.id.mini_icon_bt);
        miniIconUsb = findViewById(R.id.mini_icon_usb);
        miniTextWifi = findViewById(R.id.mini_text_wifi);
        miniTextBt = findViewById(R.id.mini_text_bt);
        miniTextUsb = findViewById(R.id.mini_text_usb);

        wsTabScript = findViewById(R.id.ws_tab_script);
        wsTabKeyboard = findViewById(R.id.ws_tab_keyboard);
        wsTabMouse = findViewById(R.id.ws_tab_mouse);
        wsTabSplit = findViewById(R.id.ws_tab_split);

        wsIconScript = findViewById(R.id.ws_icon_script);
        wsIconKeyboard = findViewById(R.id.ws_icon_keyboard);
        wsIconMouse = findViewById(R.id.ws_icon_mouse);
        wsIconSplit = findViewById(R.id.ws_icon_split);

        wsTextScript = findViewById(R.id.ws_text_script);
        wsTextKeyboard = findViewById(R.id.ws_text_keyboard);
        wsTextMouse = findViewById(R.id.ws_text_mouse);
        wsTextSplit = findViewById(R.id.ws_text_split);

        // Manual Keyboard views
        kbdSurfaceTitle = findViewById(R.id.kbd_surface_title);
        kbdModIndicator = findViewById(R.id.kbd_mod_indicator);
        kbdStreamTape = findViewById(R.id.kbd_stream_tape);
        kbdLiveInput = findViewById(R.id.kbd_live_input);
        kbdMod1 = findViewById(R.id.kbd_mod_1);
        kbdMod2 = findViewById(R.id.kbd_mod_2);
        kbdMod3 = findViewById(R.id.kbd_mod_3);
        kbdMod4 = findViewById(R.id.kbd_mod_4);
        kbdSc1 = findViewById(R.id.kbd_sc_1);
        kbdSc2 = findViewById(R.id.kbd_sc_2);
        kbdSc3 = findViewById(R.id.kbd_sc_3);
        kbdSc4 = findViewById(R.id.kbd_sc_4);
        kbdSc5 = findViewById(R.id.kbd_sc_5);
        kbdSc6 = findViewById(R.id.kbd_sc_6);
        kbdSc7 = findViewById(R.id.kbd_sc_7);
        kbdSc8 = findViewById(R.id.kbd_sc_8);

        // Mouse / Trackpad / Gyro views
        mouseTabTrackpad = findViewById(R.id.mouse_tab_trackpad);
        mouseTabGyro = findViewById(R.id.mouse_tab_gyro);
        mouseTabTrackpadIcon = findViewById(R.id.mouse_tab_trackpad_icon);
        mouseTabGyroIcon = findViewById(R.id.mouse_tab_gyro_icon);
        mouseTabTrackpadText = findViewById(R.id.mouse_tab_trackpad_text);
        mouseTabGyroText = findViewById(R.id.mouse_tab_gyro_text);
        mouseTrackpadSection = findViewById(R.id.mouse_trackpad_section);
        mouseGyroSection = findViewById(R.id.mouse_gyro_section);
        trackpadSurface = findViewById(R.id.trackpad_surface);
        splitTrackpadSurface = findViewById(R.id.split_trackpad_surface);
        padGesture1 = findViewById(R.id.pad_gesture_1);
        padGesture2 = findViewById(R.id.pad_gesture_2);
        padGesture3 = findViewById(R.id.pad_gesture_3);
        padGesture4 = findViewById(R.id.pad_gesture_4);
        padBtnDrag = findViewById(R.id.pad_btn_drag);
        padToggleNatural = findViewById(R.id.pad_toggle_natural);
        padGain10 = findViewById(R.id.pad_gain_10);
        padGain15 = findViewById(R.id.pad_gain_15);
        padGain22 = findViewById(R.id.pad_gain_22);

        gyroHorizonView = findViewById(R.id.gyro_horizon_view);
        gyroAttitudeReadout = findViewById(R.id.gyro_attitude_readout);
        gyroClutchBtn = findViewById(R.id.gyro_clutch_btn);
        gyroClutchTitle = findViewById(R.id.gyro_clutch_title);
        gyroToggleInvert = findViewById(R.id.gyro_toggle_invert);
        gyroToggleTiltScroll = findViewById(R.id.gyro_toggle_tilt_scroll);
        gyroTogglePresent = findViewById(R.id.gyro_toggle_present);
        splitLiveInput = findViewById(R.id.split_live_input);

        // Load persisted v2.1–v2.6 prefs
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        isMacHost = "mac".equals(prefs.getString(PREF_HOST_OS, "mac"));
        isNaturalScroll = prefs.getBoolean(PREF_NATURAL_SCROLL, true);
        holdGapMs = prefs.getLong(PREF_HOLD_GAP_MS, 2L);
        holdToPadMs = prefs.getInt(PREF_HOLD_PAD, 180);
        linearPointer = prefs.getBoolean(PREF_LINEAR, false);
        keyFeedbackEnabled = prefs.getBoolean(PREF_KEY_FEEDBACK, true);
        trackpadGain = prefs.getFloat(PREF_TRACKPAD_GAIN, 1.8f);
        trackpadScrollSpeed = prefs.getFloat(PREF_TRACKPAD_SCROLL_SPEED, 1.5f);
        padTapClickEnabled = prefs.getBoolean(PREF_PAD_TAP_CLICK, true);
        padTwoFingerRightEnabled = prefs.getBoolean(PREF_PAD_2F_RIGHT, true);
        padPinchZoomEnabled = prefs.getBoolean(PREF_PAD_PINCH_ZOOM, true);
        padThreeFingerEnabled = prefs.getBoolean(PREF_PAD_3F_GESTURES, true);
        momentumEnabled = prefs.getBoolean(PREF_MOMENTUM, true);
        padEdgeGlideEnabled = prefs.getBoolean(PREF_PAD_EDGE_GLIDE, true);
        padTapDragEnabled = prefs.getBoolean(PREF_PAD_TAP_DRAG, true);
        gyroInvertY = prefs.getBoolean(PREF_GYRO_INVERT_Y, false);
        gyroTiltScroll = prefs.getBoolean(PREF_GYRO_TILT_SCROLL, false);
        landVolMirrorClicks = prefs.getBoolean(PREF_LAND_VOL_CLICKS, true);
        btMouseIntervalMs = prefs.getLong(PREF_BT_MOUSE_INTERVAL_MS, 0L);
        if (!prefs.getBoolean("bt_rate_migrated_v215", false)) {
            btMouseIntervalMs = 0L;
            prefs.edit().putLong(PREF_BT_MOUSE_INTERVAL_MS, 0L).putBoolean("bt_rate_migrated_v215", true).apply();
        }

        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        cachedVibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);

        bindPointerTransport(currentMode);

        // Multi-sensor gyroscope + gravity (PUBG world-frame projection)
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
            usingRotationVectorFallback = false;
            if (gyroSensor == null) {
                gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE_UNCALIBRATED);
            }
            if (gyroSensor == null) {
                gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
                usingRotationVectorFallback = (gyroSensor != null);
            }
            if (gyroSensor == null) {
                gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
                usingRotationVectorFallback = (gyroSensor != null);
            }
            gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
            gravityFromAccelFallback = false;
            if (gravitySensor == null) {
                gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                gravityFromAccelFallback = (gravitySensor != null);
            }
        }
        if (gyroSensor == null && gravitySensor == null && gyroAttitudeReadout != null) {
            gyroAttitudeReadout.setText("No gyroscope/rotation sensor on device");
        }

        // Workspace switcher listeners
        wsTabScript.setOnClickListener(v -> setWorkspace(WS_SCRIPT));
        wsTabKeyboard.setOnClickListener(v -> setWorkspace(WS_KEYBOARD));
        wsTabMouse.setOnClickListener(v -> setWorkspace(WS_MOUSE));
        wsTabSplit.setOnClickListener(v -> setWorkspace(WS_SPLIT));

        // Compact transport bar listeners
        miniTabWifi.setOnClickListener(v -> setMode(MODE_WIFI));
        miniTabBt.setOnClickListener(v -> setMode(MODE_BLUETOOTH));
        miniTabUsb.setOnClickListener(v -> setMode(MODE_USB));

        // Host OS switcher (with per-host memory)
        btnHostOs.setOnClickListener(v -> {
            isMacHost = !isMacHost;
            saveCurrentHostOsProfile();
            applyHostOsLabels();
            syncGyroAndMousePipelineState();
            showTopToast(isMacHost ? "Keymap: macOS / MacBook" : "Keymap: Windows / Linux");
        });

        // Smoothness hold gap toggle on indicator tap
        kbdModIndicator.setOnClickListener(v -> {
            holdGapMs = holdGapMs == 2 ? 4 : holdGapMs == 4 ? 8 : holdGapMs == 8 ? 16 : holdGapMs == 16 ? 25 : 2;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putLong(PREF_HOLD_GAP_MS, holdGapMs).apply();
            if (hidManager != null) hidManager.setPressReleaseGapMs(holdGapMs);
            if (usbManager != null) usbManager.setPressReleaseGapMs(holdGapMs);
            updateModifierUi();
            showTopToast("Bluetooth hold: " + holdGapMs + " ms / USB: " + Math.max(4L, holdGapMs) + " ms");
        });

        setupLiveKeyboardWiring();
        setupTrackpadAndGyroWiring();
        initLandscapeDeck();
        applyHostOsLabels();
        updateNaturalScrollUi();
        setTrackpadGain(trackpadGain);
        syncTrackpadGestureConfig();
        updateGyroToggleUi();
        setWorkspace(WS_SCRIPT);
    }

    private void setWorkspace(int ws) {
        repeatGeneration++;
        currentWorkspace = ws;
        workspaceScript.setVisibility(ws == WS_SCRIPT ? View.VISIBLE : View.GONE);
        workspaceKeyboard.setVisibility(ws == WS_KEYBOARD ? View.VISIBLE : View.GONE);
        workspaceMouse.setVisibility(ws == WS_MOUSE ? View.VISIBLE : View.GONE);
        workspaceSplit.setVisibility(ws == WS_SPLIT ? View.VISIBLE : View.GONE);
        compactTransportBar.setVisibility(ws == WS_SCRIPT ? View.GONE : View.VISIBLE);

        LinearLayout[] tabs = {wsTabScript, wsTabKeyboard, wsTabMouse, wsTabSplit};
        ImageView[] icons = {wsIconScript, wsIconKeyboard, wsIconMouse, wsIconSplit};
        TextView[] texts = {wsTextScript, wsTextKeyboard, wsTextMouse, wsTextSplit};
        for (int i = 0; i < 4; i++) {
            boolean act = (i == ws);
            tabs[i].setBackgroundResource(act ? R.drawable.u_bg_active : 0);
            int color = getColorCompat(act ? R.color.g_text_primary : R.color.g_text_muted);
            texts[i].setTextColor(color);
            icons[i].setColorFilter(color);
        }

        syncGyroAndMousePipelineState();
    }

    private void syncGyroAndMousePipelineState() {
        // Strict mutual exclusion: Gyroscope is COMPLETELY OFF whenever using Trackpad, Split, Keys, or Script.
        // Only runs in Portrait Gyroscope tab OR in Landscape if the user explicitly toggled Gyro ON.
        boolean shouldRunGyro = (isLandscapeDeckOpen && landGyroActive)
                || (!isLandscapeDeckOpen && currentWorkspace == WS_MOUSE && isGyroSubMode);
        if (foreground && shouldRunGyro) {
            startGyroSensor();
        } else {
            stopGyroSensor();
        }

        if (mouseDispatcher != null) {
            long effectiveBtMs = (btMouseIntervalMs == 0L) ? (isMacHost ? 12L : 8L) : btMouseIntervalMs;
            mouseDispatcher.setTargetIntervalMs(currentMode == MODE_WIFI ? 8L : effectiveBtMs);
            boolean btActivePointerSurface = foreground && (currentMode == MODE_BLUETOOTH)
                    && hidManager != null && hidManager.isConnected()
                    && (currentWorkspace == WS_MOUSE || currentWorkspace == WS_SPLIT || isLandscapeDeckOpen);
            mouseDispatcher.setKeepAliveEnabled(btActivePointerSurface);
        }
    }

    private void autoLoadHostOsProfile(String hostId, String hostName) {
        if (hostId == null || hostId.isEmpty()) return;
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String saved = prefs.getString(PREF_HOST_OS_PREFIX + hostId, null);
        if (saved != null) {
            isMacHost = "mac".equals(saved);
        } else if (hostName != null) {
            String lower = hostName.toLowerCase(Locale.US);
            if (lower.contains("mac") || lower.contains("ipad") || lower.contains("apple")) {
                isMacHost = true;
            } else if (lower.contains("win") || lower.contains("thinkpad") || lower.contains("dell") || lower.contains("hp") || lower.contains("linux")) {
                isMacHost = false;
            }
        }
        applyHostOsLabels();
        syncGyroAndMousePipelineState();
    }

    private void saveCurrentHostOsProfile() {
        SharedPreferences.Editor ed = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
        String val = isMacHost ? "mac" : "win";
        ed.putString(PREF_HOST_OS, val);
        if (currentMode == MODE_BLUETOOTH && hidManager != null && hidManager.getConnectedDevice() != null) {
            ed.putString(PREF_HOST_OS_PREFIX + hidManager.getConnectedDevice().getAddress(), val);
        } else if (currentMode == MODE_WIFI && networkManager != null && networkManager.isConnected()) {
            ed.putString(PREF_HOST_OS_PREFIX + networkManager.getConnectedHost(), val);
        }
        ed.apply();
    }

    private void applyHostOsLabels() {
        if (btnHostOs == null) return;
        btnHostOs.setText(isMacHost ? "macOS" : "Win/Lin");
        kbdSurfaceTitle.setText(isMacHost ? "MacBook live keyboard" : "Windows / Linux keyboard");

        if (isMacHost) {
            kbdMod1.setText("⌘ Cmd");
            kbdMod2.setText("⌥ Opt");
            kbdMod3.setText("⌃ Ctrl");
            kbdMod4.setText("⇧ Shift");
            kbdSc1.setText("⌘Space");
            kbdSc2.setText("⌘C");
            kbdSc3.setText("⌘V");
            kbdSc4.setText("⌘Z");
            kbdSc5.setText("⌘Tab");
            kbdSc6.setText("⌘W");
            kbdSc7.setText("⌘⇧4");
            kbdSc8.setText("⌃⌘Q");
            padGesture1.setText("Mission Ctrl");
            padGesture2.setText("Desk ←");
            padGesture3.setText("Desk →");
            padGesture4.setText("Spotlight");
        } else {
            kbdMod1.setText("Ctrl");
            kbdMod2.setText("Alt");
            kbdMod3.setText("Shift");
            kbdMod4.setText("Win");
            kbdSc1.setText("Ctrl+C");
            kbdSc2.setText("Ctrl+V");
            kbdSc3.setText("Ctrl+Z");
            kbdSc4.setText("Alt+Tab");
            kbdSc5.setText("Win+D");
            kbdSc6.setText("TaskView");
            kbdSc7.setText("PrtSc");
            kbdSc8.setText("Win+L");
            padGesture1.setText("Task View");
            padGesture2.setText("Desk ←");
            padGesture3.setText("Desk →");
            padGesture4.setText("Start");
        }
        updateModifierUi();
    }

    private byte computeLatchedModifierByte() {
        byte mod = 0x00;
        if (isMacHost) {
            if (latchedMods[0]) mod |= 0x08; // Cmd (Left GUI)
            if (latchedMods[1]) mod |= 0x04; // Opt (Left Alt)
            if (latchedMods[2]) mod |= 0x01; // Ctrl
            if (latchedMods[3]) mod |= 0x02; // Shift
        } else {
            if (latchedMods[0]) mod |= 0x01; // Ctrl
            if (latchedMods[1]) mod |= 0x04; // Alt
            if (latchedMods[2]) mod |= 0x02; // Shift
            if (latchedMods[3]) mod |= 0x08; // Win
        }
        return mod;
    }

    private void clearLatchedModifiers() {
        boolean any = false;
        for (int i = 0; i < 4; i++) {
            if (latchedMods[i]) {
                latchedMods[i] = false;
                any = true;
            }
        }
        if (any) {
            mainHandler.post(this::updateModifierUi);
        }
    }

    private void updateModifierUi() {
        TextView[] modViews = {kbdMod1, kbdMod2, kbdMod3, kbdMod4};
        StringBuilder activeNames = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            boolean on = latchedMods[i];
            modViews[i].setBackgroundResource(on ? R.drawable.u_bg_keycap_latched : R.drawable.u_bg_keycap);
            modViews[i].setTextColor(getColorCompat(on ? R.color.g_accent_ink : R.color.g_text_primary));
            if (on) {
                if (activeNames.length() > 0) activeNames.append("+");
                activeNames.append(modViews[i].getText());
            }
        }
        if (activeNames.length() > 0) {
            kbdModIndicator.setText(activeNames + " latched");
        } else {
            kbdModIndicator.setText(currentMode == MODE_WIFI ? "Wi-Fi" : (currentMode == MODE_USB ? Math.max(4L, holdGapMs) : holdGapMs) + "ms hold");
        }
    }

    private void attachLiveInputField(EditText editText) {
        editText.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (suppressLiveWatcher || s.length() == 0) return;
                String typed = s.toString();
                suppressLiveWatcher = true;
                s.clear();
                suppressLiveWatcher = false;

                final byte mod = computeLatchedModifierByte();
                clearLatchedModifiers();
                playKeyFeedback();

                liveStreamBuffer.append(typed);
                if (liveStreamBuffer.length() > 48) {
                    liveStreamBuffer.delete(0, liveStreamBuffer.length() - 48);
                }
                if (kbdStreamTape != null) kbdStreamTape.setText(liveStreamBuffer.toString());

                final long session = inputSession;
                final int transport = currentMode;
                liveInputExecutor.execute(() -> {
                    for (int i = 0; i < typed.length() && inputSession == session; i++) {
                        sendLiveCharBlocking(transport, typed.charAt(i), mod);
                    }
                });
            }
        });

        editText.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DEL) {
                    sendLiveSpecialKey("Bksp", computeLatchedModifierByte(), (byte) 0x2A, "BKSP");
                    clearLatchedModifiers();
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_ENTER) {
                    sendLiveSpecialKey("Return", computeLatchedModifierByte(), (byte) 0x28, "ENTER");
                    clearLatchedModifiers();
                    return true;
                }
            }
            return false;
        });
    }

    private void setupHoldRepeatKey(View view, Runnable action) {
        final long[] generation = new long[1];
        view.setOnClickListener(v -> action.run());
        final Runnable repeater = new Runnable() {
            @Override
            public void run() {
                if (generation[0] != repeatGeneration || !foreground || !view.isShown() || !view.isPressed()) return;
                action.run();
                mainHandler.postDelayed(this, 34); // ~30 Hz smooth key repeat
            }
        };
        view.setOnTouchListener((v, event) -> {
            int act = event.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                v.setPressed(true);
                generation[0] = repeatGeneration;
                mainHandler.removeCallbacks(repeater);
                action.run();
                mainHandler.postDelayed(repeater, 320);
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                v.setPressed(false);
                mainHandler.removeCallbacks(repeater);
                return true;
            }
            return false;
        });
    }

    private void setupLiveKeyboardWiring() {
        attachLiveInputField(kbdLiveInput);
        attachLiveInputField(splitLiveInput);

        TextView[] modViews = {kbdMod1, kbdMod2, kbdMod3, kbdMod4};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            modViews[i].setOnClickListener(v -> {
                latchedMods[idx] = !latchedMods[idx];
                updateModifierUi();
            });
        }

        // OS-Aware Shortcuts
        kbdSc1.setOnClickListener(v -> {
            if (isMacHost) sendLiveSpecialKey("⌘Space", (byte) 0x08, (byte) 0x2C, "CMD_SPACE");
            else sendLiveSpecialKey("Ctrl+C", (byte) 0x01, (byte) 0x06, "CTRL_C");
        });
        kbdSc2.setOnClickListener(v -> {
            if (isMacHost) sendLiveSpecialKey("⌘C", (byte) 0x08, (byte) 0x06, "CMD_C");
            else sendLiveSpecialKey("Ctrl+V", (byte) 0x01, (byte) 0x19, "CTRL_V");
        });
        kbdSc3.setOnClickListener(v -> {
            if (isMacHost) sendLiveSpecialKey("⌘V", (byte) 0x08, (byte) 0x19, "CMD_V");
            else sendLiveSpecialKey("Ctrl+Z", (byte) 0x01, (byte) 0x1D, "CTRL_Z");
        });
        kbdSc4.setOnClickListener(v -> {
            if (isMacHost) sendLiveSpecialKey("⌘Z", (byte) 0x08, (byte) 0x1D, "CMD_Z");
            else sendLiveSpecialKey("Alt+Tab", (byte) 0x04, (byte) 0x2B, "ALT_TAB");
        });
        kbdSc5.setOnClickListener(v -> {
            if (isMacHost) sendLiveSpecialKey("⌘Tab", (byte) 0x08, (byte) 0x2B, "CMD_TAB");
            else sendLiveSpecialKey("Win+D", (byte) 0x08, (byte) 0x07, "WIN_D");
        });
        kbdSc6.setOnClickListener(v -> {
            if (isMacHost) sendLiveSpecialKey("⌘W", (byte) 0x08, (byte) 0x1A, "CMD_W");
            else sendLiveSpecialKey("TaskView", (byte) 0x08, (byte) 0x2B, "TASK_VIEW");
        });
        kbdSc7.setOnClickListener(v -> {
            if (isMacHost) sendLiveSpecialKey("⌘⇧4", (byte) 0x0A, (byte) 0x21, "CMD_SHOT");
            else sendLiveSpecialKey("PrtSc", (byte) 0x00, (byte) 0x46, "ESC");
        });
        kbdSc8.setOnClickListener(v -> {
            if (isMacHost) sendLiveSpecialKey("⌃⌘Q", (byte) 0x09, (byte) 0x14, "CMD_LOCK");
            else sendLiveSpecialKey("Win+L", (byte) 0x08, (byte) 0x0F, "WIN_L");
        });

        // Media & Brightness (Consumer HID ID:3 + WiFi)
        findViewById(R.id.kbd_media_prev).setOnClickListener(v -> sendConsumerAction("Prev", 0x00B6, "MEDIA_PREV"));
        findViewById(R.id.kbd_media_play).setOnClickListener(v -> sendConsumerAction("Play/Pause", 0x00CD, "MEDIA_PLAY"));
        findViewById(R.id.kbd_media_next).setOnClickListener(v -> sendConsumerAction("Next", 0x00B5, "MEDIA_NEXT"));
        findViewById(R.id.kbd_bright_down).setOnClickListener(v -> sendConsumerAction("Bright -", 0x0070, "BRIGHT_DOWN"));
        findViewById(R.id.kbd_bright_up).setOnClickListener(v -> sendConsumerAction("Bright +", 0x006F, "BRIGHT_UP"));
        findViewById(R.id.kbd_vol_mute).setOnClickListener(v -> sendConsumerAction("Mute", 0x00E2, "VOL_MUTE"));
        findViewById(R.id.kbd_vol_down).setOnClickListener(v -> sendConsumerAction("Vol -", 0x00EA, "VOL_DOWN"));
        findViewById(R.id.kbd_vol_up).setOnClickListener(v -> sendConsumerAction("Vol +", 0x00E9, "VOL_UP"));

        // Navigation + 30 Hz Hold-to-Repeat Arrows & Backspace
        findViewById(R.id.kbd_key_esc).setOnClickListener(v -> sendLiveSpecialKey("Esc", (byte) 0x00, (byte) 0x29, "ESC"));
        findViewById(R.id.kbd_key_tab).setOnClickListener(v -> sendLiveSpecialKey("Tab", (byte) 0x00, (byte) 0x2B, "TAB"));
        findViewById(R.id.kbd_key_home).setOnClickListener(v -> sendLiveSpecialKey("Home", (byte) 0x00, (byte) 0x4A, "HOME"));
        findViewById(R.id.kbd_key_del).setOnClickListener(v -> sendLiveSpecialKey("Del", (byte) 0x00, (byte) 0x4C, "DEL"));
        findViewById(R.id.kbd_key_enter).setOnClickListener(v -> sendLiveSpecialKey("Return", (byte) 0x00, (byte) 0x28, "ENTER"));

        setupHoldRepeatKey(findViewById(R.id.kbd_key_bksp), () -> sendLiveSpecialKey("Bksp", (byte) 0x00, (byte) 0x2A, "BKSP"));
        setupHoldRepeatKey(findViewById(R.id.kbd_arrow_up), () -> sendLiveSpecialKey("Up", (byte) 0x00, (byte) 0x52, "UP"));
        setupHoldRepeatKey(findViewById(R.id.kbd_arrow_down), () -> sendLiveSpecialKey("Down", (byte) 0x00, (byte) 0x51, "DOWN"));
        setupHoldRepeatKey(findViewById(R.id.kbd_arrow_left), () -> sendLiveSpecialKey("Left", (byte) 0x00, (byte) 0x50, "LEFT"));
        setupHoldRepeatKey(findViewById(R.id.kbd_arrow_right), () -> sendLiveSpecialKey("Right", (byte) 0x00, (byte) 0x4F, "RIGHT"));

        // Split-Deck core keys
        findViewById(R.id.split_key_esc).setOnClickListener(v -> sendLiveSpecialKey("Esc", (byte) 0x00, (byte) 0x29, "ESC"));
        findViewById(R.id.split_key_tab).setOnClickListener(v -> sendLiveSpecialKey("Tab", (byte) 0x00, (byte) 0x2B, "TAB"));
        findViewById(R.id.split_key_enter).setOnClickListener(v -> sendLiveSpecialKey("Return", (byte) 0x00, (byte) 0x28, "ENTER"));
        setupHoldRepeatKey(findViewById(R.id.split_key_bksp), () -> sendLiveSpecialKey("Bksp", (byte) 0x00, (byte) 0x2A, "BKSP"));
        setupHoldRepeatKey(findViewById(R.id.split_arrow_left), () -> sendLiveSpecialKey("Left", (byte) 0x00, (byte) 0x50, "LEFT"));
        setupHoldRepeatKey(findViewById(R.id.split_arrow_up), () -> sendLiveSpecialKey("Up", (byte) 0x00, (byte) 0x52, "UP"));
        setupHoldRepeatKey(findViewById(R.id.split_arrow_down), () -> sendLiveSpecialKey("Down", (byte) 0x00, (byte) 0x51, "DOWN"));
        setupHoldRepeatKey(findViewById(R.id.split_arrow_right), () -> sendLiveSpecialKey("Right", (byte) 0x00, (byte) 0x4F, "RIGHT"));
    }

    private void setupTrackpadAndGyroWiring() {
        mouseTabTrackpad.setOnClickListener(v -> setMouseSubMode(false));
        mouseTabGyro.setOnClickListener(v -> setMouseSubMode(true));

        TrackpadSurfaceView.TrackpadListener padListener = new TrackpadSurfaceView.TrackpadListener() {
            @Override
            public void onCursorMove(int dx, int dy) {
                sendMouseMoveAsync(dragLocked ? 0x01 : 0x00, dx, dy, 0, 0);
            }

            @Override
            public void onLeftTapClick() {
                sendMouseClickAsync(0x01);
            }

            @Override
            public void onRightTapClick() {
                sendMouseClickAsync(0x02);
            }

            @Override
            public void onMiddleTapClick() {
                sendMouseClickAsync(0x04);
            }

            @Override
            public void onFourFingerTap() {
                // Windows Action Center (Win+A) / macOS Spotlight (Cmd+Space)
                if (isMacHost) sendLiveSpecialKey("Spotlight", (byte) 0x08, (byte) 0x2C, "CMD_SPACE");
                else sendLiveSpecialKey("Action Center", (byte) 0x08, (byte) 0x04, "WIN_A");
            }

            @Override
            public void onTapDragStateChanged(boolean dragging) {
                playKeyFeedback();
                mouseDispatcher.setHeld(MouseDispatcher.TAP_DRAG, dragging);
            }

            @Override
            public void onScroll(int wheelH, int wheelV) {
                sendMouseMoveAsync(dragLocked ? 0x01 : 0x00, 0, 0, wheelV, wheelH);
            }

            @Override
            public void onPinchZoom(boolean zoomIn) {
                if (isMacHost) {
                    sendLiveSpecialKey(zoomIn ? "⌘+" : "⌘-", (byte) 0x08, (byte) (zoomIn ? 0x2E : 0x2D),
                            zoomIn ? "CMD_PLUS" : "CMD_MINUS");
                } else {
                    sendLiveSpecialKey(zoomIn ? "Ctrl+" : "Ctrl-", (byte) 0x01, (byte) (zoomIn ? 0x2E : 0x2D),
                            zoomIn ? "CTRL_PLUS" : "CTRL_MINUS");
                }
            }

            @Override
            public void onThreeFingerSwipe(int dir) {
                if (dir == TrackpadSurfaceView.SWIPE_UP) {
                    if (isMacHost) sendLiveSpecialKey("Mission Ctrl", (byte) 0x01, (byte) 0x52, "MISSION_CTRL");
                    else sendLiveSpecialKey("Task View", (byte) 0x08, (byte) 0x2B, "TASK_VIEW");
                } else if (dir == TrackpadSurfaceView.SWIPE_DOWN) {
                    if (isMacHost) sendLiveSpecialKey("App Expose", (byte) 0x01, (byte) 0x51, "APP_EXPOSE");
                    else sendLiveSpecialKey("Show Desktop", (byte) 0x08, (byte) 0x07, "WIN_D");
                } else if (dir == TrackpadSurfaceView.SWIPE_LEFT) {
                    if (isMacHost) sendLiveSpecialKey("Space ←", (byte) 0x01, (byte) 0x50, "DESK_LEFT");
                    else sendLiveSpecialKey("Prev App", (byte) 0x06, (byte) 0x2B, "ALT_SHIFT_TAB");
                } else if (dir == TrackpadSurfaceView.SWIPE_RIGHT) {
                    if (isMacHost) sendLiveSpecialKey("Space →", (byte) 0x01, (byte) 0x4F, "DESK_RIGHT");
                    else sendLiveSpecialKey("Next App", (byte) 0x04, (byte) 0x2B, "ALT_TAB");
                }
            }

            @Override
            public void onFourFingerSwipe(int dir) {
                if (dir == TrackpadSurfaceView.SWIPE_UP) {
                    if (isMacHost) sendLiveSpecialKey("Mission Ctrl", (byte) 0x01, (byte) 0x52, "MISSION_CTRL");
                    else sendLiveSpecialKey("Task View", (byte) 0x08, (byte) 0x2B, "TASK_VIEW");
                } else if (dir == TrackpadSurfaceView.SWIPE_DOWN) {
                    if (isMacHost) sendLiveSpecialKey("App Expose", (byte) 0x01, (byte) 0x51, "APP_EXPOSE");
                    else sendLiveSpecialKey("Show Desktop", (byte) 0x08, (byte) 0x07, "WIN_D");
                } else if (dir == TrackpadSurfaceView.SWIPE_LEFT) {
                    if (isMacHost) sendLiveSpecialKey("Desk ←", (byte) 0x01, (byte) 0x50, "DESK_LEFT");
                    else sendLiveSpecialKey("Desk ←", (byte) 0x09, (byte) 0x50, "DESK_LEFT");
                } else if (dir == TrackpadSurfaceView.SWIPE_RIGHT) {
                    if (isMacHost) sendLiveSpecialKey("Desk →", (byte) 0x01, (byte) 0x4F, "DESK_RIGHT");
                    else sendLiveSpecialKey("Desk →", (byte) 0x09, (byte) 0x4F, "DESK_RIGHT");
                }
            }
        };

        trackpadSurface.setTrackpadListener(padListener);
        splitTrackpadSurface.setTrackpadListener(padListener);

        // OS Gesture Strip
        padGesture1.setOnClickListener(v -> {
            if (isMacHost) sendLiveSpecialKey("Mission Ctrl", (byte) 0x01, (byte) 0x52, "MISSION_CTRL");
            else sendLiveSpecialKey("Task View", (byte) 0x08, (byte) 0x2B, "TASK_VIEW");
        });
        padGesture2.setOnClickListener(v -> {
            if (isMacHost) sendLiveSpecialKey("Desk ←", (byte) 0x01, (byte) 0x50, "DESK_LEFT");
            else sendLiveSpecialKey("Desk ←", (byte) 0x09, (byte) 0x50, "DESK_LEFT");
        });
        padGesture3.setOnClickListener(v -> {
            if (isMacHost) sendLiveSpecialKey("Desk →", (byte) 0x01, (byte) 0x4F, "DESK_RIGHT");
            else sendLiveSpecialKey("Desk →", (byte) 0x09, (byte) 0x4F, "DESK_RIGHT");
        });
        padGesture4.setOnClickListener(v -> {
            if (isMacHost) sendLiveSpecialKey("Spotlight", (byte) 0x08, (byte) 0x2C, "CMD_SPACE");
            else sendLiveSpecialKey("Start", (byte) 0x08, (byte) 0x00, "GUI");
        });

        // Vertical scroll strip buttons
        setupHoldRepeatKey(findViewById(R.id.pad_scroll_up), () -> sendMouseMoveAsync(0, 0, 0, isNaturalScroll ? -2 : 2, 0));
        setupHoldRepeatKey(findViewById(R.id.pad_scroll_down), () -> sendMouseMoveAsync(0, 0, 0, isNaturalScroll ? 2 : -2, 0));

        // Mouse click buttons — instant ACTION_DOWN / ACTION_UP press-and-hold (true drag & zero click latency)
        attachInstantMouseButton(findViewById(R.id.pad_btn_left), 0x01);
        attachInstantMouseButton(findViewById(R.id.pad_btn_mid), 0x04);
        attachInstantMouseButton(findViewById(R.id.pad_btn_right), 0x02);
        attachInstantMouseButton(findViewById(R.id.split_btn_left), 0x01);
        attachInstantMouseButton(findViewById(R.id.split_btn_right), 0x02);

        padBtnDrag.setOnClickListener(v -> {
            dragLocked = !dragLocked;
            padBtnDrag.setBackgroundResource(dragLocked ? R.drawable.u_bg_keycap_latched : R.drawable.u_bg_keycap);
            padBtnDrag.setTextColor(getColorCompat(dragLocked ? R.color.g_accent_ink : R.color.g_text_primary));
            mouseDispatcher.setHeld(MouseDispatcher.LOCK, dragLocked);
            showTopToast(dragLocked ? "Drag lock ON" : "Drag lock OFF");
        });

        padToggleNatural.setOnClickListener(v -> {
            isNaturalScroll = !isNaturalScroll;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_NATURAL_SCROLL, isNaturalScroll).apply();
            updateNaturalScrollUi();
        });

        padGain10.setOnClickListener(v -> { playKeyFeedback(); setTrackpadGain(1.2f); });
        padGain15.setOnClickListener(v -> { playKeyFeedback(); setTrackpadGain(1.8f); });
        padGain22.setOnClickListener(v -> { playKeyFeedback(); setTrackpadGain(2.8f); });
        findViewById(R.id.pad_btn_settings).setOnClickListener(v -> showMouseSettingsDialog());
        findViewById(R.id.gyro_btn_settings).setOnClickListener(v -> showMouseSettingsDialog());

        gyroClutchTitle.setText("Hold here or on the horizon to steer");
        // Gyroscope controls
        findViewById(R.id.gyro_btn_recenter).setOnClickListener(v -> {
            tiltCalibrated = false;
            gyroYawDeg = 0f;
            gyroPitchDeg = 0f;
            gyroFracDx = 0f;
            gyroFracDy = 0f;
            gyroScrollAccum = 0f;
            gyroFilterX.reset();
            gyroFilterY.reset();
            gyroHorizonView.updateAttitude(0f, 0f, gyroClutchHeld);
            gyroAttitudeReadout.setText("Yaw 0° · Pitch 0° · PUBG-3D");
            showTopToast("Gyro recentered");
        });

        View.OnTouchListener steer = (v, event) -> {
            int act = event.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                if (clutchOwner != null) return true;
                if (!sensorsRunning || currentMode == MODE_USB) {
                    showTopToast(currentMode == MODE_USB ? "Use Bluetooth or Wi-Fi for pointer input" : "Motion sensor unavailable");
                    return true;
                }
                clutchOwner = v;
                v.getParent().requestDisallowInterceptTouchEvent(true);
                gyroClutchHeld = true;
                tiltCalibrated = false;
                hasPrevRotAngles = false;
                lastGyroNs = 0;
                gyroFracDx = 0f;
                gyroFracDy = 0f;
                gyroScrollAccum = 0f;
                gyroFilterX.reset();
                gyroFilterY.reset();
                gyroClutchBtn.setBackgroundResource(R.drawable.u_bg_keycap_latched);
                gyroClutchTitle.setText("Steering active — tilt phone");
                gyroClutchTitle.setTextColor(getColorCompat(R.color.g_accent_ink));
                gyroHorizonView.updateAttitude(gyroYawDeg, gyroPitchDeg, true);
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                if (clutchOwner == v) releaseClutch();
            }
            return true;
        };
        gyroClutchBtn.setOnTouchListener(steer);
        gyroHorizonView.setOnTouchListener(steer);

        gyroToggleInvert.setOnClickListener(v -> {
            gyroInvertY = !gyroInvertY;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_GYRO_INVERT_Y, gyroInvertY).apply();
            updateGyroToggleUi();
        });

        gyroToggleTiltScroll.setOnClickListener(v -> {
            gyroTiltScroll = !gyroTiltScroll;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_GYRO_TILT_SCROLL, gyroTiltScroll).apply();
            updateGyroToggleUi();
            showTopToast(gyroTiltScroll ? "Tilt scroll ON" : "Tilt scroll OFF");
        });

        gyroTogglePresent.setOnClickListener(v -> {
            gyroPresentMode = !gyroPresentMode;
            gyroTogglePresent.setText(gyroPresentMode ? "Slides: On" : "Slides: Off");
            gyroTogglePresent.setBackgroundResource(gyroPresentMode ? R.drawable.u_bg_keycap_latched : R.drawable.u_bg_keycap);
            gyroTogglePresent.setTextColor(getColorCompat(gyroPresentMode ? R.color.g_accent_ink : R.color.g_text_primary));
            showTopToast(gyroPresentMode ? "Volume keys: Next/Prev slide" : "Volume keys: Left/Right click");
        });

        attachInstantMouseButton(findViewById(R.id.gyro_btn_left), 0x01);
        attachInstantMouseButton(findViewById(R.id.gyro_btn_mid), 0x04);
        attachInstantMouseButton(findViewById(R.id.gyro_btn_right), 0x02);
    }

    private void updateGyroToggleUi() {
        if (gyroToggleInvert != null) {
            gyroToggleInvert.setText(gyroInvertY ? "Invert Y: On" : "Invert Y: Off");
            gyroToggleInvert.setBackgroundResource(gyroInvertY ? R.drawable.u_bg_keycap_latched : R.drawable.u_bg_keycap);
            gyroToggleInvert.setTextColor(getColorCompat(gyroInvertY ? R.color.g_accent_ink : R.color.g_text_primary));
        }
        if (gyroToggleTiltScroll != null) {
            gyroToggleTiltScroll.setBackgroundResource(gyroTiltScroll ? R.drawable.u_bg_keycap_latched : R.drawable.u_bg_keycap);
            gyroToggleTiltScroll.setTextColor(getColorCompat(gyroTiltScroll ? R.color.g_accent_ink : R.color.g_text_primary));
        }
    }

    private void attachInstantMouseButton(View view, int btMask) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            int act = event.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                v.setPressed(true);
                playKeyFeedback();
                mouseDispatcher.setButtonBit(btMask, true);
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                v.setPressed(false);
                mouseDispatcher.setButtonBit(btMask, false);
                return true;
            }
            return false;
        });
    }

    private void setMouseSubMode(boolean gyro) {
        repeatGeneration++;
        isGyroSubMode = gyro;
        mouseTrackpadSection.setVisibility(gyro ? View.GONE : View.VISIBLE);
        mouseGyroSection.setVisibility(gyro ? View.VISIBLE : View.GONE);

        mouseTabTrackpad.setBackgroundResource(gyro ? 0 : R.drawable.u_bg_active);
        int tpColor = getColorCompat(gyro ? R.color.g_text_muted : R.color.g_text_primary);
        mouseTabTrackpadText.setTextColor(tpColor);
        if (mouseTabTrackpadIcon != null) mouseTabTrackpadIcon.setColorFilter(tpColor);

        mouseTabGyro.setBackgroundResource(gyro ? R.drawable.u_bg_active : 0);
        int gyColor = getColorCompat(gyro ? R.color.g_text_primary : R.color.g_text_muted);
        mouseTabGyroText.setTextColor(gyColor);
        if (mouseTabGyroIcon != null) mouseTabGyroIcon.setColorFilter(gyColor);

        syncGyroAndMousePipelineState();
    }

    private void updateNaturalScrollUi() {
        trackpadSurface.setNaturalScroll(isNaturalScroll);
        splitTrackpadSurface.setNaturalScroll(isNaturalScroll);
        padToggleNatural.setText(isNaturalScroll ? "Natural: ON" : "Natural: OFF");
        padToggleNatural.setBackgroundResource(isNaturalScroll ? R.drawable.u_bg_keycap_latched : R.drawable.u_bg_keycap);
        padToggleNatural.setTextColor(getColorCompat(isNaturalScroll ? R.color.g_accent_ink : R.color.g_text_primary));
    }

    private void syncTrackpadGestureConfig() {
        TrackpadSurfaceView[] pads = {trackpadSurface, splitTrackpadSurface};
        for (TrackpadSurfaceView p : pads) {
            if (p == null) continue;
            p.setLinear(linearPointer);
            p.setPointerGain(trackpadGain);
            p.setScrollSpeed(trackpadScrollSpeed);
            p.setNaturalScroll(isNaturalScroll);
            p.setTapToClickEnabled(padTapClickEnabled);
            p.setTapToDragEnabled(padTapDragEnabled);
            p.setEdgeGlideEnabled(padEdgeGlideEnabled);
            p.setMomentumEnabled(momentumEnabled);
            p.setTwoFingerRightClickEnabled(padTwoFingerRightEnabled);
            p.setPinchZoomEnabled(padPinchZoomEnabled);
            p.setThreeFingerGesturesEnabled(padThreeFingerEnabled);
        }
    }

    private LinearLayout createThemedSettingsSheet(String title, BottomSheetDialog dialog) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.u_bg_sheet);
        root.setPadding(dp(16), dp(10), dp(16), dp(16));

        View handle = new View(this);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(36), dp(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = dp(12);
        handle.setLayoutParams(hlp);
        android.graphics.drawable.GradientDrawable handleBg = new android.graphics.drawable.GradientDrawable();
        handleBg.setColor(getColorCompat(R.color.g_hairline_active));
        handleBg.setCornerRadius(dp(2));
        handle.setBackground(handleBg);
        root.addView(handle);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrLp.bottomMargin = dp(12);
        header.setLayoutParams(hdrLp);

        TextView titleTv = new TextView(this);
        titleTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        titleTv.setText(title);
        titleTv.setTextColor(getColorCompat(R.color.g_text_primary));
        titleTv.setTextSize(15f);
        titleTv.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        header.addView(titleTv);

        TextView doneBtn = new TextView(this);
        doneBtn.setText("Done");
        doneBtn.setTextColor(getColorCompat(R.color.g_btn_primary_text));
        doneBtn.setTextSize(12f);
        doneBtn.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        doneBtn.setPadding(dp(14), dp(6), dp(14), dp(6));
        doneBtn.setBackgroundResource(R.drawable.u_btn_primary_sm);
        doneBtn.setClickable(true);
        doneBtn.setFocusable(true);
        doneBtn.setOnClickListener(v -> dialog.dismiss());
        header.addView(doneBtn);
        root.addView(header);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(root);
        return body;
    }

    private void addSheetSectionLabel(LinearLayout parent, String label, int topMarginDp) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(getColorCompat(R.color.g_text_muted));
        tv.setTextSize(10.5f);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMarginDp);
        lp.bottomMargin = dp(4);
        tv.setLayoutParams(lp);
        parent.addView(tv);
    }

    private void styleSheetSeekBar(SeekBar sb) {
        android.content.res.ColorStateList accent = android.content.res.ColorStateList.valueOf(getColorCompat(R.color.g_accent));
        sb.setThumbTintList(accent);
        sb.setProgressTintList(accent);
        sb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(getColorCompat(R.color.g_hairline_strong)));
    }

    private LinearLayout buildSheetRow(String label, String badgeText, boolean active, java.util.function.Consumer<TextView> onTap) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(10), dp(10));
        row.setBackgroundResource(R.drawable.u_bg_raised_btn);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        row.setLayoutParams(lp);
        row.setClickable(true);
        row.setFocusable(true);

        TextView lbl = new TextView(this);
        lbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        lbl.setText(label);
        lbl.setTextColor(getColorCompat(R.color.g_text_primary));
        lbl.setTextSize(12.5f);
        row.addView(lbl);

        TextView badge = new TextView(this);
        applySheetBadgeStyle(badge, badgeText, active);
        row.addView(badge);

        row.setOnClickListener(v -> {
            playKeyFeedback();
            onTap.accept(badge);
        });
        return row;
    }

    private void applySheetBadgeStyle(TextView badge, String text, boolean active) {
        badge.setText(text);
        badge.setTextSize(11f);
        badge.setTypeface(android.graphics.Typeface.MONOSPACE);
        badge.setPadding(dp(9), dp(4), dp(9), dp(4));
        badge.setBackgroundResource(active ? R.drawable.u_bg_keycap_latched : R.drawable.u_bg_raised_sm);
        badge.setTextColor(getColorCompat(active ? R.color.g_accent_ink : R.color.g_text_muted));
    }

    private void showMouseSettingsDialog() {
        BottomSheetDialog dialog = new BottomSheetDialog(this, R.style.Theme_HIDKeyboard_BottomSheet);
        LinearLayout container = createThemedSettingsSheet("Mouse & Multi-Gesture Settings", dialog);

        addSheetSectionLabel(container, "POINTER & SCROLL", 0);

        LinearLayout sliderCard = new LinearLayout(this);
        sliderCard.setOrientation(LinearLayout.VERTICAL);
        sliderCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        sliderCard.setBackgroundResource(R.drawable.u_bg_raised);
        container.addView(sliderCard);

        TextView gainLbl = new TextView(this);
        gainLbl.setText(String.format(Locale.US, "Pointer speed · %.1fx", trackpadGain));
        gainLbl.setTextColor(getColorCompat(R.color.g_text_primary));
        gainLbl.setTextSize(12.5f);
        gainLbl.setTypeface(android.graphics.Typeface.MONOSPACE);
        sliderCard.addView(gainLbl);

        SeekBar gainBar = new SeekBar(this);
        gainBar.setMax(45);
        gainBar.setProgress(Math.round((trackpadGain - 0.5f) * 10f));
        styleSheetSeekBar(gainBar);
        gainBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                setTrackpadGain(0.5f + progress * 0.1f);
                gainLbl.setText(String.format(Locale.US, "Pointer speed · %.1fx", trackpadGain));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        sliderCard.addView(gainBar);

        TextView scrollLbl = new TextView(this);
        scrollLbl.setPadding(0, dp(8), 0, 0);
        scrollLbl.setText(String.format(Locale.US, "2-Finger scroll speed · %.1fx", trackpadScrollSpeed));
        scrollLbl.setTextColor(getColorCompat(R.color.g_text_primary));
        scrollLbl.setTextSize(12.5f);
        scrollLbl.setTypeface(android.graphics.Typeface.MONOSPACE);
        sliderCard.addView(scrollLbl);

        SeekBar scrollBar = new SeekBar(this);
        scrollBar.setMax(35);
        scrollBar.setProgress(Math.round((trackpadScrollSpeed - 0.5f) * 10f));
        styleSheetSeekBar(scrollBar);
        scrollBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                trackpadScrollSpeed = 0.5f + progress * 0.1f;
                syncTrackpadGestureConfig();
                scrollLbl.setText(String.format(Locale.US, "2-Finger scroll speed · %.1fx", trackpadScrollSpeed));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putFloat(PREF_TRACKPAD_SCROLL_SPEED, trackpadScrollSpeed).apply();
            }
        });
        sliderCard.addView(scrollBar);

        container.addView(pointerModeRow());
        container.addView(buildSheetRow("Natural scrolling", isNaturalScroll ? "ON" : "OFF", isNaturalScroll, badge -> {
            isNaturalScroll = !isNaturalScroll;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_NATURAL_SCROLL, isNaturalScroll).apply();
            updateNaturalScrollUi();
            syncTrackpadGestureConfig();
            applySheetBadgeStyle(badge, isNaturalScroll ? "ON" : "OFF", isNaturalScroll);
        }));
        container.addView(buildSheetRow("Scroll momentum", momentumEnabled ? "ON" : "OFF", momentumEnabled, badge -> {
            momentumEnabled = !momentumEnabled;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_MOMENTUM, momentumEnabled).apply();
            syncTrackpadGestureConfig();
            applySheetBadgeStyle(badge, momentumEnabled ? "ON" : "OFF", momentumEnabled);
        }));

        addSheetSectionLabel(container, "MULTI-FINGER GESTURES", 12);
        container.addView(buildSheetRow("1-Finger tap to click", padTapClickEnabled ? "ON" : "OFF", padTapClickEnabled, badge -> {
            padTapClickEnabled = !padTapClickEnabled;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_PAD_TAP_CLICK, padTapClickEnabled).apply();
            syncTrackpadGestureConfig();
            applySheetBadgeStyle(badge, padTapClickEnabled ? "ON" : "OFF", padTapClickEnabled);
        }));
        container.addView(buildSheetRow("Double-tap & hold (Tap-to-Drag)", padTapDragEnabled ? "ON" : "OFF", padTapDragEnabled, badge -> {
            padTapDragEnabled = !padTapDragEnabled;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_PAD_TAP_DRAG, padTapDragEnabled).apply();
            syncTrackpadGestureConfig();
            applySheetBadgeStyle(badge, padTapDragEnabled ? "ON" : "OFF", padTapDragEnabled);
        }));
        container.addView(buildSheetRow("Edge auto-glide (bezel assist)", padEdgeGlideEnabled ? "ON" : "OFF", padEdgeGlideEnabled, badge -> {
            padEdgeGlideEnabled = !padEdgeGlideEnabled;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_PAD_EDGE_GLIDE, padEdgeGlideEnabled).apply();
            syncTrackpadGestureConfig();
            applySheetBadgeStyle(badge, padEdgeGlideEnabled ? "ON" : "OFF", padEdgeGlideEnabled);
        }));
        container.addView(buildSheetRow("2-Finger tap right-click", padTwoFingerRightEnabled ? "ON" : "OFF", padTwoFingerRightEnabled, badge -> {
            padTwoFingerRightEnabled = !padTwoFingerRightEnabled;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_PAD_2F_RIGHT, padTwoFingerRightEnabled).apply();
            syncTrackpadGestureConfig();
            applySheetBadgeStyle(badge, padTwoFingerRightEnabled ? "ON" : "OFF", padTwoFingerRightEnabled);
        }));
        container.addView(buildSheetRow("2-Finger pinch to zoom", padPinchZoomEnabled ? "ON" : "OFF", padPinchZoomEnabled, badge -> {
            padPinchZoomEnabled = !padPinchZoomEnabled;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_PAD_PINCH_ZOOM, padPinchZoomEnabled).apply();
            syncTrackpadGestureConfig();
            applySheetBadgeStyle(badge, padPinchZoomEnabled ? "ON" : "OFF", padPinchZoomEnabled);
        }));
        container.addView(buildSheetRow("3F & 4F OS multi-gestures", padThreeFingerEnabled ? "ON" : "OFF", padThreeFingerEnabled, badge -> {
            padThreeFingerEnabled = !padThreeFingerEnabled;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_PAD_3F_GESTURES, padThreeFingerEnabled).apply();
            syncTrackpadGestureConfig();
            applySheetBadgeStyle(badge, padThreeFingerEnabled ? "ON" : "OFF", padThreeFingerEnabled);
        }));

        addSheetSectionLabel(container, "BLUETOOTH & DIAGNOSTICS", 12);
        container.addView(buildSheetRow("BT Report Rate", getBtReportRateBadge(), btMouseIntervalMs == 0L, badge -> {
            switch ((int) btMouseIntervalMs) {
                case 0: btMouseIntervalMs = 8; break;
                case 8: btMouseIntervalMs = 10; break;
                case 10: btMouseIntervalMs = 12; break;
                case 12: btMouseIntervalMs = 14; break;
                case 14: btMouseIntervalMs = 18; break;
                default: btMouseIntervalMs = 0;
            }
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putLong(PREF_BT_MOUSE_INTERVAL_MS, btMouseIntervalMs).apply();
            syncGyroAndMousePipelineState();
            applySheetBadgeStyle(badge, getBtReportRateBadge(), btMouseIntervalMs == 0L);
        }));
        container.addView(buildSheetRow("Pointer timing & dropped reports", "Inspect", false, badge -> {
            if (!isCurrentModeConnected() || currentMode == MODE_USB) {
                showTopToast("Connect Bluetooth or Wi-Fi to check timing");
                return;
            }
            MouseDispatcher target = mouseDispatcher;
            new AlertDialog.Builder(this)
                    .setTitle(currentMode == MODE_WIFI ? "Wi-Fi pointer timing" : "Bluetooth pointer timing")
                    .setMessage(target.timingSummary() + "\n\nQueue p95 is the time 95% of motion reports waited on this phone before a send attempt. It excludes radio and laptop delay. Reset before comparing settings.")
                    .setNegativeButton("Reset", (d, which) -> target.resetTiming())
                    .setPositiveButton("Done", null).show();
        }));
        container.addView(buildSheetRow("Test cursor wiggle (+24 / -24)", "Run", false, badge -> {
            dialog.dismiss();
            testMouseCursorWiggle();
        }));

        dialog.show();
    }

    private View pointerModeRow() {
        return buildSheetRow("Pointer curve", linearPointer ? "Linear" : "Accelerated", !linearPointer, badge -> {
            linearPointer = !linearPointer;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_LINEAR, linearPointer).apply();
            syncTrackpadGestureConfig();
            applySheetBadgeStyle(badge, linearPointer ? "Linear" : "Accelerated", !linearPointer);
        });
    }

    private String getBtReportRateBadge() {
        if (btMouseIntervalMs == 0L) {
            long eff = isMacHost ? 12L : 8L;
            return "Auto · " + eff + "ms";
        }
        return btMouseIntervalMs + "ms · " + (1000 / btMouseIntervalMs) + "Hz";
    }

    private void testMouseCursorWiggle() {
        if (currentMode == MODE_USB || !isCurrentModeConnected()) {
            showTopToast("Connect Bluetooth or Wi-Fi first");
            return;
        }
        MouseDispatcher target = mouseDispatcher;
        target.addMove(24, 0);
        mainHandler.postDelayed(() -> {
            if (target == mouseDispatcher && foreground) target.addMove(-24, 0);
        }, 120);
    }

    private void setTrackpadGain(float gain) {
        trackpadGain = Math.max(0.5f, Math.min(5.0f, gain));
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putFloat(PREF_TRACKPAD_GAIN, trackpadGain).apply();
        trackpadSurface.setPointerGain(trackpadGain);
        splitTrackpadSurface.setPointerGain(trackpadGain);
        TextView[] pills = {padGain10, padGain15, padGain22};
        float[] vals = {1.2f, 1.8f, 2.8f};
        for (int i = 0; i < 3; i++) {
            boolean act = Math.abs(vals[i] - trackpadGain) < 0.05f;
            pills[i].setBackgroundResource(act ? R.drawable.u_bg_active : R.drawable.u_bg_raised);
            pills[i].setTextColor(getColorCompat(act ? R.color.g_text_primary : R.color.g_text_muted));
        }
    }

    private void releaseClutch() {
        clutchOwner = null;
        gyroClutchHeld = false;
        gyroClutchBtn.setBackgroundResource(R.drawable.u_bg_active);
        gyroClutchTitle.setText("Hold here or on the horizon to steer");
        gyroClutchTitle.setTextColor(getColorCompat(R.color.g_text_primary));
        gyroHorizonView.updateAttitude(gyroYawDeg, gyroPitchDeg, false);
    }

    private void startGyroSensor() {
        if (sensorsRunning || sensorManager == null) return;
        lastGyroNs = 0;
        hasPrevRotAngles = hasGravitySample = tiltCalibrated = false;
        gyroFracDx = gyroFracDy = gyroScrollAccum = 0f;
        gyroFilterX.reset();
        gyroFilterY.reset();
        // Explicit sampling period in microseconds, no sensor FIFO batching.
        tiltFallback = gyroSensor == null || !sensorManager.registerListener(this, gyroSensor, 5000, 0);
        sensorsRunning = !tiltFallback;
        if (gravitySensor != null && (tiltFallback || !usingRotationVectorFallback)) {
            boolean registered = sensorManager.registerListener(this, gravitySensor, 10000, 0);
            if (tiltFallback) sensorsRunning = registered;
        }
        if (!sensorsRunning) {
            gyroAttitudeReadout.setText("Motion sensor unavailable");
            if (isLandscapeDeckOpen) {
                landGyroActive = false;
                updateLandscapeGyroBadge();
                showTopToast("Motion sensor unavailable");
            }
        } else if (tiltFallback) {
            showTopToast("Tilt control: hold still to center, then tilt to move");
        }
    }

    private void stopGyroSensor() {
        if (gyroClutchHeld) releaseClutch();
        if (sensorsRunning) sensorManager.unregisterListener(this);
        sensorsRunning = false;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!sensorsRunning) return;
        int type = event.sensor.getType();

        // Maintain normalized sky-pointing gravity unit vector (PUBG Mobile world-frame projection)
        if (type == Sensor.TYPE_GRAVITY || (gravityFromAccelFallback && type == Sensor.TYPE_ACCELEROMETER)) {
            float gx = event.values[0];
            float gy = event.values[1];
            float gz = event.values[2];
            float mag = (float) Math.sqrt(gx * gx + gy * gy + gz * gz);
            if (mag > 1.0f) {
                float nx = gx / mag;
                float ny = gy / mag;
                float nz = gz / mag;
                if (!hasGravitySample || !gravityFromAccelFallback) {
                    // TYPE_GRAVITY is already hardware/HAL sensor-fused; use directly for zero phase lag.
                    gravUpX = nx;
                    gravUpY = ny;
                    gravUpZ = nz;
                    hasGravitySample = true;
                } else {
                    float alpha = 0.18f;
                    gravUpX += alpha * (nx - gravUpX);
                    gravUpY += alpha * (ny - gravUpY);
                    gravUpZ += alpha * (nz - gravUpZ);
                    float nMag = (float) Math.sqrt(gravUpX * gravUpX + gravUpY * gravUpY + gravUpZ * gravUpZ);
                    if (nMag > 0.01f) {
                        gravUpX /= nMag;
                        gravUpY /= nMag;
                        gravUpZ /= nMag;
                    }
                }
            }
            if (!tiltFallback || !hasGravitySample) return;
        }

        long nowNs = event.timestamp;
        if (lastGyroNs == 0L) {
            lastGyroNs = nowNs;
            return;
        }
        float dt = (nowNs - lastGyroNs) / 1_000_000_000f;
        lastGyroNs = nowNs;
        if (dt <= 0f || dt > 0.1f) {
            hasPrevRotAngles = tiltCalibrated = false;
            gyroFilterX.reset();
            gyroFilterY.reset();
            return;
        }

        float rawYawRight = 0f; // Positive = turning phone RIGHT (dx > 0)
        float rawPitchUp = 0f;  // Positive = tilting phone UP    (dy < 0)

        int rot = Surface.ROTATION_0;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && getDisplay() != null) {
                rot = getDisplay().getRotation();
            } else {
                rot = getWindowManager().getDefaultDisplay().getRotation();
            }
        } catch (Exception ignored) {}

        if (tiltFallback) {
            float right = rot == Surface.ROTATION_90 ? -gravUpY : rot == Surface.ROTATION_270 ? gravUpY
                    : rot == Surface.ROTATION_180 ? -gravUpX : gravUpX;
            float up = rot == Surface.ROTATION_90 ? gravUpX : rot == Surface.ROTATION_270 ? -gravUpX
                    : rot == Surface.ROTATION_180 ? -gravUpY : gravUpY;
            float pitch = (float) Math.atan2(up, gravUpZ);
            if (!tiltCalibrated) {
                neutralX = right;
                neutralY = pitch;
                tiltCalibrated = true;
            }
            rawYawRight = tiltRate(neutralX - right);
            rawPitchUp = tiltRate(pitch - neutralY);
        } else if (!usingRotationVectorFallback && (type == Sensor.TYPE_GYROSCOPE || type == Sensor.TYPE_GYROSCOPE_UNCALIBRATED)) {
            float wx = event.values[0];
            float wy = event.values[1];
            float wz = event.values[2];
            if (type == Sensor.TYPE_GYROSCOPE_UNCALIBRATED && event.values.length >= 6) {
                wx -= event.values[3];
                wy -= event.values[4];
                wz -= event.values[5];
            }

            // Fallback gravity default before first gravity event arrives (45° handheld)
            float ux = gravUpX;
            float uy = gravUpY;
            float uz = gravUpZ;
            if (!hasGravitySample) {
                if (rot == Surface.ROTATION_90) { ux = 0.707f; uy = 0f; uz = 0.707f; }
                else if (rot == Surface.ROTATION_270) { ux = -0.707f; uy = 0f; uz = 0.707f; }
                else if (rot == Surface.ROTATION_180) { ux = 0f; uy = -0.707f; uz = 0.707f; }
                else { ux = 0f; uy = 0.707f; uz = 0.707f; }
            }

            // PUBG Mobile world-vertical yaw: dot product of angular velocity with true sky axis.
            // Guarantees Left/Right NEVER turns into Up/Down at any holding angle or orientation.
            rawYawRight = -(wx * ux + wy * uy + wz * uz);

            // Screen-right unit vector in hardware sensor coordinates
            float sx, sy, sz = 0f;
            if (rot == Surface.ROTATION_90) {
                sx = 0f; sy = -1f; // Screen-right is -Y in landscape-left
            } else if (rot == Surface.ROTATION_270) {
                sx = 0f; sy = 1f;  // Screen-right is +Y in landscape-right
            } else if (rot == Surface.ROTATION_180) {
                sx = -1f; sy = 0f; // Screen-right is -X in upside-down portrait
            } else {
                sx = 1f; sy = 0f;  // Screen-right is +X in portrait
            }

            // Gram-Schmidt orthogonalization against gravity u: keeps pitch horizon-level
            // even when user holds the phone with natural wrist roll (zero yaw-to-pitch bleed).
            float dotSU = sx * ux + sy * uy + sz * uz;
            float rx = sx - dotSU * ux;
            float ry = sy - dotSU * uy;
            float rz = sz - dotSU * uz;
            float rMag = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
            if (rMag > 0.15f) {
                rx /= rMag;
                ry /= rMag;
                rz /= rMag;
            } else {
                rx = sx;
                ry = sy;
                rz = sz;
            }
            rawPitchUp = wx * rx + wy * ry + wz * rz;
        } else if (usingRotationVectorFallback && (type == Sensor.TYPE_GAME_ROTATION_VECTOR || type == Sensor.TYPE_ROTATION_VECTOR)) {
            SensorManager.getRotationMatrixFromVector(rotMatrix, event.values);
            if (rot == Surface.ROTATION_90) {
                SensorManager.remapCoordinateSystem(rotMatrix, SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X, remappedRotMatrix);
            } else if (rot == Surface.ROTATION_270) {
                SensorManager.remapCoordinateSystem(rotMatrix, SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X, remappedRotMatrix);
            } else if (rot == Surface.ROTATION_180) {
                SensorManager.remapCoordinateSystem(rotMatrix, SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y, remappedRotMatrix);
            } else {
                System.arraycopy(rotMatrix, 0, remappedRotMatrix, 0, 9);
            }
            SensorManager.getOrientation(remappedRotMatrix, rotOrientation);
            float az = rotOrientation[0];
            float pi = rotOrientation[1];
            if (!hasPrevRotAngles) {
                hasPrevRotAngles = true;
                prevRotAzimuth = az;
                prevRotPitch = pi;
                return;
            }
            float dAz = az - prevRotAzimuth;
            if (dAz > Math.PI) dAz -= (float) (2.0 * Math.PI);
            if (dAz < -Math.PI) dAz += (float) (2.0 * Math.PI);
            float dPi = pi - prevRotPitch;
            prevRotAzimuth = az;
            prevRotPitch = pi;
            rawYawRight = dAz / dt;
            rawPitchUp = -dPi / dt;
        } else {
            return;
        }

        if (gyroInvertY) rawPitchUp = -rawPitchUp;

        float filtYaw = gyroFilterX.filter(rawYawRight, nowNs);
        float filtPitch = gyroFilterY.filter(rawPitchUp, nowNs);

        if (Math.abs(filtYaw) < 0.016f) filtYaw = 0f;
        if (Math.abs(filtPitch) < 0.016f) filtPitch = 0f;

        boolean landSteer = isLandscapeDeckOpen && landGyroActive && !landGyroFrozenNow && landPadOwner == null;
        boolean portSteer = !isLandscapeDeckOpen && gyroClutchHeld;

        if (landSteer || portSteer) {
            float gain = landSteer ? landGyroSensitivity : trackpadGain;
            gyroYawDeg = Math.max(-45f, Math.min(45f, gyroYawDeg + (float) Math.toDegrees(filtYaw * dt)));
            gyroPitchDeg = Math.max(-45f, Math.min(45f, gyroPitchDeg + (float) Math.toDegrees(filtPitch * dt)));

            if (gyroTiltScroll) {
                gyroScrollAccum += filtPitch * dt * 22f;
                int ticks = (int) gyroScrollAccum;
                if (ticks != 0) {
                    gyroScrollAccum -= ticks;
                    sendMouseMoveAsync(0, 0, 0, isNaturalScroll ? ticks : -ticks, 0);
                }
            } else {
                // Retain fractional movement across sensor samples.
                gyroFracDx += filtYaw * gain * 26f * (dt * 60f);
                gyroFracDy += -filtPitch * gain * 26f * (dt * 60f);
                int dx = (int) gyroFracDx;
                int dy = (int) gyroFracDy;
                gyroFracDx -= dx;
                gyroFracDy -= dy;
                if (dx != 0 || dy != 0) {
                    sendMouseMoveAsync(0, dx, dy, 0, 0);
                }
            }
        }

        if (!isLandscapeDeckOpen && gyroHorizonView != null && nowNs - lastHorizonNs >= 16000000L) {
            lastHorizonNs = nowNs;
            gyroHorizonView.updateAttitude(gyroYawDeg, gyroPitchDeg, gyroClutchHeld);
            if (nowNs - lastReadoutNs < 100000000L) return;
            lastReadoutNs = nowNs;
            gyroAttitudeReadout.setText(String.format(Locale.US, "Yaw %+.0f° · Pitch %+.0f° · %s",
                    gyroYawDeg, gyroPitchDeg, tiltFallback ? "Tilt" : usingRotationVectorFallback ? "RotVec" : "Gyro"));
        }
    }

    private static float tiltRate(float delta) {
        float magnitude = Math.max(0f, Math.abs(delta) - 0.045f);
        return Math.copySign(Math.min(1.5f, magnitude * 2.5f), delta);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    // ==================== NON-BLOCKING LIVE INPUT DISPATCH ====================

    private void enqueueCharacter(char c, byte mod) {
        final long session = inputSession;
        final int transport = currentMode;
        liveInputExecutor.execute(() -> {
            if (session == inputSession) sendLiveCharBlocking(transport, c, mod);
        });
    }

    private void sendLiveCharBlocking(int transport, char c, byte mod) {
        if (transport == MODE_WIFI && networkManager != null && networkManager.isConnected()) {
            networkManager.sendCharWithModifier(c, mod & 0xFF);
        } else if (transport == MODE_BLUETOOTH && hidManager != null && hidManager.isConnected()) {
            hidManager.sendKeyWithModifier(c, mod);
        } else if (transport == MODE_USB && usbManager != null && usbManager.isSetup()) {
            usbManager.sendKeyWithModifier(c, mod);
        }
    }

    private void sendLiveSpecialKey(String label, byte mod, byte hidKeyCode, String wifiCombo) {
        playKeyFeedback();
        final long session = inputSession;
        final int transport = currentMode;
        liveInputExecutor.execute(() -> {
            if (session != inputSession) return;
            if (transport == MODE_WIFI && networkManager != null && networkManager.isConnected()) {
                boolean namedKey = mod != 0 && wifiCombo.indexOf('_') < 0;
                networkManager.sendCombo(namedKey
                        ? "MOD_" + (mod & 0xff) + "_" + wifiCombo : wifiCombo);
            } else if (transport == MODE_BLUETOOTH && hidManager != null && hidManager.isConnected()) {
                hidManager.sendRawHidKey(mod, hidKeyCode);
            } else if (transport == MODE_USB && usbManager != null && usbManager.isSetup()) {
                usbManager.sendRawHidKey(mod, hidKeyCode);
            }
        });
    }

    private void sendConsumerAction(String label, int usage16, String wifiCombo) {
        playKeyFeedback();
        final long session = inputSession;
        final int transport = currentMode;
        liveInputExecutor.execute(() -> {
            if (session != inputSession) return;
            if (transport == MODE_WIFI && networkManager != null && networkManager.isConnected()) {
                networkManager.sendCombo(wifiCombo);
            } else if (transport == MODE_BLUETOOTH && hidManager != null && hidManager.isConnected()) {
                hidManager.sendConsumerKey(usage16);
            }
        });
        showTopToast("Sent " + label);
    }

    private void sendMouseMoveAsync(int buttons, int dx, int dy, int wheelV, int wheelH) {
        if (mouseDispatcher == null) return;
        if (dx != 0 || dy != 0) {
            mouseDispatcher.addMove(dx, dy);
        }
        if (wheelV != 0 || wheelH != 0) {
            mouseDispatcher.addScroll(wheelV, wheelH);
        }
    }

    private void sendMouseClickAsync(int btMask) {
        playKeyFeedback();
        mouseDispatcher.click(btMask);
    }

    // ==================== V2.2 FULL-SCREEN LANDSCAPE KEYBOARD + GYROSCOPE + CUSTOM BUILDER ====================

    private static final String PREF_LAND_SENS = "land_gyro_sens";
    private static final String PREF_LAND_AUTOFREEZE = "land_auto_freeze";
    private static final String PREF_CUSTOM_KEY_PREFIX = "custom_land_key_";

    private static final String[] LAND_REMAP_PALETTE = {
            "Esc", "⌘Space", "⌘C", "⌘V", "⌘Tab", "Ctrl+C", "Ctrl+V", "Alt+Tab",
            "LMB", "RMB", "Mid", "Scroll↑", "Scroll↓", "Play", "Mute", "Vol+", "Vol−",
            "Br+", "Br−", "Tab", "Del", "Home", "End", "Reset to default"
    };

    private void initLandscapeDeck() {
        landscapeDeckOverlay = findViewById(R.id.landscape_deck_overlay);
        landKeyboardRows = findViewById(R.id.land_keyboard_rows);
        landBtnGyroToggle = findViewById(R.id.land_btn_gyro_toggle);
        landGyroIcon = findViewById(R.id.land_gyro_icon);
        landGyroText = findViewById(R.id.land_gyro_text);
        landSensValue = findViewById(R.id.land_sens_value);
        landBtnEditDone = findViewById(R.id.land_btn_edit_done);

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        landGyroSensitivity = prefs.getFloat(PREF_LAND_SENS, 1.6f);
        landAutoFreezeOnType = prefs.getBoolean(PREF_LAND_AUTOFREEZE, true);

        findViewById(R.id.btn_enter_landscape).setOnClickListener(v -> enterLandscapeDeck());
        findViewById(R.id.land_btn_exit).setOnClickListener(v -> exitLandscapeDeck());
        attachInstantMouseButton(findViewById(R.id.land_btn_lmb), 0x01);
        attachInstantMouseButton(findViewById(R.id.land_btn_rmb), 0x02);

        landBtnGyroToggle.setOnClickListener(v -> {
            if (currentMode == MODE_USB) {
                showTopToast("Use Bluetooth or Wi-Fi for pointer input");
                return;
            }
            landGyroActive = !landGyroActive;
            updateLandscapeGyroBadge();
            syncGyroAndMousePipelineState();
        });

        findViewById(R.id.land_sens_minus).setOnClickListener(v -> adjustLandscapeSensitivity(-0.2f));
        findViewById(R.id.land_sens_plus).setOnClickListener(v -> adjustLandscapeSensitivity(0.2f));
        landSensValue.setOnClickListener(v -> showLandscapeGyroSettingsDialog());

        findViewById(R.id.land_btn_zero).setOnClickListener(v -> {
            tiltCalibrated = false;
            gyroYawDeg = 0f;
            gyroPitchDeg = 0f;
            gyroFracDx = 0f;
            gyroFracDy = 0f;
            gyroScrollAccum = 0f;
            gyroFilterX.reset();
            gyroFilterY.reset();
            showTopToast("Gyro zeroed");
        });

        landBtnEditDone.setOnClickListener(v -> {
            landEditMode = false;
            landBtnEditDone.setVisibility(View.GONE);
            buildLandscapeKeyboardRows();
        });

        updateLandscapeSensLabel();
        updateLandscapeGyroBadge();
    }

    private void hideSoftKeyboardForcefully() {
        try {
            if (kbdLiveInput != null) kbdLiveInput.clearFocus();
            if (splitLiveInput != null) splitLiveInput.clearFocus();
            if (textInput != null) textInput.clearFocus();
            if (ipInput != null) ipInput.clearFocus();
            View focused = getCurrentFocus();
            if (focused == null) focused = getWindow().getDecorView();
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && focused != null) {
                imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
            }
        } catch (Exception ignored) {}
    }

    private void enterLandscapeDeck() {
        hideSoftKeyboardForcefully();
        isLandscapeDeckOpen = true;
        landEditMode = false;
        landBtnEditDone.setVisibility(View.GONE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        landscapeDeckOverlay.setFocusableInTouchMode(true);
        landscapeDeckOverlay.setVisibility(View.VISIBLE);
        landscapeDeckOverlay.requestFocus();
        mainHandler.postDelayed(this::hideSoftKeyboardForcefully, 200);
        buildLandscapeKeyboardRows();
        updateLandscapeGyroBadge();
        updateLandscapeSensLabel();
        syncGyroAndMousePipelineState();
    }

    private void exitLandscapeDeck() {
        isLandscapeDeckOpen = false;
        padGeneration++;
        landscapeTaps.clear();
        landEditMode = false;
        landPadOwner = null;
        landGyroFrozenNow = false;
        if (landKeyboardRows != null) landKeyboardRows.setAlpha(1.0f);
        mainHandler.removeCallbacks(unfreezeLandGyroRunnable);
        landscapeDeckOverlay.setVisibility(View.GONE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        syncGyroAndMousePipelineState();
    }

    private void adjustLandscapeSensitivity(float delta) {
        landGyroSensitivity = Math.max(0.5f, Math.min(3.0f, Math.round((landGyroSensitivity + delta) * 10f) / 10f));
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putFloat(PREF_LAND_SENS, landGyroSensitivity).apply();
        updateLandscapeSensLabel();
    }

    private void updateLandscapeSensLabel() {
        if (landSensValue != null) {
            landSensValue.setText(String.format(Locale.US, "%.1fx", landGyroSensitivity));
        }
    }

    private void updateLandscapeGyroBadge() {
        if (landBtnGyroToggle == null) return;
        boolean activeVisual = landGyroActive && !landGyroFrozenNow;
        landBtnGyroToggle.setBackgroundResource(activeVisual ? R.drawable.u_bg_keycap_latched : R.drawable.u_bg_raised);
        int col = getColorCompat(activeVisual ? R.color.g_accent_ink : R.color.g_text_muted);
        landGyroIcon.setColorFilter(col);
        landGyroText.setTextColor(col);
        if (!landGyroActive) landGyroText.setText("Gyro OFF");
        else if (landGyroFrozenNow) landGyroText.setText("Paused");
        else landGyroText.setText("Gyro ON");
    }

    private void showLandscapeGyroSettingsDialog() {
        BottomSheetDialog dialog = new BottomSheetDialog(this, R.style.Theme_HIDKeyboard_BottomSheet);
        LinearLayout container = createThemedSettingsSheet("Landscape Gyro & Keyboard", dialog);

        addSheetSectionLabel(container, "GYROSCOPE & CONTROLS", 0);

        LinearLayout sensCard = new LinearLayout(this);
        sensCard.setOrientation(LinearLayout.VERTICAL);
        sensCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        sensCard.setBackgroundResource(R.drawable.u_bg_raised);
        container.addView(sensCard);

        TextView sensLabel = new TextView(this);
        sensLabel.setText(String.format(Locale.US, "Gyroscope sensitivity · %.1fx", landGyroSensitivity));
        sensLabel.setTextColor(getColorCompat(R.color.g_text_primary));
        sensLabel.setTextSize(12.5f);
        sensLabel.setTypeface(android.graphics.Typeface.MONOSPACE);
        sensCard.addView(sensLabel);

        SeekBar sb = new SeekBar(this);
        sb.setMax(25);
        sb.setProgress(Math.round((landGyroSensitivity - 0.5f) * 10f));
        styleSheetSeekBar(sb);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                landGyroSensitivity = 0.5f + (progress * 0.1f);
                sensLabel.setText(String.format(Locale.US, "Gyroscope sensitivity · %.1fx", landGyroSensitivity));
                updateLandscapeSensLabel();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putFloat(PREF_LAND_SENS, landGyroSensitivity).apply();
            }
        });
        sensCard.addView(sb);

        container.addView(pointerModeRow());
        container.addView(buildSheetRow("Hold key to steer (Trackpad)", holdToPadMs + " ms", true, badge -> {
            holdToPadMs = holdToPadMs == 120 ? 180 : holdToPadMs == 180 ? 240 : 120;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(PREF_HOLD_PAD, holdToPadMs).apply();
            applySheetBadgeStyle(badge, holdToPadMs + " ms", true);
        }));
        container.addView(buildSheetRow("Auto-freeze gyro while typing", landAutoFreezeOnType ? "350ms" : "OFF", landAutoFreezeOnType, badge -> {
            landAutoFreezeOnType = !landAutoFreezeOnType;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_LAND_AUTOFREEZE, landAutoFreezeOnType).apply();
            applySheetBadgeStyle(badge, landAutoFreezeOnType ? "350ms" : "OFF", landAutoFreezeOnType);
        }));
        container.addView(buildSheetRow("Key tick sound & haptics", keyFeedbackEnabled ? "ON" : "OFF", keyFeedbackEnabled, badge -> {
            keyFeedbackEnabled = !keyFeedbackEnabled;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_KEY_FEEDBACK, keyFeedbackEnabled).apply();
            applySheetBadgeStyle(badge, keyFeedbackEnabled ? "ON" : "OFF", keyFeedbackEnabled);
        }));
        container.addView(buildSheetRow("Tilt-scroll mode", gyroTiltScroll ? "ON" : "OFF", gyroTiltScroll, badge -> {
            gyroTiltScroll = !gyroTiltScroll;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_GYRO_TILT_SCROLL, gyroTiltScroll).apply();
            updateGyroToggleUi();
            applySheetBadgeStyle(badge, gyroTiltScroll ? "ON" : "OFF", gyroTiltScroll);
        }));
        container.addView(buildSheetRow("Invert Gyro Y-axis", gyroInvertY ? "ON" : "OFF", gyroInvertY, badge -> {
            gyroInvertY = !gyroInvertY;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_GYRO_INVERT_Y, gyroInvertY).apply();
            updateGyroToggleUi();
            applySheetBadgeStyle(badge, gyroInvertY ? "ON" : "OFF", gyroInvertY);
        }));
        container.addView(buildSheetRow("Volume buttons = Left / Right click", landVolMirrorClicks ? "ON" : "OFF", landVolMirrorClicks, badge -> {
            landVolMirrorClicks = !landVolMirrorClicks;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_LAND_VOL_CLICKS, landVolMirrorClicks).apply();
            applySheetBadgeStyle(badge, landVolMirrorClicks ? "ON" : "OFF", landVolMirrorClicks);
        }));

        addSheetSectionLabel(container, "CUSTOM KEYBOARD LAYOUT", 12);
        container.addView(buildSheetRow("Customize keyboard keys", "Edit", false, badge -> {
            dialog.dismiss();
            landEditMode = true;
            landBtnEditDone.setVisibility(View.VISIBLE);
            buildLandscapeKeyboardRows();
            showTopToast("Tap any key to remap it");
        }));
        container.addView(buildSheetRow("Reset custom keys to default", "Reset", false, badge -> {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            SharedPreferences.Editor ed = prefs.edit();
            for (String k : prefs.getAll().keySet()) {
                if (k.startsWith(PREF_CUSTOM_KEY_PREFIX)) ed.remove(k);
            }
            ed.apply();
            buildLandscapeKeyboardRows();
            dialog.dismiss();
            showTopToast("Custom keys reset");
        }));

        dialog.show();
    }

    private void buildLandscapeKeyboardRows() {
        if (landKeyboardRows == null) return;
        repeatGeneration++;
        padGeneration++;
        landscapeTaps.clear();
        if (landPadOwner != null) {
            landPadOwner = null;
            landKeyboardRows.setAlpha(1f);
            updateLandscapeGyroBadge();
        }
        landKeyboardRows.removeAllViews();
        landKeyHolders.clear();

        String[][] rows = new String[][]{
                landFnLayer
                        ? new String[]{"Esc", "Br−", "Br+", "MC", "Prev", "Play", "Next", "Mute", "Vol−", "Vol+", "F11", "F12", "Del"}
                        : new String[]{"Esc", "1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "=", "Bksp"},
                new String[]{"Tab", "q", "w", "e", "r", "t", "y", "u", "i", "o", "p", "[", "]", "\\"},
                new String[]{"Caps", "a", "s", "d", "f", "g", "h", "j", "k", "l", ";", "'", "Return"},
                new String[]{"Shift", "z", "x", "c", "v", "b", "n", "m", ",", ".", "/", "↑", "Shift"},
                isMacHost
                        ? new String[]{"fn", "⌃ Ctrl", "⌥ Opt", "⌘ Cmd", "Space", "⌘ Cmd", "⌥ Opt", "←", "↓", "→"}
                        : new String[]{"Ctrl", "Win", "Alt", "Space", "Alt", "Fn", "←", "↓", "→"}
        };

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        int gap = dp(4);

        for (int r = 0; r < rows.length; r++) {
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (r > 0) rowParams.topMargin = gap;
            rowLayout.setLayoutParams(rowParams);

            for (int c = 0; c < rows[r].length; c++) {
                final int rowIdx = r + 1;
                final int colIdx = c;
                String baseKey = rows[r][c];
                String customKey = prefs.getString(PREF_CUSTOM_KEY_PREFIX + rowIdx + "_" + colIdx, null);
                final String label = (customKey != null) ? customKey : baseKey;

                float weight = 1f;
                if ("Space".equals(baseKey)) weight = 4.4f;
                else if ("Bksp".equals(baseKey) || "Return".equals(baseKey)) weight = 1.7f;
                else if ("Tab".equals(baseKey) || "Caps".equals(baseKey) || "Shift".equals(baseKey)) weight = 1.45f;
                else if ("⌘ Cmd".equals(baseKey)) weight = 1.25f;

                TextView tv = new TextView(this);
                LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
                if (c > 0) kp.leftMargin = gap;
                tv.setLayoutParams(kp);
                tv.setGravity(Gravity.CENTER);
                tv.setSingleLine(true);
                tv.setTextSize(11f);
                tv.setTypeface(android.graphics.Typeface.MONOSPACE);

                String display = landShiftActive ? KeyboardTranslator.shiftedLabel(label) : label;
                tv.setText(display);

                boolean isLatched = (landFnLayer && ("fn".equals(label) || "Fn".equals(label)))
                        || (landShiftActive && "Shift".equals(label))
                        || (landLatchedMod == 0x08 && ("⌘ Cmd".equals(label) || "Win".equals(label)))
                        || (landLatchedMod == 0x04 && ("⌥ Opt".equals(label) || "Alt".equals(label)))
                        || (landLatchedMod == 0x01 && ("⌃ Ctrl".equals(label) || "Ctrl".equals(label)))
                        || (customKey != null)
                        || landEditMode;

                if ("Return".equals(label) && !landEditMode) {
                    tv.setBackgroundResource(R.drawable.u_btn_primary_sm);
                    tv.setTextColor(getColorCompat(R.color.g_btn_primary_text));
                } else if (isLatched) {
                    tv.setBackgroundResource(R.drawable.u_bg_keycap_latched);
                    tv.setTextColor(getColorCompat(R.color.g_accent_ink));
                } else {
                    tv.setBackgroundResource(R.drawable.u_bg_keycap);
                    tv.setTextColor(getColorCompat(R.color.g_text_primary));
                }

                tv.setClickable(true);
                tv.setFocusable(true);
                landKeyHolders.add(new LandKeyHolder(tv, label, customKey != null));
                final boolean supportsHoldTrackpad = (label.length() == 1 || "Space".equals(label));
                if (supportsHoldTrackpad) {
                    tv.setOnClickListener(v -> {
                        if (landEditMode) showCustomKeyRemapDialog(rowIdx, colIdx, label);
                        else handleLandscapeKeyPress(label);
                    });
                    final float density = getResources().getDisplayMetrics().density;
                    final PointerMotion motion = new PointerMotion();
                    final long[] generation = new long[1];
                    final TapOrder.Tap[] tap = new TapOrder.Tap[1];
                    final Runnable activateHoldPad = () -> {
                        if (generation[0] == padGeneration && foreground && isLandscapeDeckOpen && tv.isShown() && tv.isPressed() && landPadOwner == null && !landEditMode) {
                            landPadOwner = tv;
                            padGeneration++;
                            landscapeTaps.clear();
                            playKeyFeedback();
                            if (landKeyboardRows != null) landKeyboardRows.setAlpha(0.36f);
                            if (landGyroText != null) landGyroText.setText("Trackpad");
                        }
                    };
                    tv.setOnTouchListener((v, event) -> {
                        if (landEditMode) {
                            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                                showCustomKeyRemapDialog(rowIdx, colIdx, label);
                            }
                            return true;
                        }
                        int act = event.getActionMasked();
                        if (act == MotionEvent.ACTION_DOWN) {
                            v.setPressed(true);
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                            v.requestUnbufferedDispatch(event);
                            generation[0] = landPadOwner == null ? padGeneration : -1;
                            tap[0] = landPadOwner == null ? landscapeTaps.begin(label) : null;
                            motion.reset(event.getX(), event.getY(), event.getEventTime());
                            mainHandler.postAtTime(activateHoldPad, event.getEventTime() + holdToPadMs);
                            return true;
                        } else if (act == MotionEvent.ACTION_MOVE) {
                            if (landPadOwner != v && generation[0] == padGeneration) {
                                float distance = motion.distanceTo(event.getX(), event.getY()) / density;
                                long held = event.getEventTime() - motion.time();
                                if (distance > 28f || (held >= 80 && distance > 12f)) {
                                    // The recognition stroke belongs to the key, not the cursor.
                                    motion.reset(event.getX(), event.getY(), event.getEventTime());
                                    mainHandler.removeCallbacks(activateHoldPad);
                                    activateHoldPad.run();
                                    return true;
                                }
                            }
                            if (landPadOwner == v) {
                                int history = event.getHistorySize(), dx = 0, dy = 0;
                                for (int i = 0; i <= history; i++) {
                                    float x = i == history ? event.getX() : event.getHistoricalX(i);
                                    float y = i == history ? event.getY() : event.getHistoricalY(i);
                                    long time = i == history ? event.getEventTime() : event.getHistoricalEventTime(i);
                                    motion.sample(x, y, time, density, trackpadGain, linearPointer);
                                    dx += motion.dx;
                                    dy += motion.dy;
                                }
                                sendMouseMoveAsync(0, dx, dy, 0, 0);
                            }
                            return true;
                        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                            v.setPressed(false);
                            mainHandler.removeCallbacks(activateHoldPad);
                            if (landPadOwner == v) {
                                landPadOwner = null;
                                if (landKeyboardRows != null) landKeyboardRows.setAlpha(1.0f);
                                updateLandscapeGyroBadge();
                            } else {
                                boolean cancel = act == MotionEvent.ACTION_CANCEL || !foreground
                                        || event.getEventTime() - motion.time() >= holdToPadMs
                                        || generation[0] != padGeneration || landPadOwner != null;
                                landscapeTaps.finish(tap[0], cancel);
                            }
                            tap[0] = null;
                            return true;
                        }
                        return false;
                    });
                } else if (!landEditMode && ("Bksp".equals(label) || "Del".equals(label))) {
                    setupHoldRepeatKey(tv, () -> handleLandscapeKeyPress(label));
                } else {
                    tv.setOnClickListener(v -> {
                        if (landEditMode) {
                            showCustomKeyRemapDialog(rowIdx, colIdx, label);
                        } else {
                            handleLandscapeKeyPress(label);
                        }
                    });
                }
                rowLayout.addView(tv);
            }
            landKeyboardRows.addView(rowLayout);
        }
    }

    private void showCustomKeyRemapDialog(int rowIdx, int colIdx, String currentLabel) {
        new AlertDialog.Builder(this)
                .setTitle("Remap key (Row " + rowIdx + " #" + (colIdx + 1) + ": " + currentLabel + ")")
                .setItems(LAND_REMAP_PALETTE, (d, which) -> {
                    SharedPreferences.Editor ed = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
                    String prefKey = PREF_CUSTOM_KEY_PREFIX + rowIdx + "_" + colIdx;
                    if (which == LAND_REMAP_PALETTE.length - 1) {
                        ed.remove(prefKey).apply();
                    } else {
                        ed.putString(prefKey, LAND_REMAP_PALETTE[which]).apply();
                    }
                    buildLandscapeKeyboardRows();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void refreshLandscapeKeyVisuals() {
        for (LandKeyHolder h : landKeyHolders) {
            String label = h.label;
            String display = landShiftActive ? KeyboardTranslator.shiftedLabel(label) : label;
            h.view.setText(display);

            boolean isLatched = (landFnLayer && ("fn".equals(label) || "Fn".equals(label)))
                    || (landShiftActive && "Shift".equals(label))
                    || (landLatchedMod == 0x08 && ("⌘ Cmd".equals(label) || "Win".equals(label)))
                    || (landLatchedMod == 0x04 && ("⌥ Opt".equals(label) || "Alt".equals(label)))
                    || (landLatchedMod == 0x01 && ("⌃ Ctrl".equals(label) || "Ctrl".equals(label)))
                    || h.isCustom
                    || landEditMode;

            if ("Return".equals(label) && !landEditMode) {
                h.view.setBackgroundResource(R.drawable.u_btn_primary_sm);
                h.view.setTextColor(getColorCompat(R.color.g_btn_primary_text));
            } else if (isLatched) {
                h.view.setBackgroundResource(R.drawable.u_bg_keycap_latched);
                h.view.setTextColor(getColorCompat(R.color.g_accent_ink));
            } else {
                h.view.setBackgroundResource(R.drawable.u_bg_keycap);
                h.view.setTextColor(getColorCompat(R.color.g_text_primary));
            }
        }
    }

    private void handleLandscapeKeyPress(String k) {
        playKeyFeedback();
        if (landAutoFreezeOnType && landGyroActive) {
            landGyroFrozenNow = true;
            updateLandscapeGyroBadge();
            mainHandler.removeCallbacks(unfreezeLandGyroRunnable);
            mainHandler.postDelayed(unfreezeLandGyroRunnable, 350);
        }

        if ("fn".equals(k) || "Fn".equals(k)) { landFnLayer = !landFnLayer; buildLandscapeKeyboardRows(); return; }
        if ("Shift".equals(k)) { landShiftActive = !landShiftActive; refreshLandscapeKeyVisuals(); return; }
        if ("⌘ Cmd".equals(k) || "Win".equals(k)) { landLatchedMod = (landLatchedMod == 0x08) ? 0x00 : (byte) 0x08; refreshLandscapeKeyVisuals(); return; }
        if ("⌥ Opt".equals(k) || "Alt".equals(k)) { landLatchedMod = (landLatchedMod == 0x04) ? 0x00 : (byte) 0x04; refreshLandscapeKeyVisuals(); return; }
        if ("⌃ Ctrl".equals(k) || "Ctrl".equals(k)) { landLatchedMod = (landLatchedMod == 0x01) ? 0x00 : (byte) 0x01; refreshLandscapeKeyVisuals(); return; }

        byte mod = (byte) (landLatchedMod | (landShiftActive ? 0x02 : 0x00));
        switch (k) {
            case "Esc": sendLiveSpecialKey("Esc", mod, (byte) 0x29, "ESC"); break;
            case "Tab": sendLiveSpecialKey("Tab", mod, (byte) 0x2B, "TAB"); break;
            case "Bksp": sendLiveSpecialKey("Bksp", mod, (byte) 0x2A, "BKSP"); break;
            case "Del": sendLiveSpecialKey("Del", mod, (byte) 0x4C, "DEL"); break;
            case "Return": sendLiveSpecialKey("Return", mod, (byte) 0x28, "ENTER"); break;
            case "Space":
                enqueueCharacter(' ', mod);
                break;
            case "Caps": sendLiveSpecialKey("Caps", (byte) 0x00, (byte) 0x39, "CAPS"); break;
            case "Home": sendLiveSpecialKey("Home", mod, (byte) 0x4A, "HOME"); break;
            case "End": sendLiveSpecialKey("End", mod, (byte) 0x4D, "END"); break;
            case "↑": sendLiveSpecialKey("Up", mod, (byte) 0x52, "UP"); break;
            case "↓": sendLiveSpecialKey("Down", mod, (byte) 0x51, "DOWN"); break;
            case "←": sendLiveSpecialKey("Left", mod, (byte) 0x50, "LEFT"); break;
            case "→": sendLiveSpecialKey("Right", mod, (byte) 0x4F, "RIGHT"); break;
            case "MC": sendLiveSpecialKey("Mission Ctrl", (byte) 0x01, (byte) 0x52, "MISSION_CTRL"); break;
            case "⌘Space": sendLiveSpecialKey("⌘Space", (byte) 0x08, (byte) 0x2C, "CMD_SPACE"); break;
            case "⌘C": sendLiveSpecialKey("⌘C", (byte) 0x08, (byte) 0x06, "CMD_C"); break;
            case "⌘V": sendLiveSpecialKey("⌘V", (byte) 0x08, (byte) 0x19, "CMD_V"); break;
            case "⌘Tab": sendLiveSpecialKey("⌘Tab", (byte) 0x08, (byte) 0x2B, "CMD_TAB"); break;
            case "Ctrl+C": sendLiveSpecialKey("Ctrl+C", (byte) 0x01, (byte) 0x06, "CTRL_C"); break;
            case "Ctrl+V": sendLiveSpecialKey("Ctrl+V", (byte) 0x01, (byte) 0x19, "CTRL_V"); break;
            case "Alt+Tab": sendLiveSpecialKey("Alt+Tab", (byte) 0x04, (byte) 0x2B, "ALT_TAB"); break;
            case "LMB": sendMouseClickAsync(0x01); break;
            case "RMB": sendMouseClickAsync(0x02); break;
            case "Mid": sendMouseClickAsync(0x04); break;
            case "Scroll↑": sendMouseMoveAsync(0, 0, 0, isNaturalScroll ? -2 : 2, 0); break;
            case "Scroll↓": sendMouseMoveAsync(0, 0, 0, isNaturalScroll ? 2 : -2, 0); break;
            case "Prev": sendConsumerAction("Prev", 0x00B6, "MEDIA_PREV"); break;
            case "Play": sendConsumerAction("Play", 0x00CD, "MEDIA_PLAY"); break;
            case "Next": sendConsumerAction("Next", 0x00B5, "MEDIA_NEXT"); break;
            case "Mute": sendConsumerAction("Mute", 0x00E2, "VOL_MUTE"); break;
            case "Vol−": sendConsumerAction("Vol-", 0x00EA, "VOL_DOWN"); break;
            case "Vol+": sendConsumerAction("Vol+", 0x00E9, "VOL_UP"); break;
            case "Br−": sendConsumerAction("Br-", 0x0070, "BRIGHT_DOWN"); break;
            case "Br+": sendConsumerAction("Br+", 0x006F, "BRIGHT_UP"); break;
            case "F11": sendLiveSpecialKey("F11", mod, (byte) 0x44, "F11"); break;
            case "F12": sendLiveSpecialKey("F12", mod, (byte) 0x45, "F12"); break;
            default:
                if (k.length() == 1) {
                    final char ch = (landShiftActive ? KeyboardTranslator.shiftedLabel(k) : k).charAt(0);
                    final byte extraMod = landLatchedMod;
                    enqueueCharacter(ch, extraMod);
                }
                break;
        }

        if (landShiftActive || landLatchedMod != 0x00) {
            landShiftActive = false;
            landLatchedMod = 0x00;
            refreshLandscapeKeyVisuals();
        }
    }
}
