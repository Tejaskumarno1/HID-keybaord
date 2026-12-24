"""Run with python test_input.py and a JDK. No Android device or host input needed."""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory

SRC = Path(__file__).parent / "app/src/main/java/com/tejas/hidkeyboard"

CHECK = """
import com.tejas.hidkeyboard.*;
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
            if (!reports.isEmpty()) throw new AssertionError("Duplicate output");
        } finally {
            mouse.shutdown();
        }
        OneEuroFilter gyro = new OneEuroFilter(12f, 0.18f, 5f);
        gyro.filter(0, 0);
        float response = 0;
        for (int i = 1; i <= 4; i++) response = gyro.filter(1, i * 5000000L);
        if (response < 0.7f) throw new AssertionError("Slow filter response");
        gyro.reset();
        if (gyro.filter(0, 25000000L) != 0) throw new AssertionError("Residual motion");
        System.out.println("PASS: clicks, drag, overflow, wheel axes, retries, gyro filter");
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
             SRC / "MouseDispatcher.java", SRC / "OneEuroFilter.java"], check=True)
        run(["java", "-cp", root, "InputCheck"], check=True, timeout=10)
