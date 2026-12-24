package com.tejas.hidkeyboard;

import java.util.ArrayDeque;
import java.util.function.Consumer;

/** UI-thread queue for overlapping touches. No timer on a single tap. */
final class TapOrder {
    static final class Tap {
        final String label;
        boolean finished, cancelled;
        Tap(String label) { this.label = label; }
    }

    private final ArrayDeque<Tap> pending = new ArrayDeque<>();
    private final Consumer<String> emit;

    TapOrder(Consumer<String> emit) { this.emit = emit; }

    Tap begin(String label) {
        Tap tap = new Tap(label);
        pending.addLast(tap);
        return tap;
    }

    void finish(Tap tap, boolean cancel) {
        if (tap == null || tap.finished) return;
        tap.finished = true;
        tap.cancelled = cancel;
        while (!pending.isEmpty() && pending.peekFirst().finished) {
            Tap next = pending.removeFirst();
            if (!next.cancelled) emit.accept(next.label);
        }
    }

    void clear() {
        for (Tap tap : pending) tap.finished = true;
        pending.clear();
    }
}
