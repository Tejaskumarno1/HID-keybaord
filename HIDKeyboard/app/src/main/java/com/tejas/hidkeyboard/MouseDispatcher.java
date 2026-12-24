package com.tejas.hidkeyboard;

import android.os.Process;
import android.os.SystemClock;
import java.util.ArrayDeque;

/** Coalesce motion only between button changes. Never block touch callbacks on transport I/O. */
public class MouseDispatcher {
    public interface TransportSink {
        boolean dispatchMouseMove(int buttons, int dx, int dy, int wheelV, int wheelH);
    }

    private final TransportSink sink;
    private final Thread worker;
    private static final class Report {
        final int buttons, dx, dy, v, h;
        final long born;
        Report(int buttons, int dx, int dy, int v, int h) {
            this(buttons, dx, dy, v, h, -1);
        }
        Report(int buttons, int dx, int dy, int v, int h, long born) {
            this.born = born;
            this.buttons = buttons;
            this.dx = dx;
            this.dy = dy;
            this.v = v;
            this.h = h;
        }
    }
    private final ArrayDeque<Report> edges = new ArrayDeque<>();
    private int x, y, vertical, horizontal, buttons;
    static final int TAP_DRAG = 1, LOCK = 2;
    private int heldSources, physicalButtons;
    private boolean horizontalTurn;
    private long interval = 4;
    private boolean keepAlive, stopped;
    private final int[] queueAge = new int[101];
    private long firstPending = -1;
    private int samples, failuresTotal, clipped, dropped;
    private long pacingMs;

    // The snapshot measures time inside this dispatcher only, never host latency.
    public synchronized String timingSummary() {
        int p95 = 0, observed = 0;
        for (; p95 < 100; p95++) {
            observed += queueAge[p95];
            if (observed * 100L >= samples * 95L) break;
        }
        return samples + " motion reports  /  " + pacingMs + " ms target spacing"
                + "\nQueue p95: " + (samples == 0 ? "no samples" : p95 == 100 ? "100+ ms" : p95 + " ms")
                + "\nFailed sends: " + failuresTotal + "  /  Clipped moves: " + clipped
                + "  /  Discarded reports: " + dropped;
    }

    public synchronized void resetTiming() {
        java.util.Arrays.fill(queueAge, 0);
        samples = failuresTotal = clipped = dropped = 0;
    }

    public MouseDispatcher(TransportSink sink) {
        this.sink = sink;
        worker = new Thread(this::runLoop, "HID-MouseDispatcher");
        worker.start();
    }

    public synchronized void setTargetIntervalMs(long ms) {
        interval = Math.max(2, Math.min(25, ms));
        pacingMs = interval;
        notifyAll();
    }

    public synchronized long getTargetIntervalMs() { return interval; }

    public synchronized void setKeepAliveEnabled(boolean enabled) {
        keepAlive = enabled;
        notifyAll();
    }

    private static int clamp(int value, int limit) {
        return Math.max(-limit, Math.min(limit, value));
    }

    public synchronized void addMove(int dx, int dy) {
        if ((dx | dy) == 0) return;
        if (firstPending < 0) firstPending = SystemClock.uptimeMillis();
        x += dx;
        y += dy;
        int peak = Math.max(Math.abs(x), Math.abs(y));
        if (peak > 508) {
            clipped++;
            x = Math.round(x * (508f / peak));
            y = Math.round(y * (508f / peak));
        }
        if ((x | y | vertical | horizontal) == 0) firstPending = -1;
        notifyAll();
    }

    public synchronized void addScroll(int v, int h) {
        if (firstPending < 0) firstPending = SystemClock.uptimeMillis();
        vertical = clamp(vertical + v, 254);
        horizontal = clamp(horizontal + h, 254);
        if ((x | y | vertical | horizontal) == 0) firstPending = -1;
        notifyAll();
    }

    public synchronized void setButtonBit(int mask, boolean down) {
        physicalButtons = down ? physicalButtons | mask : physicalButtons & ~mask;
        updateButtons();
    }

    public synchronized void setHeld(int source, boolean down) {
        heldSources = down ? heldSources | source : heldSources & ~source;
        updateButtons();
    }

    private void updateButtons() {
        int next = physicalButtons | (heldSources == 0 ? 0 : 1);
        if (next == buttons) return;
        // Shed stale motion before dropping clicks if the transport is blocked.
        int queued = edges.size();
        if (edges.size() >= 32) edges.removeIf(r -> (r.dx | r.dy | r.v | r.h) != 0);
        if (edges.size() >= 128) edges.clear();
        dropped += queued - edges.size();
        // Flush pre-click movement with the previous state, especially the end of a drag.
        while ((x | y | vertical | horizontal) != 0) edges.addLast(takeMotion());
        edges.addLast(new Report(next, 0, 0, 0, 0));
        buttons = next;
        notifyAll();
    }

    public synchronized void click(int mask) {
        if ((buttons & mask) != 0) return;
        setButtonBit(mask, true);
        setButtonBit(mask, false);
    }

    public synchronized int getButtons() { return buttons; }
    public synchronized void clearAllButtons() {
        heldSources = physicalButtons = 0;
        updateButtons();
    }

    private Report takeMotion() {
        // Use a common scale so a long diagonal stays straight across HID packets.
        int peak = Math.max(Math.abs(x), Math.abs(y));
        float scale = peak > 127 ? 127f / peak : 1f;
        int dx = Math.round(x * scale), dy = Math.round(y * scale), v = clamp(vertical, 127);
        // A horizontal wheel tick needs a separate Shift + wheel report on Bluetooth.
        int h = 0;
        if (horizontal != 0 && (horizontalTurn || (dx | dy | v) == 0)) {
            dx = dy = v = 0;
            h = clamp(horizontal, 127);
        }
        horizontalTurn = horizontal != 0 && h == 0;
        x -= dx;
        y -= dy;
        vertical -= v;
        horizontal -= h;
        long born = firstPending;
        if ((x | y | vertical | horizontal) == 0) firstPending = -1;
        return new Report(buttons, dx, dy, v, h, born);
    }

    private void runLoop() {
        try { Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY); }
        catch (SecurityException ignored) {}
        long last = -1000, backoff = 0, retryAt = 0;
        int failures = 0, lastButtons = 0;
        while (true) {
            Report report;
            boolean edge;
            synchronized (this) {
                if (stopped) break;
                long now = SystemClock.uptimeMillis();
                edge = !edges.isEmpty();
                boolean motion = (x | y | vertical | horizontal) != 0;
                // A new click bypasses motion pacing. A congested link still gets recovery time.
                long due = edge ? Math.max(now, last + backoff)
                        : motion ? last + interval + backoff : last + 900;
                long delay = Math.max(due, retryAt) - now;
                boolean idle = !edge && !motion && !keepAlive;
                if (idle || delay > 0) {
                    try { wait(idle ? 0 : delay); }
                    catch (InterruptedException ignored) { return; }
                    continue;
                }
                report = edge ? edges.removeFirst() : takeMotion();
                pacingMs = interval + backoff;
                if (report.born >= 0) {
                    queueAge[(int) Math.min(100L, now - report.born)]++;
                    samples++;
                }
            }

            last = SystemClock.uptimeMillis();
            boolean ok = sink.dispatchMouseMove(report.buttons, report.dx, report.dy, report.v, report.h);
            long end = SystemClock.uptimeMillis();
            if (ok) {
                lastButtons = report.buttons;
                failures = 0;
                backoff = end - last > 4 ? Math.min(16, backoff + 2) : Math.max(0, backoff - 1);
            } else {
                backoff = Math.min(16, backoff + 4);
                retryAt = end + backoff;
                synchronized (this) {
                    failuresTotal++;
                    if (++failures <= 3) {
                        edges.addFirst(report);
                    } else {
                        // Drop stale gestures during a prolonged outage, retry the latest state.
                        dropped += edges.size() + 1;
                        firstPending = -1;
                        edges.clear();
                        edges.add(new Report(buttons, 0, 0, 0, 0));
                        x = y = vertical = horizontal = 0;
                        retryAt = end + 100;
                    }
                }
            }
        }
        // Finish a drag on this worker's original transport before retiring it.
        if (lastButtons != 0) sink.dispatchMouseMove(0, 0, 0, 0, 0);
    }

    public synchronized void shutdown() {
        stopped = true;
        notifyAll();
    }
}
