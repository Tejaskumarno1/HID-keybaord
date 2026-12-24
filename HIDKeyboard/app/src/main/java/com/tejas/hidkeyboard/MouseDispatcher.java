package com.tejas.hidkeyboard;

import android.os.Process;
import android.os.SystemClock;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Anti-bloat, adaptive-pacing coalescing mouse report dispatcher (v2.8).
 *  - Strictly 1 HID report per slot (eliminates Bluetooth L2CAP TX buffer bloat)
 *  - Transport-aware cadence: 14ms (~71Hz) for Bluetooth Classic, 8ms (125Hz) for WiFi LAN
 *  - Dynamic congestion backoff when Binder sendReport() stalls or returns false
 *  - Optional 900ms Sniff-Mode anti-sleep keepalive while Trackpad is active on Bluetooth
 *  - Unified atomic button bitmask (LMB/RMB/Mid/DragLock never clobber each other)
 */
public class MouseDispatcher {

    public interface TransportSink {
        boolean dispatchMouseMove(int buttons, int dx, int dy, int wheelV, int wheelH);
    }

    private final TransportSink sink;
    private final AtomicInteger pendingDx = new AtomicInteger(0);
    private final AtomicInteger pendingDy = new AtomicInteger(0);
    private final AtomicInteger pendingWheelV = new AtomicInteger(0);
    private final AtomicInteger pendingWheelH = new AtomicInteger(0);
    private final AtomicInteger currentButtons = new AtomicInteger(0);
    private final AtomicBoolean buttonDirty = new AtomicBoolean(false);
    private final AtomicBoolean keepAliveEnabled = new AtomicBoolean(false);
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final Object wakeLock = new Object();
    private final Thread worker;

    private volatile long targetIntervalMs = 14L; // 14ms (~71Hz) BT Classic sweet spot; 8ms on WiFi
    private static final long KEEPALIVE_IDLE_MS = 900L;

    public MouseDispatcher(TransportSink sink) {
        this.sink = sink;
        this.worker = new Thread(this::runLoop, "HID-MouseDispatcher");
        this.worker.start();
    }

    public void setTargetIntervalMs(long intervalMs) {
        this.targetIntervalMs = Math.max(8L, Math.min(25L, intervalMs));
    }

    public long getTargetIntervalMs() {
        return targetIntervalMs;
    }

    public void setKeepAliveEnabled(boolean enabled) {
        boolean prev = keepAliveEnabled.getAndSet(enabled);
        if (enabled && !prev) {
            signal();
        }
    }

    public void addMove(int dx, int dy) {
        if (dx != 0) pendingDx.addAndGet(dx);
        if (dy != 0) pendingDy.addAndGet(dy);
        signal();
    }

    public void addScroll(int wheelV, int wheelH) {
        if (wheelV != 0) pendingWheelV.addAndGet(wheelV);
        if (wheelH != 0) pendingWheelH.addAndGet(wheelH);
        signal();
    }

    public void setButtonBit(int mask, boolean down) {
        int prev, next;
        do {
            prev = currentButtons.get();
            next = down ? (prev | mask) : (prev & ~mask);
        } while (!currentButtons.compareAndSet(prev, next));
        buttonDirty.set(true);
        signal();
    }

    public int getButtons() {
        return currentButtons.get();
    }

    public void clearAllButtons() {
        currentButtons.set(0);
        buttonDirty.set(true);
        signal();
    }

    private void signal() {
        synchronized (wakeLock) {
            wakeLock.notify();
        }
    }

    private void runLoop() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY);
        } catch (Exception ignored) {}

        long lastSendMs = 0L;
        long backoffMs = 0L;

        while (running.get()) {
            int dx = pendingDx.getAndSet(0);
            int dy = pendingDy.getAndSet(0);
            int wv = pendingWheelV.getAndSet(0);
            int wh = pendingWheelH.getAndSet(0);
            boolean btnChanged = buttonDirty.getAndSet(false);

            if (dx != 0 || dy != 0 || wv != 0 || wh != 0 || btnChanged) {
                long effectiveInterval = targetIntervalMs + backoffMs;
                long now = SystemClock.uptimeMillis();
                long waitMs = effectiveInterval - (now - lastSendMs);

                // Button transitions fire immediately; cursor/scroll coalesces to 1 packet per slot
                if (waitMs > 0 && !btnChanged) {
                    try {
                        Thread.sleep(waitMs);
                    } catch (InterruptedException e) {
                        if (!running.get()) break;
                    }
                    dx += pendingDx.getAndSet(0);
                    dy += pendingDy.getAndSet(0);
                    wv += pendingWheelV.getAndSet(0);
                    wh += pendingWheelH.getAndSet(0);
                    if (buttonDirty.getAndSet(false)) {
                        btnChanged = true;
                    }
                }

                // Strictly 1 packet per slot: clamp to [-127, 127] and return any overflow to pending
                int stepX = Math.max(-127, Math.min(127, dx));
                int stepY = Math.max(-127, Math.min(127, dy));
                int stepWV = Math.max(-127, Math.min(127, wv));
                int stepWH = Math.max(-127, Math.min(127, wh));
                int remX = dx - stepX;
                int remY = dy - stepY;
                int remWV = wv - stepWV;
                int remWH = wh - stepWH;

                long t0 = SystemClock.uptimeMillis();
                boolean sent = sink.dispatchMouseMove(currentButtons.get(), stepX, stepY, stepWV, stepWH);
                long t1 = SystemClock.uptimeMillis();
                lastSendMs = t1;
                long sendDur = t1 - t0;

                if (!sent) {
                    // L2CAP congested — re-queue clamped delta and back off so queue drains
                    if (!btnChanged) {
                        int reX = Math.max(-127, Math.min(127, stepX + remX));
                        int reY = Math.max(-127, Math.min(127, stepY + remY));
                        if (reX != 0) pendingDx.addAndGet(reX);
                        if (reY != 0) pendingDy.addAndGet(reY);
                    }
                    backoffMs = Math.min(16L, backoffMs + 4L);
                } else {
                    if (remX != 0) pendingDx.addAndGet(Math.max(-254, Math.min(254, remX)));
                    if (remY != 0) pendingDy.addAndGet(Math.max(-254, Math.min(254, remY)));
                    if (remWV != 0) pendingWheelV.addAndGet(remWV);
                    if (remWH != 0) pendingWheelH.addAndGet(remWH);

                    if (sendDur > 6L) {
                        // Binder/L2CAP slowed down — gently pace to prevent buffer bloat
                        backoffMs = Math.min(14L, backoffMs + 2L);
                    } else if (backoffMs > 0L) {
                        backoffMs = Math.max(0L, backoffMs - 1L);
                    }
                }
            } else {
                // Idle: if BT Trackpad keepalive is enabled, send a zero-motion keepalive every 900ms
                // so the Bluetooth controller never enters 200ms Sniff Mode between swipes.
                if (keepAliveEnabled.get() && lastSendMs > 0L) {
                    long idleFor = SystemClock.uptimeMillis() - lastSendMs;
                    if (idleFor >= KEEPALIVE_IDLE_MS) {
                        lastSendMs = SystemClock.uptimeMillis();
                        sink.dispatchMouseMove(currentButtons.get(), 0, 0, 0, 0);
                        continue;
                    }
                }
                synchronized (wakeLock) {
                    if (pendingDx.get() == 0 && pendingDy.get() == 0
                            && pendingWheelV.get() == 0 && pendingWheelH.get() == 0
                            && !buttonDirty.get() && running.get()) {
                        try {
                            if (keepAliveEnabled.get()) {
                                wakeLock.wait(KEEPALIVE_IDLE_MS);
                            } else {
                                wakeLock.wait();
                            }
                        } catch (InterruptedException ignored) {}
                    }
                }
            }
        }
    }

    public void shutdown() {
        running.set(false);
        keepAliveEnabled.set(false);
        signal();
        worker.interrupt();
    }
}
