package com.tejas.hidkeyboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;

/**
 * Calibrated bench-instrument gyroscope horizon reticle showing live Yaw/Pitch vector
 * and Signal Amber clutch engagement status.
 */
public class GyroHorizonView extends View {

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint vectorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();

    private float dp;
    private float yawDeg = 0f;
    private float pitchDeg = 0f;
    private boolean clutchEngaged = false;

    public GyroHorizonView(Context context) {
        super(context);
        init(context);
    }

    public GyroHorizonView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public GyroHorizonView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        dp = context.getResources().getDisplayMetrics().density;

        bgPaint.setStyle(Paint.Style.FILL);
        bgPaint.setColor(ContextCompat.getColor(context, R.color.g_page));

        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(1f * dp);
        borderPaint.setColor(ContextCompat.getColor(context, R.color.g_hairline_strong));

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(1.2f * dp);
        ringPaint.setColor(ContextCompat.getColor(context, R.color.g_hairline_strong));

        innerRingPaint.setStyle(Paint.Style.STROKE);
        innerRingPaint.setStrokeWidth(1f * dp);
        innerRingPaint.setColor(ContextCompat.getColor(context, R.color.g_hairline_strong));
        innerRingPaint.setPathEffect(new DashPathEffect(new float[]{4f * dp, 4f * dp}, 0f));

        crossPaint.setStyle(Paint.Style.STROKE);
        crossPaint.setStrokeWidth(1f * dp);
        crossPaint.setColor(ContextCompat.getColor(context, R.color.g_hairline_strong));

        int amber = ContextCompat.getColor(context, R.color.g_accent);
        vectorPaint.setStyle(Paint.Style.STROKE);
        vectorPaint.setStrokeWidth(2f * dp);
        vectorPaint.setStrokeCap(Paint.Cap.ROUND);
        vectorPaint.setColor(amber);

        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(amber);

        centerPaint.setStyle(Paint.Style.FILL);
        centerPaint.setColor(ContextCompat.getColor(context, R.color.g_text_secondary));

        labelPaint.setTextSize(10.5f * dp);
        labelPaint.setTypeface(android.graphics.Typeface.MONOSPACE);
    }

    public void updateAttitude(float yawDeg, float pitchDeg, boolean clutchEngaged) {
        this.yawDeg = Math.max(-45f, Math.min(45f, yawDeg));
        this.pitchDeg = Math.max(-45f, Math.min(45f, pitchDeg));
        this.clutchEngaged = clutchEngaged;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float r = 10f * dp;
        bounds.set(0.5f * dp, 0.5f * dp, getWidth() - 0.5f * dp, getHeight() - 0.5f * dp);
        canvas.drawRoundRect(bounds, r, r, bgPaint);
        canvas.drawRoundRect(bounds, r, r, borderPaint);

        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float maxRadius = Math.min(getWidth(), getHeight()) * 0.38f;

        canvas.drawCircle(cx, cy, maxRadius, ringPaint);
        canvas.drawCircle(cx, cy, maxRadius * 0.52f, innerRingPaint);

        canvas.drawLine(cx - maxRadius * 1.25f, cy, cx + maxRadius * 1.25f, cy, crossPaint);
        canvas.drawLine(cx, cy - maxRadius * 1.15f, cx, cy + maxRadius * 1.15f, crossPaint);

        float vx = cx + (yawDeg / 45f) * maxRadius;
        float vy = cy - (pitchDeg / 45f) * maxRadius;

        vectorPaint.setAlpha(clutchEngaged ? 255 : 120);
        dotPaint.setAlpha(clutchEngaged ? 255 : 130);
        canvas.drawLine(cx, cy, vx, vy, vectorPaint);
        canvas.drawCircle(vx, vy, (clutchEngaged ? 5.5f : 4.2f) * dp, dotPaint);
        canvas.drawCircle(cx, cy, 2.5f * dp, centerPaint);

        labelPaint.setColor(ContextCompat.getColor(getContext(),
                clutchEngaged ? R.color.g_accent_ink : R.color.g_text_muted));
        String status = clutchEngaged ? "Clutch engaged" : "Hold below to steer";
        float tw = labelPaint.measureText(status);
        canvas.drawText(status, getWidth() - tw - 12f * dp, getHeight() - 10f * dp, labelPaint);
    }
}
