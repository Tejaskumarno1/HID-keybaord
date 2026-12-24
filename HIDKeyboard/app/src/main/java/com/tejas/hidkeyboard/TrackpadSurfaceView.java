package com.tejas.hidkeyboard;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.content.ContextCompat;

/**
 * Precision multi-touch laptop-grade trackpad surface (v2.9):
 *  - One-handed Thumb-Span acceleration curve (50% phone width reaches 100% laptop width in 1 stroke,
 *    while slow micro-moves remain 1:1 pixel-accurate)
 *  - Edge Auto-Glide (bezel assist): holding in the outer 12% rim glides continuously toward corners
 *  - 1F Tap-to-Click + Double-Tap-and-Hold (Tap-to-Drag)
 *  - 2F Right-Click, Smooth Momentum Scroll (V+H), and Pinch-to-Zoom
 *  - 3F Tap (Middle Click) & 3F Swipes (Task View / Mission Control / App Switch / Desktop)
 *  - 4F Tap (Action Center) & 4F Swipes (Virtual Desktops / Task View / Show Desktop)
 *  - Cached static dot-grid bitmap + zero-GC move path
 */
public class TrackpadSurfaceView extends View {

    public interface TrackpadListener {
        void onCursorMove(int dx, int dy);
        void onLeftTapClick();
        void onRightTapClick();
        void onMiddleTapClick();
        void onFourFingerTap();
        void onTapDragStateChanged(boolean dragging);
        void onScroll(int wheelH, int wheelV);
        void onPinchZoom(boolean zoomIn);
        void onThreeFingerSwipe(int dir); // 0=UP, 1=DOWN, 2=LEFT, 3=RIGHT
        void onFourFingerSwipe(int dir);  // 0=UP, 1=DOWN, 2=LEFT, 3=RIGHT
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
    private boolean tapToDragEnabled = true;
    private boolean edgeGlideEnabled = true;
    private boolean twoFingerRightClickEnabled = true;
    private boolean pinchZoomEnabled = true;
    private boolean threeFingerGesturesEnabled = true;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint reticleRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint reticleCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgeGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private Bitmap gridCacheBitmap;

    private float dp;
    private float touchX = -1f;
    private float touchY = -1f;
    private boolean touching = false;

    private float downX = 0f;
    private float downY = 0f;
    private long downTimeMs = 0L;
    private final PointerMotion pointer = new PointerMotion();
    private boolean linear;
    public void setLinear(boolean enabled) { linear = enabled; }
    private long lastTapUpTimeMs = 0L;
    private float lastTapUpX = 0f;
    private float lastTapUpY = 0f;
    private boolean tapDragActive = false;

    private int maxPointers = 0;
    private boolean movedEnough = false;

    // Sub-pixel remainders & EMA velocity smoothing (zero GC pauses during swipes)
    private long lastInvalidateMs = 0L;
    private long lastTelemetryMs = 0L;

    // Edge Auto-Glide state (outer 12% rim with smooth ramp-in)
    private float edgeGlideX = 0f; // -1..+1
    private float edgeGlideY = 0f; // -1..+1
    private boolean edgeGlidingNow = false;
    private long edgeGlideStartMs = 0L;
    private long tapPulseTimeMs = 0L;
    private float tapPulseX = -1f;
    private float tapPulseY = -1f;

    // Multi-finger state + 2-finger scroll momentum
    private float twoFingerLastX = 0f;
    private float twoFingerLastY = 0f;
    private float startSpan;
    private int twoFingerMode; // 0 undecided, 1 scroll, 2 pinch
    private final WheelMotion wheel = new WheelMotion();
    private boolean momentumEnabled = true;
    private float twoFingerLastSpan = 0f;
    private float multiFingerStartX = 0f;
    private float multiFingerStartY = 0f;
    private boolean multiFingerTriggered = false;

    private float scrollVelY = 0f;
    private float pinchAccum = 0f;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable inertiaRunnable = new Runnable() {
        @Override
        public void run() {
            if (touching || Math.abs(scrollVelY) < 0.35f) {
                scrollVelY = 0f;
                return;
            }
            int tick = (scrollVelY < 0 ? -1 : 1) * Math.round(Math.abs(scrollVelY));
            if (tick != 0 && listener != null) {
                listener.onScroll(0, naturalScroll ? tick : -tick);
            }
            scrollVelY *= 0.76f;
            uiHandler.postDelayed(this, 24);
        }
    };

    private final Runnable edgeGlideRunnable = new Runnable() {
        @Override
        public void run() {
            if (!touching || !edgeGlideEnabled || maxPointers != 1 || (!movedEnough && !tapDragActive)) {
                edgeGlidingNow = false;
                return;
            }
            if (Math.abs(edgeGlideX) > 0.05f || Math.abs(edgeGlideY) > 0.05f) {
                edgeGlidingNow = true;
                long heldMs = Math.max(0L, android.os.SystemClock.uptimeMillis() - edgeGlideStartMs);
                float ramp = Math.min(1f, 0.35f + (heldMs / 260f) * 0.65f);
                int gx = Math.round(edgeGlideX * 15f * pointerGain * ramp);
                int gy = Math.round(edgeGlideY * 15f * pointerGain * ramp);
                if ((gx != 0 || gy != 0) && listener != null) {
                    listener.onCursorMove(gx, gy);
                }
                uiHandler.postDelayed(this, 20);
            } else {
                edgeGlidingNow = false;
            }
        }
    };

    private String telemetryText = "1F: thumb-span/drag · 2F: scroll/pinch · 3F/4F: OS gestures";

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

        edgeGlowPaint.setStyle(Paint.Style.STROKE);
        edgeGlowPaint.setStrokeWidth(3f * dp);
        edgeGlowPaint.setColor(amber);
        edgeGlowPaint.setAlpha(185);

        hintPaint.setColor(ContextCompat.getColor(context, R.color.g_text_muted));
        hintPaint.setTextSize(10f * dp);
        hintPaint.setTypeface(android.graphics.Typeface.MONOSPACE);
    }

    public void setTrackpadListener(TrackpadListener listener) { this.listener = listener; }
    public void setPointerGain(float gain) {
        this.pointerGain = Math.max(0.5f, Math.min(5.0f, gain));
        invalidate();
    }
    public void setMomentumEnabled(boolean enabled) {
        momentumEnabled = enabled;
        if (!enabled) uiHandler.removeCallbacks(inertiaRunnable);
    }
    public void setScrollSpeed(float speed) { this.scrollSpeed = Math.max(0.5f, Math.min(4.0f, speed)); }
    public void setNaturalScroll(boolean natural) { this.naturalScroll = natural; }
    public void setTapToClickEnabled(boolean enabled) { this.tapToClickEnabled = enabled; }
    public void setTapToDragEnabled(boolean enabled) { this.tapToDragEnabled = enabled; }
    public void setEdgeGlideEnabled(boolean enabled) { this.edgeGlideEnabled = enabled; }
    public void setTwoFingerRightClickEnabled(boolean enabled) { this.twoFingerRightClickEnabled = enabled; }
    public void setPinchZoomEnabled(boolean enabled) { this.pinchZoomEnabled = enabled; }
    public void setThreeFingerGesturesEnabled(boolean enabled) { this.threeFingerGesturesEnabled = enabled; }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildGridCache(w, h);
    }

    private void rebuildGridCache(int w, int h) {
        if (gridCacheBitmap != null) {
            gridCacheBitmap.recycle();
            gridCacheBitmap = null;
        }
        if (w <= 0 || h <= 0) return;
        try {
            gridCacheBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(gridCacheBitmap);
            float r = 10f * dp;
            bounds.set(0.5f * dp, 0.5f * dp, w - 0.5f * dp, h - 0.5f * dp);
            c.drawRoundRect(bounds, r, r, bgPaint);
            c.drawRoundRect(bounds, r, r, borderPaint);

            float step = 20f * dp;
            float dotR = 1f * dp;
            for (float x = step; x < w - step / 2f; x += step) {
                for (float y = step; y < h - step / 2f; y += step) {
                    c.drawCircle(x, y, dotR, dotPaint);
                }
            }
            // Subtle center-split reference ticks (visual guide for half-screen thumb reach)
            float cx = w / 2f;
            float cy = h / 2f;
            int prevA = borderPaint.getAlpha();
            borderPaint.setAlpha(95);
            c.drawLine(cx, 6f * dp, cx, 14f * dp, borderPaint);
            c.drawLine(cx, h - 14f * dp, cx, h - 6f * dp, borderPaint);
            c.drawLine(cx - 8f * dp, cy, cx + 8f * dp, cy, borderPaint);
            c.drawLine(cx, cy - 8f * dp, cx, cy + 8f * dp, borderPaint);
            borderPaint.setAlpha(prevA);
        } catch (OutOfMemoryError ignored) {
            gridCacheBitmap = null;
        }
    }

    public void cancelGesture() {
        touching = edgeGlidingNow = false;
        lastTapUpTimeMs = 0;
        scrollVelY = 0f;
        uiHandler.removeCallbacks(inertiaRunnable);
        uiHandler.removeCallbacks(edgeGlideRunnable);
        if (tapDragActive && listener != null) {
            tapDragActive = false;
            listener.onTapDragStateChanged(false);
        }
        invalidate();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE && uiHandler != null) cancelGesture();
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelGesture();
        super.onDetachedFromWindow();
        if (gridCacheBitmap != null) {
            gridCacheBitmap.recycle();
            gridCacheBitmap = null;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (gridCacheBitmap == null && w > 0 && h > 0) {
            rebuildGridCache(w, h);
        }
        if (gridCacheBitmap != null && !gridCacheBitmap.isRecycled()) {
            canvas.drawBitmap(gridCacheBitmap, 0f, 0f, null);
        } else {
            float r = 10f * dp;
            bounds.set(0.5f * dp, 0.5f * dp, w - 0.5f * dp, h - 0.5f * dp);
            canvas.drawRoundRect(bounds, r, r, bgPaint);
            canvas.drawRoundRect(bounds, r, r, borderPaint);
        }

        // Edge Auto-Glide visual rim cue
        if (edgeGlidingNow && touching) {
            float inset = 2f * dp;
            if (edgeGlideX < -0.05f) canvas.drawLine(inset, 14f * dp, inset, h - 14f * dp, edgeGlowPaint);
            if (edgeGlideX > 0.05f) canvas.drawLine(w - inset, 14f * dp, w - inset, h - 14f * dp, edgeGlowPaint);
            if (edgeGlideY < -0.05f) canvas.drawLine(14f * dp, inset, w - 14f * dp, inset, edgeGlowPaint);
            if (edgeGlideY > 0.05f) canvas.drawLine(14f * dp, h - inset, w - 14f * dp, h - inset, edgeGlowPaint);
        }

        // Subtle tap-click confirmation pulse
        long pulseAge = android.os.SystemClock.uptimeMillis() - tapPulseTimeMs;
        if (tapPulseX >= 0f && pulseAge >= 0L && pulseAge < 180L) {
            float p = pulseAge / 180f;
            reticleRingPaint.setAlpha((int) (210 * (1f - p)));
            canvas.drawCircle(tapPulseX, tapPulseY, (12f + 22f * p) * dp, reticleRingPaint);
            postInvalidateOnAnimation();
        }

        float rx = (touchX >= 0f) ? touchX : w / 2f;
        float ry = (touchY >= 0f) ? touchY : h / 2f;
        float outerR = touching
                ? (maxPointers >= 4 ? 28f : maxPointers == 3 ? 24f : maxPointers == 2 ? 20f : tapDragActive ? 21f : 17f) * dp
                : 14f * dp;
        reticleRingPaint.setAlpha(touching ? 235 : 130);
        reticleCorePaint.setAlpha(touching ? 255 : 165);
        canvas.drawCircle(rx, ry, outerR, reticleRingPaint);
        canvas.drawCircle(rx, ry, (tapDragActive ? 5.5f : 3.5f) * dp, reticleCorePaint);

        canvas.drawText(telemetryText, 10f * dp, h - 10f * dp, hintPaint);
        String speedBadge = String.format(java.util.Locale.US, "%.1fx · %s", pointerGain, linear ? "Linear" : "Accel");
        float bw = hintPaint.measureText(speedBadge);
        canvas.drawText(speedBadge, w - bw - 10f * dp, h - 10f * dp, hintPaint);
    }

    private void updateEdgeGlideVector(float x, float y) {
        if (!edgeGlideEnabled || getWidth() <= 0 || getHeight() <= 0) {
            edgeGlideX = 0f;
            edgeGlideY = 0f;
            return;
        }
        float rimX = Math.max(22f * dp, getWidth() * 0.12f);
        float rimY = Math.max(20f * dp, getHeight() * 0.12f);
        float gx = 0f;
        float gy = 0f;
        if (x < rimX) gx = -((rimX - x) / rimX);
        else if (x > getWidth() - rimX) gx = (x - (getWidth() - rimX)) / rimX;
        if (y < rimY) gy = -((rimY - y) / rimY);
        else if (y > getHeight() - rimY) gy = (y - (getHeight() - rimY)) / rimY;

        edgeGlideX = Math.max(-1f, Math.min(1f, gx));
        edgeGlideY = Math.max(-1f, Math.min(1f, gy));

        boolean inRim = (Math.abs(edgeGlideX) > 0.05f || Math.abs(edgeGlideY) > 0.05f);
        if (inRim && !edgeGlidingNow && (movedEnough || tapDragActive)) {
            edgeGlidingNow = true;
            edgeGlideStartMs = android.os.SystemClock.uptimeMillis();
            telemetryText = "Edge glide";
            uiHandler.removeCallbacks(edgeGlideRunnable);
            uiHandler.postDelayed(edgeGlideRunnable, 75);
        } else if (!inRim) {
            edgeGlidingNow = false;
            uiHandler.removeCallbacks(edgeGlideRunnable);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }

        int action = event.getActionMasked();
        int count = event.getPointerCount();
        long nowMs = event.getEventTime();
        if (!touching && action != MotionEvent.ACTION_DOWN) return true;

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                requestUnbufferedDispatch(event);
                uiHandler.removeCallbacks(inertiaRunnable);
                uiHandler.removeCallbacks(edgeGlideRunnable);
                scrollVelY = 0f;
                edgeGlideX = 0f;
                edgeGlideY = 0f;
                edgeGlidingNow = false;
                touching = true;
                maxPointers = 1;
                movedEnough = false;
                multiFingerTriggered = false;
                downTimeMs = nowMs;
                downX = touchX = event.getX();
                downY = touchY = event.getY();
                pointer.reset(downX, downY, nowMs);
                wheel.reset(nowMs);
                pinchAccum = 0f;

                // Double-tap-and-hold -> Laptop-style Tap-to-Drag (holds LMB until finger lifts)
                if (lastTapUpTimeMs > 0 && tapToDragEnabled && tapToClickEnabled
                        && (nowMs - lastTapUpTimeMs) < 230L
                        && Math.hypot(downX - lastTapUpX, downY - lastTapUpY) < 28f * dp) {
                    lastTapUpTimeMs = 0;
                    tapDragActive = true;
                    movedEnough = true;
                    telemetryText = "Tap-Drag (LMB held)";
                    if (listener != null) listener.onTapDragStateChanged(true);
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                uiHandler.removeCallbacks(edgeGlideRunnable);
                edgeGlidingNow = false;
                if (tapDragActive) {
                    tapDragActive = false;
                    if (listener != null) listener.onTapDragStateChanged(false);
                }
                lastTapUpTimeMs = 0;
                if (count > maxPointers) maxPointers = count;
                if (count == 2) {
                    twoFingerLastX = (event.getX(0) + event.getX(1)) / 2f;
                    twoFingerLastY = (event.getY(0) + event.getY(1)) / 2f;
                    twoFingerLastSpan = distance(event.getX(0), event.getY(0), event.getX(1), event.getY(1));
                    startSpan = twoFingerLastSpan;
                    twoFingerMode = 0;
                    wheel.reset(nowMs);
                    multiFingerStartX = twoFingerLastX;
                    multiFingerStartY = twoFingerLastY;
                    touchX = twoFingerLastX;
                    touchY = twoFingerLastY;
                } else if (count >= 3) {
                    float sx = 0f, sy = 0f;
                    int n = Math.min(count, 4);
                    for (int i = 0; i < n; i++) {
                        sx += event.getX(i);
                        sy += event.getY(i);
                    }
                    multiFingerStartX = touchX = sx / n;
                    multiFingerStartY = touchY = sy / n;
                    multiFingerTriggered = false;
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (count >= 4 && threeFingerGesturesEnabled) {
                    float cx = (event.getX(0) + event.getX(1) + event.getX(2) + event.getX(3)) / 4f;
                    float cy = (event.getY(0) + event.getY(1) + event.getY(2) + event.getY(3)) / 4f;
                    touchX = cx;
                    touchY = cy;
                    float dx4 = cx - multiFingerStartX;
                    float dy4 = cy - multiFingerStartY;
                    if (Math.hypot(dx4, dy4) > 6f * dp) movedEnough = true;
                    float thresh = 36f * dp;
                    if (!multiFingerTriggered && (Math.abs(dx4) > thresh || Math.abs(dy4) > thresh)) {
                        multiFingerTriggered = true;
                        movedEnough = true;
                        if (listener != null) {
                            if (Math.abs(dy4) >= Math.abs(dx4)) {
                                int dir = dy4 < 0 ? SWIPE_UP : SWIPE_DOWN;
                                listener.onFourFingerSwipe(dir);
                                telemetryText = dir == SWIPE_UP ? "4F Swipe Up" : "4F Swipe Down";
                            } else {
                                int dir = dx4 < 0 ? SWIPE_LEFT : SWIPE_RIGHT;
                                listener.onFourFingerSwipe(dir);
                                telemetryText = dir == SWIPE_LEFT ? "4F Swipe Left" : "4F Swipe Right";
                            }
                        }
                    }
                } else if (count == 3 && maxPointers == 3 && threeFingerGesturesEnabled) {
                    float cx = (event.getX(0) + event.getX(1) + event.getX(2)) / 3f;
                    float cy = (event.getY(0) + event.getY(1) + event.getY(2)) / 3f;
                    touchX = cx;
                    touchY = cy;
                    float dx3 = cx - multiFingerStartX;
                    float dy3 = cy - multiFingerStartY;
                    if (Math.hypot(dx3, dy3) > 6f * dp) movedEnough = true;
                    float thresh = 38f * dp;
                    if (!multiFingerTriggered && (Math.abs(dx3) > thresh || Math.abs(dy3) > thresh)) {
                        multiFingerTriggered = true;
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
                    if (twoFingerMode == 0) {
                        float travel = (float) Math.hypot(cx - multiFingerStartX, cy - multiFingerStartY);
                        float spread = Math.abs(span - startSpan);
                        if (pinchZoomEnabled && spread > 7f * dp && spread > travel * 1.4f) {
                            twoFingerMode = 2;
                        } else if (travel > 4f * dp) {
                            twoFingerMode = 1;
                        } else {
                            if (spread > 7f * dp) movedEnough = true;
                            return true;
                        }
                        movedEnough = true;
                    }
                    twoFingerLastX = touchX = cx;
                    twoFingerLastY = touchY = cy;
                    twoFingerLastSpan = span;

                    if (twoFingerMode == 2) {
                        pinchAccum += dSpan;
                        float pinchThreshold = 34f * dp;
                        if (Math.abs(pinchAccum) >= pinchThreshold && listener != null) {
                            boolean zoomIn = pinchAccum > 0f;
                            listener.onPinchZoom(zoomIn);
                            telemetryText = zoomIn ? "2F Pinch: Zoom in" : "2F Pinch: Zoom out";
                            pinchAccum = 0f;
                        }
                    } else {
                        wheel.sample(dcx / dp, dcy / dp, scrollSpeed, nowMs);
                        int wh = naturalScroll ? -wheel.horizontal : wheel.horizontal;
                        int wv = naturalScroll ? wheel.vertical : -wheel.vertical;
                        if ((wh != 0 || wv != 0) && listener != null) {
                            listener.onScroll(wh, wv);
                            telemetryText = "2F Scroll V:" + wv + " H:" + wh;
                        }
                    }
                } else if (count == 1 && maxPointers == 1) {
                    float x = event.getX();
                    float y = event.getY();
                    touchX = x;
                    touchY = y;
                    int dx = 0, dy = 0;
                    // Keep the path of a batched reversal without emitting a burst of reports.
                    int history = event.getHistorySize();
                    for (int i = 0; i <= history; i++) {
                        float px = i == history ? x : event.getHistoricalX(i);
                        float py = i == history ? y : event.getHistoricalY(i);
                        long time = i == history ? nowMs : event.getHistoricalEventTime(i);
                        if (pointer.touch(px, py, time, dp, pointerGain, linear,
                                tapToClickEnabled && !tapDragActive)) movedEnough = true;
                        dx += pointer.dx;
                        dy += pointer.dy;
                    }
                    if ((dx != 0 || dy != 0) && listener != null) {
                        listener.onCursorMove(dx, dy);
                        if (nowMs - lastTelemetryMs >= 100L) {
                            lastTelemetryMs = nowMs;
                            telemetryText = (tapDragActive ? "Drag " : "") + "dx:" + dx + "  dy:" + dy;
                        }
                    }
                    updateEdgeGlideVector(x, y);
                }

                // Throttle reticle Canvas redraws to ~80fps so UI thread never steals CPU from touch dispatch
                if (nowMs - lastInvalidateMs >= 12L) {
                    lastInvalidateMs = nowMs;
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (maxPointers == 1 && pointer.touch(event.getX(), event.getY(), nowMs, dp,
                        pointerGain, linear, tapToClickEnabled && !tapDragActive)) {
                    movedEnough = true;
                    if (listener != null && (pointer.dx != 0 || pointer.dy != 0)) {
                        listener.onCursorMove(pointer.dx, pointer.dy);
                    }
                }
                // Fall through for shared cleanup. Cancellation never generates a click.
            case MotionEvent.ACTION_CANCEL:
                touching = false;
                edgeGlidingNow = false;
                edgeGlideX = 0f;
                edgeGlideY = 0f;
                uiHandler.removeCallbacks(edgeGlideRunnable);

                if (tapDragActive) {
                    tapDragActive = false;
                    if (listener != null) listener.onTapDragStateChanged(false);
                    telemetryText = "Tap-Drag released";
                    invalidate();
                    return true;
                }

                if (action == MotionEvent.ACTION_CANCEL) {
                    lastTapUpTimeMs = 0;
                    invalidate();
                    return true;
                }
                long elapsed = nowMs - downTimeMs;
                if (!movedEnough && elapsed < 250 && listener != null) {
                    tapPulseTimeMs = android.os.SystemClock.uptimeMillis();
                    tapPulseX = touchX;
                    tapPulseY = touchY;
                    if (maxPointers >= 4 && threeFingerGesturesEnabled) {
                        listener.onFourFingerTap();
                        telemetryText = "4F Tap: Action / Notify";
                    } else if (maxPointers == 3 && threeFingerGesturesEnabled) {
                        listener.onMiddleTapClick();
                        telemetryText = "3F Tap: Middle click";
                    } else if (maxPointers == 2 && twoFingerRightClickEnabled) {
                        listener.onRightTapClick();
                        telemetryText = "2F Tap: Right click";
                    } else if (maxPointers == 1 && tapToClickEnabled) {
                        lastTapUpTimeMs = nowMs;
                        lastTapUpX = event.getX();
                        lastTapUpY = event.getY();
                        listener.onLeftTapClick();
                        telemetryText = "1F Tap: Left click";
                    }
                } else if (momentumEnabled && maxPointers == 2 && twoFingerMode == 1) {
                    scrollVelY = wheel.momentum(nowMs);
                    if (scrollVelY != 0) uiHandler.postDelayed(inertiaRunnable, 24);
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
