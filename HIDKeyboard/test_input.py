"""Run with python test_input.py and a JDK. No Android device or host input needed."""
import sys
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory

SRC = Path(__file__).parent / "app/src/main/java/com/tejas/hidkeyboard"

CHECK = """
package com.tejas.hidkeyboard;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

class InputCheck {
    static final BlockingQueue<String> reports = new LinkedBlockingQueue<>();
    static void expect(String wanted) throws Exception {
        String actual = reports.poll(1, TimeUnit.SECONDS);
        if (!wanted.equals(actual)) throw new AssertionError(wanted + " vs " + actual);
    }

    public static void main(String[] args) throws Exception {
        AtomicBoolean rejectNext = new AtomicBoolean();
        MouseDispatcher mouse = new MouseDispatcher((buttons, x, y, v, h) -> {
            if (rejectNext.getAndSet(false)) return false;
            reports.add(buttons + ":" + x + ":" + y + ":" + v + ":" + h);
            return true;
        });
        try {
            mouse.setTargetIntervalMs(2);
            if (mouse.getTargetIntervalMs() != 2) throw new AssertionError();
            mouse.setHeld(MouseDispatcher.TAP_DRAG, true);
            mouse.setButtonBit(1, true);
            mouse.setHeld(MouseDispatcher.LOCK, true);
            mouse.setHeld(MouseDispatcher.TAP_DRAG, false);
            mouse.setButtonBit(1, false);
            if (mouse.getButtons() != 1) throw new AssertionError("Early release");
            mouse.setHeld(MouseDispatcher.LOCK, false);
            expect("1:0:0:0:0");
            expect("0:0:0:0:0");
            synchronized (mouse) {
                for (int i = 0; i < 24; i++) mouse.click(2);
            }
            for (int i = 0; i < 24; i++) {
                expect("2:0:0:0:0");
                expect("0:0:0:0:0");
            }
            mouse.setTargetIntervalMs(4);
            if (mouse.getTargetIntervalMs() != 4) throw new AssertionError();
            for (int i = 0; i < 50; i++) {
                mouse.click(1);
                expect("1:0:0:0:0");
                expect("0:0:0:0:0");
            }
            synchronized (mouse) {
                mouse.addMove(3, 4);
                mouse.setButtonBit(1, true);
                mouse.addMove(140, -2);
                mouse.click(2);
                mouse.clearAllButtons();
            }
            expect("0:3:4:0:0");
            expect("1:0:0:0:0");
            expect("1:127:-2:0:0");
            expect("1:13:0:0:0");
            expect("3:0:0:0:0");
            expect("1:0:0:0:0");
            expect("0:0:0:0:0");
            rejectNext.set(true);
            mouse.addScroll(-2, 3);
            expect("0:0:0:-2:0");
            expect("0:0:0:0:3");
            rejectNext.set(true);
            mouse.click(4);
            expect("4:0:0:0:0");
            expect("0:0:0:0:0");
            if (!mouse.timingSummary().contains("Failed sends: 2")) throw new AssertionError("Failure counter");
            mouse.resetTiming();
            mouse.addMove(254, -100);
            expect("0:127:-50:0:0");
            expect("0:127:-50:0:0");
            if (!mouse.timingSummary().startsWith("2 motion reports")) throw new AssertionError("Report count");
            mouse.addMove(1016, 504);
            for (int i = 0; i < 4; i++) expect("0:127:63:0:0");
            if (!mouse.timingSummary().contains("Clipped moves: 1")) throw new AssertionError("Clipping");
            if (!reports.isEmpty()) throw new AssertionError("Duplicate output");
        } finally {
            mouse.shutdown();
        }
        StringBuilder typed = new StringBuilder();
        TapOrder taps = new TapOrder(typed::append);
        TapOrder.Tap a = taps.begin("a"), b = taps.begin("b");
        taps.finish(b, false);
        if (typed.length() != 0) throw new AssertionError("Premature tap");
        taps.finish(a, false);
        TapOrder.Tap c = taps.begin("c"), d = taps.begin("d");
        taps.finish(d, false);
        taps.finish(c, true);
        TapOrder.Tap held = taps.begin("x");
        taps.clear();
        taps.finish(held, false);
        if (!typed.toString().equals("abd")) throw new AssertionError("Tap order");
        if (!KeyboardTranslator.shiftedLabel("1").equals("!") ||
            !KeyboardTranslator.shiftedLabel("/").equals("?") ||
            !KeyboardTranslator.shiftedLabel("a").equals("A") ||
            !KeyboardTranslator.shiftedLabel("Space").equals("Space")) throw new AssertionError("Shift");
        WheelMotion wheel = new WheelMotion();
        wheel.reset(0);
        for (int i = 1; i <= 12; i++) {
            wheel.sample(2, 16, 1, i*10);
            if (wheel.horizontal != 0 || wheel.vertical != 1) throw new AssertionError("Scroll axis");
        }
        if (wheel.momentum(124) <= 0 || wheel.momentum(200) != 0) throw new AssertionError("Momentum");
        wheel.sample(-16, 0, 1, 135);
        if (wheel.horizontal != -1 || wheel.vertical != 0) throw new AssertionError("Scroll turn");
        wheel.reset(0);
        wheel.sample(-16, 16, 1, 20);
        if (wheel.horizontal != -1 || wheel.vertical != 1) throw new AssertionError("Diagonal");
        PointerMotion pointer = new PointerMotion();
        pointer.reset(0, 0, 1);
        if (pointer.touch(1, 0, 4, 1, 1, false, true) || pointer.dx != 0) throw new AssertionError("Tap drift");
        if (!pointer.touch(3, 0, 8, 1, 1, false, true) || pointer.dx < 3) throw new AssertionError("Movement lost");
        if (!pointer.touch(0, 0, 10, 1, 1, false, true)) throw new AssertionError("False tap after reversal");
        for (int steps : new int[]{1, 10, 100, 200}) {
            pointer.reset(0, 0, 0);
            int x = 0, y = 0;
            for (int i = 1; i <= steps; i++) {
                pointer.sample(160f*i/steps, -80f*i/steps, i*200/steps, 2, 1, true);
                x += pointer.dx;
                y += pointer.dy;
            }
            if (x != 140 || y != -70) throw new AssertionError("Linear gain");
            pointer.sample(0, 0, 201, 2, 1, true);
            if (pointer.dx != -x || pointer.dy != -y) throw new AssertionError("Reversal");
        }
        pointer.reset(0, 0, 0);
        pointer.sample(10, 0, 10, 1, 1, false);
        int fast = pointer.dx;
        pointer.reset(0, 0, 0);
        pointer.sample(10, 0, 200, 1, 1, false);
        if (fast <= pointer.dx) throw new AssertionError("Acceleration");
        KeyboardTranslator.KeyReport key = KeyboardTranslator.getKeyReport('A');
        byte[] report = KeyboardTranslator.buildReport(key.modifier, key.keyCode);
        if (report.length != 8 || report[0] != 2 || report[2] != 4 ||
            KeyboardTranslator.getKeyReport(' ').keyCode != 44 ||
            !java.util.Arrays.equals(KeyboardTranslator.buildEmptyReport(), new byte[8])) {
            throw new AssertionError("HID keyboard report");
        }
        OneEuroFilter gyro = new OneEuroFilter(12f, 0.18f, 5f);
        gyro.filter(0, 0);
        float response = 0;
        for (int i = 1; i <= 4; i++) response = gyro.filter(1, i * 5000000L);
        if (response < 0.7f) throw new AssertionError("Slow filter response");
        gyro.reset();
        if (gyro.filter(0, 25000000L) != 0) throw new AssertionError("Residual motion");
        if (args.length > 0) {
            for (long ms : new long[]{4, 2, 4, 2}) {
                BlockingQueue<Long> times = new LinkedBlockingQueue<>();
                MouseDispatcher probe = new MouseDispatcher((mask,x,y,v,h) -> {
                    times.offer(System.nanoTime());
                    return true;
                });
                try {
                    probe.setTargetIntervalMs(ms);
                    probe.addMove(1, 0);
                    long first = times.poll(1, TimeUnit.SECONDS), end = first;
                    for (int i = 0; i < 250; i++) {
                        probe.addMove(1, 0);
                        end = times.poll(1, TimeUnit.SECONDS);
                    }
                    System.out.printf("JVM fake sink, %d ms target: %.1f reports/s%n",
                            ms, 250e9 / (end - first));
                } finally {
                    probe.shutdown();
                }
            }
        }
        System.out.println("PASS: timing counters, tap order, Shift, wheel, tap drift, keyboard, motion, button ownership, clicks, drag, overflow, wheel axes, retries, gyro filter");
    }
}
"""

if __name__ == "__main__":
    with TemporaryDirectory() as folder:
        root = Path(folder)
        (root / "Process.java").write_text("""package android.os;
public class Process {
    public static final int THREAD_PRIORITY_DISPLAY = -4;
    public static void setThreadPriority(int priority) {}
}""")
        (root / "SystemClock.java").write_text("""package android.os;
public class SystemClock {
    public static long uptimeMillis() { return System.nanoTime() / 1000000; }
}""")
        (root / "InputCheck.java").write_text(CHECK)
        run(["javac", "-encoding", "UTF-8", "-d", root, *root.glob("*.java"),
             SRC / "MouseDispatcher.java", SRC / "OneEuroFilter.java", SRC / "PointerMotion.java", SRC / "KeyboardTranslator.java", SRC / "WheelMotion.java", SRC / "TapOrder.java"], check=True)
        run(["java", "-cp", root, "com.tejas.hidkeyboard.InputCheck", *sys.argv[1:]], check=True, timeout=45)
