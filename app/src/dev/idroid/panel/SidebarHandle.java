// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/** A narrow edge target. Touches outside the handle go straight to the guest. */
final class SidebarHandle extends View {
    // Keep the previous control's switch and dock position across upgrades.
    static final String ENABLED = "quick-actions-button";
    static final String RIGHT = "quick-actions-right";
    private final boolean right;
    private final float height, density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int slop;
    private float downX, downY;
    private boolean tracking;

    SidebarHandle(Context context, SharedPreferences prefs, Runnable show) {
        super(context);
        right = prefs.getBoolean(RIGHT, true);
        height = prefs.getFloat("quick-actions-height", .4f);
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setContentDescription(context.getString(R.string.nav_title));
        setFocusable(true);
        setOnClickListener(v -> show.run()); // keyboard and accessibility activation
    }

    void attach(FrameLayout parent) {
        parent.setMotionEventSplittingEnabled(false);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(22 * density),
                Math.round(86 * density), Gravity.TOP | (right ? Gravity.RIGHT : Gravity.LEFT));
        parent.addView(this, lp);
        parent.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> position(b - t));
        position(parent.getHeight());
    }

    private void position(int available) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        int travel = Math.max(0, available - lp.height);
        int margin = Math.min(travel / 2, Math.round(52 * density));
        int top = margin + Math.round((travel - 2 * margin) * Math.max(0, Math.min(1, height)));
        if (lp.topMargin != top) {
            lp.topMargin = top;
            setLayoutParams(lp);
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            setSystemGestureExclusionRects(java.util.Collections.singletonList(new android.graphics.Rect(0, 0, w, h)));
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        float x = right ? getWidth() - 7.5f * density : 7.5f * density;
        float y = getHeight() / 2f;
        float radius = (isPressed() ? 2f : 1.5f) * density;
        float half = 33 * density;
        paint.setColor(isPressed() ? 0xffffffff : 0xcceff2f5);
        paint.setShadowLayer(1.5f * density, 0, 0, 0x99000000);
        canvas.drawRoundRect(x - radius, y - half, x + radius, y + half, radius, radius, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            tracking = true;
            setPressed(true);
            return true;
        }
        if (!tracking) return true;
        float inward = (e.getX() - downX) * (right ? -1 : 1);
        float vertical = Math.abs(e.getY() - downY);
        boolean moving = action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP;
        boolean open = moving && inward >= Math.max(slop, 18 * density) && inward > vertical;
        if (open || action != MotionEvent.ACTION_MOVE || (vertical > slop && vertical > Math.abs(inward))) {
            tracking = false;
            setPressed(false);
            if (open) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                performClick();
            }
        }
        return true;
    }
}
