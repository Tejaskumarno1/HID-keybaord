package com.tejas.hidkeyboard;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.PathInterpolator;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/**
 * Calibrated velocity slider with floating hover/touch readout popover,
 * Signal Amber fill bar, molded 4dp-radius thumb cap, and endpoint captions.
 */
public class ZoneVelocitySliderView extends View {

    public interface OnDelayChangeListener {
        void onDelayChanged(int delayMs, boolean fromUser);
        void onDelayCommitted(int delayMs);
    }

    private final Paint trackBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint popBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint popBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint popTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint captionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF rect = new RectF();
    private final PathInterpolator easeOut = new PathInterpolator(0.22f, 1f, 0.36f, 1f);

    private int delayMs = 45;
    private float activeProgress = 0f; // 0 = idle, 1 = hovered/scrubbing
    private ValueAnimator popAnimator;
    private final Runnable hidePopRunnable = () -> animatePopover(0f);
    private OnDelayChangeListener listener;

    public ZoneVelocitySliderView(Context context) {
        super(context);
        init(context);
    }

    public ZoneVelocitySliderView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ZoneVelocitySliderView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL);

        trackBgPaint.setStyle(Paint.Style.FILL);
        trackBorderPaint.setStyle(Paint.Style.STROKE);
        trackBorderPaint.setStrokeWidth(dp(1f));

        fillPaint.setStyle(Paint.Style.FILL);

        thumbPaint.setStyle(Paint.Style.FILL);
        thumbBorderPaint.setStyle(Paint.Style.STROKE);
        thumbBorderPaint.setStrokeWidth(dp(1.2f));

        popBgPaint.setStyle(Paint.Style.FILL);
        popBorderPaint.setStyle(Paint.Style.STROKE);
        popBorderPaint.setStrokeWidth(dp(1f));

        popTextPaint.setTypeface(mono);
        popTextPaint.setTextSize(sp(11.5f));
        popTextPaint.setTextAlign(Paint.Align.CENTER);
        popTextPaint.setFontFeatureSettings("tnum");

        captionPaint.setTypeface(mono);
        captionPaint.setTextSize(sp(11.5f));
        captionPaint.setFontFeatureSettings("tnum");

        setClickable(true);
        setFocusable(true);
        refreshColors(context);
    }

    public void refreshColors(Context context) {
        trackBgPaint.setColor(ContextCompat.getColor(context, R.color.g_raised));
        trackBorderPaint.setColor(ContextCompat.getColor(context, R.color.g_hairline));
        fillPaint.setColor(ContextCompat.getColor(context, R.color.g_accent));
        thumbPaint.setColor(ContextCompat.getColor(context, R.color.g_accent));
        thumbBorderPaint.setColor(ContextCompat.getColor(context, R.color.g_thumb_border));
        popBgPaint.setColor(ContextCompat.getColor(context, R.color.g_active));
        popBorderPaint.setColor(ContextCompat.getColor(context, R.color.g_hairline_active));
        popTextPaint.setColor(ContextCompat.getColor(context, R.color.g_text_primary));
        captionPaint.setColor(ContextCompat.getColor(context, R.color.g_text_muted));
        invalidate();
    }

    public void setOnDelayChangeListener(OnDelayChangeListener listener) {
        this.listener = listener;
    }

    public int getDelayMs() {
        return delayMs;
    }

    public void setDelayMs(int value, boolean showPopoverBriefly) {
        int clamped = Math.max(5, Math.min(200, Math.round(value / 5f) * 5));
        this.delayMs = clamped;
        if (showPopoverBriefly) {
            removeCallbacks(hidePopRunnable);
            animatePopover(1f);
            postDelayed(hidePopRunnable, 900);
        }
        invalidate();
    }

    private void animatePopover(float target) {
        if (popAnimator != null) popAnimator.cancel();
        popAnimator = ValueAnimator.ofFloat(activeProgress, target);
        popAnimator.setDuration(160);
        popAnimator.setInterpolator(easeOut);
        popAnimator.addUpdateListener(a -> {
            activeProgress = (float) a.getAnimatedValue();
            invalidate();
        });
        popAnimator.start();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredH = Math.round(dp(66f));
        int h = resolveSize(desiredH, heightMeasureSpec);
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), h);
    }

    @Override
    public boolean onHoverEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_HOVER_ENTER || action == MotionEvent.ACTION_HOVER_MOVE) {
            removeCallbacks(hidePopRunnable);
            animatePopover(1f);
        } else if (action == MotionEvent.ACTION_HOVER_EXIT) {
            animatePopover(0f);
        }
        return super.onHoverEvent(event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                removeCallbacks(hidePopRunnable);
                animatePopover(1f);
                updateFromTouchX(event.getX(), true);
                return true;
            case MotionEvent.ACTION_MOVE:
                updateFromTouchX(event.getX(), true);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                updateFromTouchX(event.getX(), true);
                if (listener != null) listener.onDelayCommitted(delayMs);
                postDelayed(hidePopRunnable, 650);
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void updateFromTouchX(float x, boolean fromUser) {
        float padX = dp(10f);
        float usableW = Math.max(1f, getWidth() - padX * 2f);
        float frac = Math.max(0f, Math.min(1f, (x - padX) / usableW));
        int raw = Math.round(5f + frac * 195f);
        int stepped = Math.max(5, Math.min(200, Math.round(raw / 5f) * 5));
        if (stepped != delayMs) {
            delayMs = stepped;
            if (listener != null) listener.onDelayChanged(delayMs, fromUser);
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        if (w <= 0) return;

        float padX = dp(10f);
        float trackLeft = padX;
        float trackRight = w - padX;
        float trackW = Math.max(1f, trackRight - trackLeft);
        float trackCenterY = dp(35f);
        float trackH = dp(12f);
        float fillH = dp(6f);

        float frac = (delayMs - 5f) / 195f;
        float thumbX = trackLeft + frac * trackW;

        // 1. Recessed 12dp track container (6dp radius)
        rect.set(trackLeft, trackCenterY - trackH * 0.5f, trackRight, trackCenterY + trackH * 0.5f);
        canvas.drawRoundRect(rect, dp(6f), dp(6f), trackBgPaint);
        canvas.drawRoundRect(rect, dp(6f), dp(6f), trackBorderPaint);

        // 2. Signal Amber inner fill bar (6dp tall, 2dp inner margin)
        float fillLeft = trackLeft + dp(2f);
        float fillRight = Math.max(fillLeft + dp(6f), Math.min(trackRight - dp(2f), thumbX));
        rect.set(fillLeft, trackCenterY - fillH * 0.5f, fillRight, trackCenterY + fillH * 0.5f);
        canvas.drawRoundRect(rect, dp(3f), dp(3f), fillPaint);

        // 3. Molded 16dp x 16dp (4dp radius) Signal Amber thumb cap (1.12x on hover/scrub)
        float scale = 1f + 0.12f * activeProgress;
        float halfThumb = dp(8f) * scale;
        rect.set(thumbX - halfThumb, trackCenterY - halfThumb, thumbX + halfThumb, trackCenterY + halfThumb);
        canvas.drawRoundRect(rect, dp(4f), dp(4f), thumbPaint);
        canvas.drawRoundRect(rect, dp(4f), dp(4f), thumbBorderPaint);

        // 4. Bottom tabular endpoint labels
        float captionY = dp(59f);
        captionPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("5ms max", trackLeft, captionY, captionPaint);
        captionPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText("200ms BIOS", trackRight, captionY, captionPaint);

        // 5. Floating hover/scrub readout popover above thumb ("45ms · 22 CPS")
        if (activeProgress > 0.01f) {
            int cps = Math.max(5, (int) Math.floor(1000.0 / delayMs));
            String label = delayMs + "ms · " + cps + " CPS";
            float textW = popTextPaint.measureText(label);
            float pillW = textW + dp(18f);
            float pillH = dp(22f);
            float riseOffset = (1f - activeProgress) * dp(4f);
            float pillTop = dp(1f) + riseOffset;
            float pillBottom = pillTop + pillH;
            float pillLeft = Math.max(dp(2f), Math.min(w - pillW - dp(2f), thumbX - pillW * 0.5f));
            float pillRight = pillLeft + pillW;

            int alpha = Math.round(255 * activeProgress);
            int prevBgA = popBgPaint.getAlpha();
            int prevBdA = popBorderPaint.getAlpha();
            int prevTxA = popTextPaint.getAlpha();
            popBgPaint.setAlpha(alpha);
            popBorderPaint.setAlpha(alpha);
            popTextPaint.setAlpha(alpha);

            rect.set(pillLeft, pillTop, pillRight, pillBottom);
            canvas.drawRoundRect(rect, dp(6f), dp(6f), popBgPaint);
            canvas.drawRoundRect(rect, dp(6f), dp(6f), popBorderPaint);

            Paint.FontMetrics fm = popTextPaint.getFontMetrics();
            float textBaseY = rect.centerY() - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(label, rect.centerX(), textBaseY, popTextPaint);

            popBgPaint.setAlpha(prevBgA);
            popBorderPaint.setAlpha(prevBdA);
            popTextPaint.setAlpha(prevTxA);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(hidePopRunnable);
        if (popAnimator != null) {
            popAnimator.cancel();
            popAnimator = null;
        }
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
    }
}
