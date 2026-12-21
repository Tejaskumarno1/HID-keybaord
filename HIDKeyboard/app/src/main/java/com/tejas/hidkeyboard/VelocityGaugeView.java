package com.tejas.hidkeyboard;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.PathInterpolator;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/**
 * Calibrated bench-instrument radial velocity gauge matching the unslop specification SVG (120x92).
 */
public class VelocityGaugeView extends View {

    private static final float SVG_W = 120f;
    private static final float SVG_H = 92f;
    private static final float ARC_START_DEG = 158.2f;
    private static final float ARC_SWEEP_MAX_DEG = 223.6f;
    private static final int[] TICK_ANGLES = {-120, -80, -40, 0, 40, 80, 120};

    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activeArcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hubPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcBounds = new RectF();
    private final PathInterpolator easeOut = new PathInterpolator(0.22f, 1f, 0.36f, 1f);

    private int targetDelayMs = 45;
    private float animatedDelayMs = 45f;
    private ValueAnimator animator;

    public VelocityGaugeView(Context context) {
        super(context);
        init(context);
    }

    public VelocityGaugeView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public VelocityGaugeView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);

        activeArcPaint.setStyle(Paint.Style.STROKE);
        activeArcPaint.setStrokeCap(Paint.Cap.ROUND);

        needlePaint.setStyle(Paint.Style.STROKE);
        needlePaint.setStrokeCap(Paint.Cap.ROUND);

        hubPaint.setStyle(Paint.Style.FILL);

        textPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFontFeatureSettings("tnum");

        refreshColors(context);
    }

    public void refreshColors(Context context) {
        int accent = ContextCompat.getColor(context, R.color.g_accent);
        int primary = ContextCompat.getColor(context, R.color.g_text_primary);
        int track = ContextCompat.getColor(context, R.color.g_track);
        int tick = ContextCompat.getColor(context, R.color.g_tick);

        tickPaint.setColor(tick);
        trackPaint.setColor(track);
        activeArcPaint.setColor(accent);
        needlePaint.setColor(accent);
        hubPaint.setColor(primary);
        textPaint.setColor(primary);
        invalidate();
    }

    public void setDelayMs(int delayMs, boolean animate) {
        int clamped = Math.max(5, Math.min(200, delayMs));
        targetDelayMs = clamped;
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        if (!animate) {
            animatedDelayMs = clamped;
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(animatedDelayMs, clamped);
        animator.setDuration(150);
        animator.setInterpolator(easeOut);
        animator.addUpdateListener(a -> {
            animatedDelayMs = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int vw = getWidth();
        int vh = getHeight();
        if (vw <= 0 || vh <= 0) return;

        float scale = Math.min(vw / SVG_W, vh / SVG_H);
        float offsetX = (vw - SVG_W * scale) * 0.5f;
        float offsetY = (vh - SVG_H * scale) * 0.5f;

        float cx = offsetX + 60f * scale;
        float cy = offsetY + 60f * scale;
        float radius = 46f * scale;

        tickPaint.setStrokeWidth(1.2f * scale);
        trackPaint.setStrokeWidth(6f * scale);
        activeArcPaint.setStrokeWidth(6f * scale);
        needlePaint.setStrokeWidth(2f * scale);
        textPaint.setTextSize(11.5f * scale);

        // 1. Calibration ticks around (60, 60)
        for (int deg : TICK_ANGLES) {
            canvas.save();
            canvas.rotate(deg, cx, cy);
            canvas.drawLine(cx, offsetY + 10f * scale, cx, offsetY + 14f * scale, tickPaint);
            canvas.restore();
        }

        // 2. Background & Signal Amber active arc
        arcBounds.set(cx - radius, cy - radius, cx + radius, cy + radius);
        canvas.drawArc(arcBounds, ARC_START_DEG, ARC_SWEEP_MAX_DEG, false, trackPaint);

        float velPct = Math.max(0f, Math.min(100f, ((205f - animatedDelayMs) / 200f) * 100f));
        float activeSweep = Math.max(11f, (velPct / 100f) * ARC_SWEEP_MAX_DEG);
        canvas.drawArc(arcBounds, ARC_START_DEG, activeSweep, false, activeArcPaint);

        // 3. Signal Amber needle + primary hub
        float needleDeg = -120f + (velPct / 100f) * 240f;
        canvas.save();
        canvas.rotate(needleDeg, cx, cy);
        canvas.drawLine(cx, cy + 4f * scale, cx, cy - 32f * scale, needlePaint);
        canvas.restore();
        canvas.drawCircle(cx, cy, 3.5f * scale, hubPaint);

        // 4. Tabular CPS readout
        int cps = Math.max(5, (int) Math.floor(1000.0 / Math.max(5.0, targetDelayMs)));
        canvas.drawText(cps + " CPS", cx, offsetY + 85f * scale, textPaint);
    }
}
