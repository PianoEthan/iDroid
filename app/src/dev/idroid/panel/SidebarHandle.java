// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Build;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.widget.FrameLayout;

/** Only the narrow handle intercepts input. Hold to move it, pull away from the edge to open. */
final class SidebarHandle extends View {
    static final String ENABLED = "quick-actions-button", RIGHT = "quick-actions-right";
    private static final String HEIGHT = "quick-actions-height";
    static final int HEIGHT_DP = 88;
    private final SharedPreferences prefs;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density = getResources().getDisplayMetrics().density;
    private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
    private final int[] origin = new int[2];
    private boolean tracking, dragging, right;
    private float downX, downY, startX, startY, pull;
    private int minX, maxX, minY, maxY;
    private final Runnable hold = () -> {
        if (!tracking) return;
        dragging = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        invalidate();
    };

    SidebarHandle(MainActivity activity, SharedPreferences prefs, Runnable show) {
        super(activity);
        this.prefs = prefs;
        setContentDescription(activity.getString(R.string.nav_button));
        setFocusable(true);
        setOnClickListener(v -> show.run());
        setOnApplyWindowInsetsListener((v, insets) -> { position(); return insets; });
    }

    static Rect safeInsets(WindowInsets insets) {
        Rect r = new Rect();
        if (insets == null) return r;
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            r.set(bars.left, bars.top, bars.right, bars.bottom);
        } else {
            r.set(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
        }
        return r;
    }

    void attach(FrameLayout parent) {
        parent.setMotionEventSplittingEnabled(false);
        parent.addView(this, new FrameLayout.LayoutParams(Math.round(24 * density), Math.round(HEIGHT_DP * density),
                Gravity.TOP | Gravity.LEFT));
        parent.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> position());
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        position();
        if (Build.VERSION.SDK_INT >= 29)
            setSystemGestureExclusionRects(java.util.Collections.singletonList(new Rect(0, 0, w, h)));
    }

    void position() {
        if (getParent() == null || dragging || getWidth() == 0) return;
        View parent = (View)getParent();
        Rect r = safeInsets(getRootWindowInsets());
        parent.getLocationInWindow(origin);
        minX = Math.max(0, r.left - origin[0]);
        minY = Math.max(0, r.top - origin[1]);
        maxX = Math.max(minX, Math.min(parent.getWidth(), getRootView().getWidth() - origin[0] - r.right) - getWidth());
        maxY = Math.max(minY, Math.min(parent.getHeight(), getRootView().getHeight() - origin[1] - r.bottom) - getHeight());
        right = prefs.getBoolean(RIGHT, true);
        setX(right ? maxX : minX);
        setY(minY + (maxY - minY) * Math.max(0, Math.min(1, prefs.getFloat(HEIGHT, .4f))));
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float grow = dragging ? 1 : Math.max(0, (pull - .36f) / .64f);
        float x = dragging ? getWidth() / 2f : (right ? getWidth() : 0) + (right ? -1 : 1) * (6 + 10 * pull) * density;
        float y = getHeight() / 2f;
        float radius = (1.6f + 5.4f * grow) * density, half = (27 + 16 * grow) * density;
        paint.setColor(tracking ? 0xffffffff : 0xcceff2f5);
        paint.setShadowLayer(1.5f * density, 0, 0, 0x99000000);
        canvas.drawRoundRect(x - radius, y - half, x + radius, y + half, radius, radius, paint);
    }

    private void reset() {
        removeCallbacks(hold);
        tracking = dragging = false;
        pull = 0;
        position();
    }

    @Override protected void onVisibilityChanged(View view, int visibility) {
        super.onVisibilityChanged(view, visibility);
        if (visibility != VISIBLE && tracking) reset();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = e.getRawX(); downY = e.getRawY();
            startX = getX(); startY = getY();
            tracking = true;
            postDelayed(hold, ViewConfiguration.getLongPressTimeout());
            invalidate();
            return true;
        }
        if (!tracking) return true;
        if (action != MotionEvent.ACTION_MOVE && action != MotionEvent.ACTION_UP) {
            reset();
            return true;
        }
        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
        if (dragging) {
            setX(Math.max(minX, Math.min(maxX, startX + dx)));
            setY(Math.max(minY, Math.min(maxY, startY + dy)));
            if (action == MotionEvent.ACTION_UP) {
                SharedPreferences.Editor edit = prefs.edit().putBoolean(RIGHT, getX() >= (minX + maxX) / 2f);
                if (maxY > minY) edit.putFloat(HEIGHT, (getY() - minY) / (maxY - minY));
                edit.apply();
                reset();
            }
            return true;
        }
        if (Math.hypot(dx, dy) > slop) removeCallbacks(hold);
        if (Math.abs(dy) > Math.max(slop, Math.abs(dx))) { reset(); return true; }
        pull = Math.max(0, Math.min(1, (right ? -dx : dx) / Math.max(slop, 32 * density)));
        invalidate();
        if (pull >= 1) {
            removeCallbacks(hold);
            tracking = false;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            performClick();
            pull = 0;
        } else if (action == MotionEvent.ACTION_UP) reset();
        return true;
    }
}
