package com.tejas.hidkeyboard;

/**
 * Relative pointer motion shared by standalone, split, and hold-to-steer surfaces.
 * Precision-to-sweep S-curve:
 *  - Slow micro-aim (<0.12 dp/ms): ~0.82x base for 1:1 sniper accuracy on small UI targets
 *  - Normal thumb sweep (~0.45 dp/ms): ~3.4x for effortless half-screen travel
 *  - Brisk flick (~0.9+ dp/ms): up to ~5.6x so one half-screen thumb sweep reaches far corners
 */
final class PointerMotion {
    private float x, y, restX, restY, speed;
    private long time;
    private boolean tracking;
    int dx, dy;

    void reset(float x, float y, long time) {
        this.x = x;
        this.y = y;
        this.time = time;
        tracking = false;
        speed = restX = restY = 0;
        dx = dy = 0;
    }

    long time() { return time; }

    float distanceTo(float nextX, float nextY) {
        return (float) Math.hypot(nextX - x, nextY - y);
    }

    // Until movement is deliberate, keep a tap on its original target.
    boolean touch(float nextX, float nextY, long now, float density, float gain, boolean linear,
                  boolean protectTap) {
        if (!tracking && protectTap && distanceTo(nextX, nextY) <= density * (linear ? 1f : 1.8f)) {
            dx = dy = 0;
            return false;
        }
        tracking = true;
        sample(nextX, nextY, now, density, gain, linear);
        return true;
    }

    void sample(float nextX, float nextY, long now, float density, float gain, boolean linear) {
        float mx = (nextX - x) / density, my = (nextY - y) / density;
        long dt = Math.max(1, now - time);
        if (dt > 48) speed = 0;
        float velocity = (float) Math.hypot(mx, my) / dt;
        // Fast rise (5ms) so brisk thumb flicks accelerate immediately; smooth 6ms decay on stop.
        float blend = dt / (dt + (velocity < speed ? 6f : 5f));
        speed += blend * (velocity - speed);
        float squared = speed * speed;
        float scale = gain * (linear ? 1.75f : 0.78f + 5.4f * squared / (squared + 0.22f));
        restX += mx * scale;
        restY += my * scale;
        dx = Math.round(restX);
        dy = Math.round(restY);
        restX -= dx;
        restY -= dy;
        x = nextX;
        y = nextY;
        time = now;
    }
}
