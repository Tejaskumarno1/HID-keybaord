package com.tejas.hidkeyboard;

/**
 * One-Euro adaptive low-pass filter for IMU gyroscope air-mouse smoothing.
 * Eliminates micro-tremor jitter at low angular velocity while preserving
 * snappy zero-lag response during fast pointer flicks.
 */
public class OneEuroFilter {
    private final float minCutoff;
    private final float beta;
    private final float dCutoff;

    private boolean initialized = false;
    private float xPrev = 0f;
    private float dxPrev = 0f;
    private long lastTimeNs = 0L;

    public OneEuroFilter(float minCutoff, float beta, float dCutoff) {
        this.minCutoff = minCutoff;
        this.beta = beta;
        this.dCutoff = dCutoff;
    }

    public void reset() {
        initialized = false;
        xPrev = 0f;
        dxPrev = 0f;
        lastTimeNs = 0L;
    }

    public float filter(float x, long timestampNs) {
        if (!initialized) {
            initialized = true;
            xPrev = x;
            dxPrev = 0f;
            lastTimeNs = timestampNs;
            return x;
        }

        float dt = (timestampNs - lastTimeNs) / 1_000_000_000f;
        if (dt <= 0.0001f || dt > 0.25f) {
            dt = 0.016f;
        }
        lastTimeNs = timestampNs;

        float dx = (x - xPrev) / dt;
        float aD = alpha(dCutoff, dt);
        float dxHat = aD * dx + (1f - aD) * dxPrev;

        float cutoff = minCutoff + beta * Math.abs(dxHat);
        float aX = alpha(cutoff, dt);
        float xHat = aX * x + (1f - aX) * xPrev;

        xPrev = xHat;
        dxPrev = dxHat;
        return xHat;
    }

    private float alpha(float cutoff, float dt) {
        float tau = 1f / (2f * (float) Math.PI * cutoff);
        return 1f / (1f + tau / dt);
    }
}
