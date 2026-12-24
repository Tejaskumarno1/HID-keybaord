package com.tejas.hidkeyboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.content.ContextCompat;

/**
 * Calibrated multi-touch trackpad surface with full multi-gesture support:
 *  - 1-finger drag -> Relative cursor movement (with configurable gain)
 *  - 1-finger tap  -> Left click (toggleable)
 *  - 2-finger tap  -> Right click (toggleable)
 *  - 2-finger drag -> Vertical & horizontal scroll (configurable Natural Scroll & scroll speed)
 *  - 2-finger pinch -> Zoom in / Zoom out (toggleable)
 *  - 3-finger tap  -> Middle click (toggleable)
 *  - 3-finger swipe Up / Down / Left / Right -> Mission Control / Desktop / Spaces (toggleable)
 */
public class TrackpadSurfaceView extends View {

    public interface TrackpadListener {
        void onCursorMove(int dx, int dy);
        void onLeftTapClick();
        void onRightTapClick();
        void onMiddleTapClick();
        void onScroll(int wheelH, int wheelV);
        void onPinchZoom(boolean zoomIn);
        void onThreeFingerSwipe(int dir); // 0=UP, 1=DOWN, 2=LEFT, 3=RIGHT
    }

    public static final int SWIPE_UP = 0;
    public static final int SWIPE_DOWN = 1;
    public static final int SWIPE_LEFT = 2;
    public static final int SWIPE_RIGHT = 3;

    private TrackpadListener listener;
    private float pointerGain = 1.5f;
    private float scrollSpeed = 1.5f;
    private boolean naturalScroll = true;
    private boolean tapToClickEnabled = true;
    private boolean twoFingerRightClickEnabled = true;
    private boolean pinchZoomEnabled = true;
    private boolean threeFingerGesturesEnabled = true;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint reticleRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint reticleCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();

    private float dp;
    private float touchX = -1f;
    private float touchY = -1f;
    private boolean touching = false;

    private float lastX = 0f;
    private float lastY = 0f;
    private float downX = 0f;
    private float downY = 0f;
    private long downTimeMs = 0L;
    private int maxPointers = 0;
    private boolean movedEnough = false;

    private float twoFingerLastX = 0f;
    private float twoFingerLastY = 0f;
    private float twoFingerLastSpan = 0f;
    private float threeFingerStartX = 0f;
    private float threeFingerStartY = 0f;
    private boolean threeFingerTriggered = false;

    private float scrollAccumX = 0f;
    private float scrollAccumY = 0f;
    private float pinchAccum = 0f;

    private String telemetryText = "1F: move/tap · 2F: right/scroll/pinch · 3F: swipe";

    public TrackpadSurfaceView(Context context) {
        super(context);
        init(context);
    }

    public TrackpadSurfaceView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public TrackpadSurfaceView(Context context, AttributeSet attrs, int defStyleAttr) {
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

        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(ContextCompat.getColor(context, R.color.g_hairline_strong));

        int amber = ContextCompat.getColor(context, R.color.g_accent);
        reticleRingPaint.setStyle(Paint.Style.STROKE);
        reticleRingPaint.setStrokeWidth(1.5f * dp);
        reticleRingPaint.setColor(amber);

        reticleCorePaint.setStyle(Paint.Style.FILL);
        reticleCorePaint.setColor(amber);

        hintPaint.setColor(ContextCompat.getColor(context, R.color.g_text_muted));
        hintPaint.setTextSize(10f * dp);
        hintPaint.setTypeface(android.graphics.Typeface.MONOSPACE);
    }

    public void setTrackpadListener(TrackpadListener listener) { this.listener = listener; }
    public void setPointerGain(float gain) { this.pointerGain = Math.max(0.5f, Math.min(3.5f, gain)); }
    public void setScrollSpeed(float speed) { this.scrollSpeed = Math.max(0.5f, Math.min(4.0f, speed)); }
    public void setNaturalScroll(boolean natural) { this.naturalScroll = natural; }
    public void setTapToClickEnabled(boolean enabled) { this.tapToClickEnabled = enabled; }
    public void setTwoFingerRightClickEnabled(boolean enabled) { this.twoFingerRightClickEnabled = enabled; }
    public void setPinchZoomEnabled(boolean enabled) { this.pinchZoomEnabled = enabled; }
    public void setThreeFingerGesturesEnabled(boolean enabled) { this.threeFingerGesturesEnabled = enabled; }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float r = 10f * dp;
        bounds.set(0.5f * dp, 0.5f * dp, getWidth() - 0.5f * dp, getHeight() - 0.5f * dp);
        canvas.drawRoundRect(bounds, r, r, bgPaint);
        canvas.drawRoundRect(bounds, r, r, borderPaint);

        float step = 20f * dp;
        float dotR = 1f * dp;
        for (float x = step; x < getWidth() - step / 2f; x += step) {
            for (float y = step; y < getHeight() - step / 2f; y += step) {
                canvas.drawCircle(x, y, dotR, dotPaint);
            }
        }

        float rx = (touchX >= 0f) ? touchX : getWidth() / 2f;
        float ry = (touchY >= 0f) ? touchY : getHeight() / 2f;
        float outerR = touching ? (maxPointers >= 3 ? 24f : maxPointers == 2 ? 20f : 17f) * dp : 14f * dp;
        reticleRingPaint.setAlpha(touching ? 235 : 130);
        reticleCorePaint.setAlpha(touching ? 255 : 165);
        canvas.drawCircle(rx, ry, outerR, reticleRingPaint);
        canvas.drawCircle(rx, ry, 3.5f * dp, reticleCorePaint);

        canvas.drawText(telemetryText, 10f * dp, getHeight() - 10f * dp, hintPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }

        int action = event.getActionMasked();
        int count = event.getPointerCount();

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                touching = true;
                maxPointers = 1;
                movedEnough = false;
                threeFingerTriggered = false;
                downTimeMs = System.currentTimeMillis();
                downX = lastX = touchX = event.getX();
                downY = lastY = touchY = event.getY();
                scrollAccumX = 0f;
                scrollAccumY = 0f;
                pinchAccum = 0f;
                invalidate();
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                if (count > maxPointers) maxPointers = count;
                if (count == 2) {
                    twoFingerLastX = (event.getX(0) + event.getX(1)) / 2f;
                    twoFingerLastY = (event.getY(0) + event.getY(1)) / 2f;
                    twoFingerLastSpan = distance(event.getX(0), event.getY(0), event.getX(1), event.getY(1));
                    touchX = twoFingerLastX;
                    touchY = twoFingerLastY;
                } else if (count >= 3) {
                    threeFingerStartX = (event.getX(0) + event.getX(1) + event.getX(2)) / 3f;
                    threeFingerStartY = (event.getY(0) + event.getY(1) + event.getY(2)) / 3f;
                    threeFingerTriggered = false;
                    touchX = threeFingerStartX;
                    touchY = threeFingerStartY;
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (count >= 3 && threeFingerGesturesEnabled) {
                    float cx = (event.getX(0) + event.getX(1) + event.getX(2)) / 3f;
                    float cy = (event.getY(0) + event.getY(1) + event.getY(2)) / 3f;
                    touchX = cx;
                    touchY = cy;
                    float dx3 = cx - threeFingerStartX;
                    float dy3 = cy - threeFingerStartY;
                    float thresh = 42f * dp;
                    if (!threeFingerTriggered && (Math.abs(dx3) > thresh || Math.abs(dy3) > thresh)) {
                        threeFingerTriggered = true;
                        movedEnough = true;
                        if (listener != null) {
                            if (Math.abs(dy3) >= Math.abs(dx3)) {
                                int dir = dy3 < 0 ? SWIPE_UP : SWIPE_DOWN;
                                listener.onThreeFingerSwipe(dir);
                                telemetryText = dir == SWIPE_UP ? "3F Swipe Up" : "3F Swipe Down";
                            } else {
                                int dir = dx3 < 0 ? SWIPE_LEFT : SWIPE_RIGHT;
                                listener.onThreeFingerSwipe(dir);
                                telemetryText = dir == SWIPE_LEFT ? "3F Swipe Left" : "3F Swipe Right";
                            }
                        }
                    }
                } else if (count == 2 && maxPointers == 2) {
                    float cx = (event.getX(0) + event.getX(1)) / 2f;
                    float cy = (event.getY(0) + event.getY(1)) / 2f;
                    float span = distance(event.getX(0), event.getY(0), event.getX(1), event.getY(1));

                    float dSpan = span - twoFingerLastSpan;
                    float dcx = cx - twoFingerLastX;
                    float dcy = cy - twoFingerLastY;
                    twoFingerLastX = touchX = cx;
                    twoFingerLastY = touchY = cy;
                    twoFingerLastSpan = span;

                    if (Math.abs(dSpan) > 4f * dp || Math.hypot(dcx, dcy) > 5f * dp) {
                        movedEnough = true;
                    }

                    if (pinchZoomEnabled && Math.abs(dSpan) > Math.hypot(dcx, dcy) * 0.9f) {
                        pinchAccum += dSpan;
                        float pinchThreshold = 34f * dp;
                        if (Math.abs(pinchAccum) >= pinchThreshold && listener != null) {
                            boolean zoomIn = pinchAccum > 0f;
                            listener.onPinchZoom(zoomIn);
                            telemetryText = zoomIn ? "2F Pinch: Zoom in" : "2F Pinch: Zoom out";
                            pinchAccum = 0f;
                        }
                    } else {
                        scrollAccumX += dcx * scrollSpeed;
                        scrollAccumY += dcy * scrollSpeed;
                        float scrollStep = 18f * dp;
                        int wh = 0;
                        int wv = 0;
                        if (Math.abs(scrollAccumY) >= scrollStep) {
                            int ticks = (int) (scrollAccumY / scrollStep);
                            scrollAccumY -= ticks * scrollStep;
                            wv = naturalScroll ? ticks : -ticks;
                        }
                        if (Math.abs(scrollAccumX) >= scrollStep) {
                            int ticks = (int) (scrollAccumX / scrollStep);
                            scrollAccumX -= ticks * scrollStep;
                            wh = naturalScroll ? -ticks : ticks;
                        }
                        if ((wh != 0 || wv != 0) && listener != null) {
                            listener.onScroll(wh, wv);
                            telemetryText = String.format("2F Scroll V:%+d H:%+d", wv, wh);
                        }
                    }
                } else if (count == 1 && maxPointers == 1) {
                    float x = event.getX();
                    float y = event.getY();
                    float rawDx = x - lastX;
                    float rawDy = y - lastY;
                    lastX = touchX = x;
                    lastY = touchY = y;

                    if (Math.hypot(x - downX, y - downY) > 7f * dp) {
                        movedEnough = true;
                    }

                    float speed = (float) Math.hypot(rawDx, rawDy) / dp;
                    float accel = speed > 14f ? 1.45f : (speed > 6f ? 1.15f : 0.95f);
                    int dx = Math.round((rawDx / dp) * pointerGain * accel * 1.6f);
                    int dy = Math.round((rawDy / dp) * pointerGain * accel * 1.6f);

                    if ((dx != 0 || dy != 0) && listener != null) {
                        listener.onCursorMove(dx, dy);
                        telemetryText = String.format("dx:%+d  dy:%+d", dx, dy);
                    }
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                touching = false;
                long elapsed = System.currentTimeMillis() - downTimeMs;
                if (!movedEnough && elapsed < 260 && listener != null) {
                    if (maxPointers >= 3 && threeFingerGesturesEnabled) {
                        listener.onMiddleTapClick();
                        telemetryText = "3F Tap: Middle click";
                    } else if (maxPointers == 2 && twoFingerRightClickEnabled) {
                        listener.onRightTapClick();
                        telemetryText = "2F Tap: Right click";
                    } else if (maxPointers == 1 && tapToClickEnabled) {
                        listener.onLeftTapClick();
                        telemetryText = "1F Tap: Left click";
                    }
                }
                invalidate();
                return true;
        }
        return super.onTouchEvent(event);
    }

    private float distance(float x0, float y0, float x1, float y1) {
        return (float) Math.hypot(x1 - x0, y1 - y0);
    }
}
