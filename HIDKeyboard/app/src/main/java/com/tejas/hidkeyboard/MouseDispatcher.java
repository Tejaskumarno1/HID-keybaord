package com.tejas.hidkeyboard;

import android.os.Process;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Zero-queue, lock-free coalescing mouse report dispatcher (v2.6).
 *  - Dedicated URGENT_DISPLAY 125Hz thread decoupled from keyboard typing
 *  - Unified button-mask state (LMB/RMB/Mid/DragLock never clobber each other)
 *  - Re-queues dropped L2CAP deltas if sendReport() returns false under RF congestion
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
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final Object wakeLock = new Object();
    private final Thread worker;

    private static final long MIN_INTERVAL_MS = 8L;

    public MouseDispatcher(TransportSink sink) {
        this.sink = sink;
        this.worker = new Thread(this::runLoop, "HID-MouseDispatcher");
        this.worker.start();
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
        while (running.get()) {
            int dx = pendingDx.getAndSet(0);
            int dy = pendingDy.getAndSet(0);
            int wv = pendingWheelV.getAndSet(0);
            int wh = pendingWheelH.getAndSet(0);
            boolean btnChanged = buttonDirty.getAndSet(false);

            if (dx != 0 || dy != 0 || wv != 0 || wh != 0 || btnChanged) {
                long now = android.os.SystemClock.uptimeMillis();
                long waitMs = MIN_INTERVAL_MS - (now - lastSendMs);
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
                }

                while (dx != 0 || dy != 0 || wv != 0 || wh != 0 || btnChanged) {
                    int stepX = Math.max(-127, Math.min(127, dx));
                    int stepY = Math.max(-127, Math.min(127, dy));
                    int stepWV = Math.max(-127, Math.min(127, wv));
                    int stepWH = Math.max(-127, Math.min(127, wh));
                    dx -= stepX;
                    dy -= stepY;
                    wv -= stepWV;
                    wh -= stepWH;
                    boolean wasBtnChange = btnChanged;
                    btnChanged = false;

                    lastSendMs = android.os.SystemClock.uptimeMillis();
                    boolean sent = sink.dispatchMouseMove(currentButtons.get(), stepX, stepY, stepWV, stepWH);
                    if (!sent && !wasBtnChange) {
                        // L2CAP momentarily congested — re-queue clamped delta so motion isn't lost
                        int reX = Math.max(-127, Math.min(127, stepX + dx));
                        int reY = Math.max(-127, Math.min(127, stepY + dy));
                        if (reX != 0) pendingDx.addAndGet(reX);
                        if (reY != 0) pendingDy.addAndGet(reY);
                        try { Thread.sleep(10); } catch (InterruptedException ignored) {}
                        break;
                    }
                }
            } else {
                synchronized (wakeLock) {
                    if (pendingDx.get() == 0 && pendingDy.get() == 0
                            && pendingWheelV.get() == 0 && pendingWheelH.get() == 0
                            && !buttonDirty.get() && running.get()) {
                        try {
                            wakeLock.wait();
                        } catch (InterruptedException ignored) {}
                    }
                }
            }
        }
    }

    public void shutdown() {
        running.set(false);
        signal();
        worker.interrupt();
    }
}
