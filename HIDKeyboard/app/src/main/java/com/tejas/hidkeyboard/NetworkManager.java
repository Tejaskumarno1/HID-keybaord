package com.tejas.hidkeyboard;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Sends keystrokes to the companion server running on the laptop via WiFi/TCP.
 * 
 * Protocol: Each message is a UTF-8 string terminated by 0x00 (null byte).
 * The server types each character as a real keyboard event.
 * 
 * This is the most reliable mode — works on ALL Android phones,
 * no root needed, no Bluetooth HID quirks.
 */
public class NetworkManager {

    private static final String TAG = "NetworkManager";
    private static final int PORT = 7654;
    private static final int CONNECT_TIMEOUT_MS = 5000;

    public interface NetworkCallback {
        void onConnected(String host);
        void onDisconnected();
        void onError(String error);
        void onStatus(String status);
    }

    private Socket socket;
    private OutputStream outputStream;
    private volatile boolean isConnected = false;
    private NetworkCallback callback;
    private String connectedHost = "";
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService controlExecutor = Executors.newSingleThreadExecutor();

    public void setCallback(NetworkCallback callback) {
        this.callback = callback;
    }

    /**
     * Connect to the companion server on the laptop.
     * Call from a background thread or it will run connection in a new thread.
     */
    public void connect(String host) {
        new Thread(() -> {
            postStatus("Connecting to " + host + ":" + PORT + "...");

            try {
                socket = new Socket();
                socket.setTcpNoDelay(true); // Disable Nagle's algorithm for low latency
                socket.connect(new InetSocketAddress(host, PORT), CONNECT_TIMEOUT_MS);
                outputStream = socket.getOutputStream();
                isConnected = true;
                connectedHost = host;

                Log.i(TAG, "Connected to " + host + ":" + PORT);
                postCallback(() -> {
                    if (callback != null) callback.onConnected(host);
                });

                // Send a ping to verify
                sendRaw("__PING__");

            } catch (IOException e) {
                Log.e(TAG, "Connection failed: " + e.getMessage());
                isConnected = false;
                postCallback(() -> {
                    if (callback != null) callback.onError(
                            "Cannot connect to " + host + ":" + PORT +
                                    "\n\nMake sure:\n" +
                                    "1. server.py is running on your laptop\n" +
                                    "2. Phone and laptop are on same WiFi\n" +
                                    "3. IP address is correct\n\n" +
                                    "Error: " + e.getMessage());
                });
            }
        }).start();
    }

    /**
     * Send a single character to the server for typing.
     */
    public boolean sendKey(char c) {
        if (!isConnected || outputStream == null) return false;
        try {
            synchronized (this) {
                byte[] data = (String.valueOf(c) + "\0").getBytes(StandardCharsets.UTF_8);
                outputStream.write(data);
                outputStream.flush();
            }
            return true;
        } catch (IOException e) {
            Log.e(TAG, "Send failed", e);
            handleDisconnect();
            return false;
        }
    }

    public boolean sendCharWithModifier(char c, int modMask) {
        if (modMask == 0) return sendKey(c);
        return sendControl("__CHAR_MOD__:" + modMask + ":" + c);
    }

    public boolean sendCombo(String comboName) {
        return sendControl("__COMBO__:" + comboName);
    }

    public boolean sendMouseMove(int dx, int dy) {
        return sendControl("__MOUSE_MOVE__:" + dx + ":" + dy);
    }

    public boolean sendMouseClick(String button) {
        return sendControl("__MOUSE_CLICK__:" + button);
    }

    public boolean sendMouseButton(String button, boolean down) {
        return sendControl("__MOUSE_BTN__:" + button + ":" + (down ? "1" : "0"));
    }

    public boolean sendMouseScroll(int dx, int dy) {
        return sendControl("__MOUSE_SCROLL__:" + dx + ":" + dy);
    }

    private boolean sendControl(String msg) {
        if (!isConnected || outputStream == null) return false;
        try {
            synchronized (this) {
                byte[] data = (msg + "\0").getBytes(StandardCharsets.UTF_8);
                outputStream.write(data);
                outputStream.flush();
            }
            return true;
        } catch (IOException e) {
            Log.e(TAG, "Control send failed", e);
            handleDisconnect();
            return false;
        }
    }

    /**
     * Send a batch of characters at once (more efficient for server processing).
     */
    public boolean sendBatch(String text) {
        if (!isConnected || outputStream == null) return false;
        try {
            byte[] data = (text + "\0").getBytes(StandardCharsets.UTF_8);
            outputStream.write(data);
            outputStream.flush();
            return true;
        } catch (IOException e) {
            Log.e(TAG, "Batch send failed", e);
            handleDisconnect();
            return false;
        }
    }

    /**
     * Send a raw control message safely under socket lock.
     */
    private void sendRaw(String msg) {
        if (!isConnected || outputStream == null) return;
        try {
            synchronized (this) {
                byte[] data = (msg + "\0").getBytes(StandardCharsets.UTF_8);
                outputStream.write(data);
                outputStream.flush();
            }
        } catch (IOException e) {
            Log.e(TAG, "Control message failed", e);
        }
    }

    /**
     * Notify server that typing has started (ordered background executor).
     */
    public void notifyStart() {
        controlExecutor.execute(() -> sendRaw("__START__"));
    }

    /**
     * Notify server that typing has stopped (ordered background executor).
     */
    public void notifyStop() {
        controlExecutor.execute(() -> sendRaw("__STOP__"));
    }

    public void disconnect() {
        isConnected = false;
        try {
            if (outputStream != null) outputStream.close();
        } catch (IOException ignored) {}
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {}
        outputStream = null;
        socket = null;
        connectedHost = "";
        postCallback(() -> {
            if (callback != null) callback.onDisconnected();
        });
    }

    private void handleDisconnect() {
        isConnected = false;
        postCallback(() -> {
            if (callback != null) callback.onDisconnected();
        });
    }

    public boolean isConnected() {
        return isConnected && socket != null && socket.isConnected() && !socket.isClosed();
    }

    public String getConnectedHost() {
        return connectedHost;
    }

    public void cleanup() {
        disconnect();
    }

    private void postCallback(Runnable r) {
        mainHandler.post(r);
    }

    private void postStatus(String status) {
        Log.i(TAG, status);
        mainHandler.post(() -> {
            if (callback != null) callback.onStatus(status);
        });
    }
}
