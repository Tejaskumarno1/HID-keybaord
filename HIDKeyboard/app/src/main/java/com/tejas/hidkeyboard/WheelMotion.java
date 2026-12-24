package com.tejas.hidkeyboard;

/** Two-finger wheel quantization. Coordinates are in dp and time in milliseconds. */
final class WheelMotion {
    private int axis;
    private float x, y, verticalRate, crossTravel;
    private long time, lastVertical;
    int horizontal, vertical;

    void reset(long now) {
        axis = horizontal = vertical = 0;
        x = y = verticalRate = crossTravel = 0;
        time = now;
        lastVertical = 0;
    }

    void sample(float dx, float dy, float gain, long now) {
        if (axis == 0) {
            if (Math.abs(dy) > Math.abs(dx) * 2) axis = 1;
            else if (Math.abs(dx) > Math.abs(dy) * 2) axis = 2;
            else axis = 3;
        }
        // Suppress cross-axis noise, but allow a deliberate turn without lifting.
        if (axis != 3) {
            float cross = axis == 1 ? dx : dy;
            float along = axis == 1 ? dy : dx;
            crossTravel = Math.abs(cross) > Math.abs(along) ? crossTravel + cross : 0;
            if (Math.abs(crossTravel) >= 8f) {
                axis = 3 - axis;
                x = y = verticalRate = 0;
                if (axis == 1) dy = crossTravel;
                else dx = crossTravel;
                crossTravel = 0;
            }
            if (axis == 1) dx = 0;
            else dy = 0;
        }
        long dt = Math.max(1, now - time);
        time = now;
        if (dt > 50 || dy * verticalRate < 0) verticalRate = 0;
        float blend = dt / (dt + 15f);
        verticalRate += blend * (dy * gain / dt - verticalRate);
        if (x * dx < 0) x = 0;
        if (y * dy < 0) y = 0;
        x += dx * gain;
        y += dy * gain;
        horizontal = (int) (x / 16f);
        vertical = (int) (y / 16f);
        x -= horizontal * 16f;
        y -= vertical * 16f;
        if (vertical != 0) lastVertical = now;
    }

    float momentum(long now) {
        if (lastVertical == 0 || now - lastVertical > 48 || now - time > 36) return 0;
        float ticks = verticalRate * 24f / 16f;
        return Math.abs(ticks) < 1f ? 0 : Math.max(-2.5f, Math.min(2.5f, ticks));
    }
}
