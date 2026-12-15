// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Guest actions shared by the settings entry and the optional edge sidebar. */
final class GuestQuickActions {
    static final String ACTION = "dev.idroid.panel.GUEST_QUICK_ACTIONS";
    private final MainActivity activity;
    private final PanelView panel;
    private final Ui ui;
    private final SharedPreferences prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (p, key) -> {
        if (SidebarHandle.ENABLED.equals(key) || SidebarHandle.RIGHT.equals(key)) updateSidebar();
    };
    private SidebarHandle handle;
    private boolean active;
    private Dialog dialog;
    private boolean restarting;

    GuestQuickActions(MainActivity activity, PanelView panel) {
        this.panel = panel;
        this.activity = activity;
        ui = new Ui(activity);
        prefs = activity.getSharedPreferences("panel", Context.MODE_PRIVATE);
    }

    void setActive(boolean active) {
        this.active = active;
        if (active) prefs.registerOnSharedPreferenceChangeListener(changed);
        else {
            prefs.unregisterOnSharedPreferenceChangeListener(changed);
            close();
        }
        updateSidebar();
    }

    private void updateSidebar() {
        boolean enabled = active && !restarting && prefs.getBoolean(SidebarHandle.ENABLED, false);
        if (enabled && handle == null) {
            handle = new SidebarHandle(activity, prefs, () -> show(true));
            handle.attach(activity.findViewById(android.R.id.content));
        }
        boolean visible = enabled && dialog == null;
        if (handle != null) {
            handle.setVisibility(visible ? View.VISIBLE : View.GONE);
            if (visible) handle.position();
        }
        panel.reserveSidebar(visible && !prefs.getBoolean(SidebarHandle.RIGHT, true));
    }

    private void close() {
        if (dialog != null) dialog.dismiss();
        dialog = null;
    }

    private int dp(int size) {
        return ui.dp(size);
    }

    private GradientDrawable surface(int radius, int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(activity.getColor(color));
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private void tile(LinearLayout rail, LinearLayout item, int icon, int label, int bg, int fg) {
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(dp(2), dp(4), dp(2), dp(4));
        item.setFocusable(true);
        item.setContentDescription(activity.getString(label));
        item.setBackground(new RippleDrawable(ColorStateList.valueOf(0x25ffffff), null,
                surface(18, R.color.quick_container)));
        ImageView glyph = new ImageView(activity);
        glyph.setScaleType(ImageView.ScaleType.CENTER);
        glyph.setImageResource(icon);
        glyph.setColorFilter(activity.getColor(fg));
        glyph.setBackground(surface(20, bg));
        item.addView(glyph, dp(40), dp(40));
        TextView text = ui.label(item, activity.getString(label), 11, ui.textPrimary);
        text.setGravity(Gravity.CENTER);
        text.setIncludeFontPadding(false);
        text.setPadding(0, dp(3), 0, 0);
        text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        rail.addView(item, -1, -2);
    }

    private LinearLayout action(LinearLayout rail, int icon, int label, Runnable click) {
        LinearLayout item = new LinearLayout(activity);
        tile(rail, item, icon, label, R.color.quick_container, R.color.text_primary);
        item.setOnClickListener(v -> { close(); click.run(); });
        return item;
    }

    private void unavailable() {
        Toast.makeText(activity, R.string.nav_unavailable, Toast.LENGTH_SHORT).show();
    }

    private void guest(char command) {
        if (!Installer.quickAction(activity, (byte)command)) unavailable();
    }

    private String network() {
        ConnectivityManager cm = activity.getSystemService(ConnectivityManager.class);
        NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
        if (n == null) return activity.getString(R.string.nav_offline);
        String transport = n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                : n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? activity.getString(R.string.nav_mobile)
                : n.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? activity.getString(R.string.nav_ethernet) : activity.getString(R.string.nav_network);
        if (n.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) transport += " · VPN";
        if (n.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) transport += " · VPN";
        return transport + " · " + activity.getString(n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                ? R.string.nav_online : R.string.nav_limited);
    }

    void show() { show(false); }

    private void show(boolean compact) {
        if (restarting || (dialog != null && dialog.isShowing())) return;
        boolean right = prefs.getBoolean(SidebarHandle.RIGHT, true);
        dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar) {
            private float startX, startY;

            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    startX = event.getX();
                    startY = event.getY();
                } else if (action == MotionEvent.ACTION_MOVE && event.getPointerCount() == 1) {
                    float outward = (event.getX() - startX) * (right ? 1 : -1);
                    if (outward > dp(20) && outward > Math.abs(event.getY() - startY)) {
                        dismiss();
                        return true;
                    }
                }
                return super.dispatchTouchEvent(event);
            }
        };
        FrameLayout overlay = new FrameLayout(activity);
        overlay.setOnClickListener(v -> close());
        overlay.setContentDescription(activity.getString(R.string.nav_close));
        overlay.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Rect r = SidebarHandle.safeInsets(insets);
            v.setPadding(r.left + dp(8), r.top + dp(8), r.right + dp(8), r.bottom + dp(8));
            return insets;
        });
        ScrollView scroll = new ScrollView(activity);
        GradientDrawable sheet = surface(32, R.color.quick_surface);
        sheet.setStroke(1, 0x45ffffff);
        scroll.setBackground(sheet);
        scroll.setElevation(dp(10));
        scroll.setClipToOutline(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        FrameLayout.LayoutParams dock = new FrameLayout.LayoutParams(dp(82), -2,
                Gravity.TOP | (right ? Gravity.RIGHT : Gravity.LEFT));
        overlay.addView(scroll, dock);
        LinearLayout rail = new LinearLayout(activity);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setPadding(dp(4), dp(10), dp(4), dp(10));
        scroll.addView(rail, -1, -2);
        action(rail, R.drawable.nav_home, R.string.nav_home, panel::home);
        action(rail, R.drawable.ic_tray_switcher, R.string.nav_switcher, panel::appSwitcher);
        action(rail, R.drawable.nav_control, R.string.nav_control, () -> panel.pullCenter(true));
        action(rail, R.drawable.nav_bell, R.string.nav_notifications, () -> panel.pullCenter(false));
        action(rail, R.drawable.nav_assist, R.string.nav_assist_label, () -> guest('T'))
                .setContentDescription(activity.getString(R.string.nav_toggle_assist));
        if (!compact) {
            LinearLayout wifi = action(rail, R.drawable.nav_wifi, R.string.nav_wifi, () -> guest('W'));
            wifi.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                private final Runnable refresh = new Runnable() {
                    @Override public void run() {
                        wifi.setTooltipText(network());
                        wifi.postDelayed(this, 2000);
                    }
                };
                public void onViewAttachedToWindow(View view) { refresh.run(); }
                public void onViewDetachedFromWindow(View view) { wifi.removeCallbacks(refresh); }
            });
            action(rail, R.drawable.nav_location, R.string.nav_location, () -> guest('L'));
            if (Build.VERSION.SDK_INT >= 34) action(rail, R.drawable.nav_output, R.string.nav_output, () -> {
                try {
                    if (android.media.MediaRouter2.getInstance(activity).showSystemOutputSwitcher()) return;
                } catch (SecurityException denied) { /* System policy. */ }
                unavailable();
            });
            HoldPower power = new HoldPower();
            tile(rail, power, R.drawable.nav_restart, R.string.nav_restart,
                    R.color.quick_error_container, R.color.quick_error);
        }
        action(rail, R.drawable.nav_switch, R.string.nav_settings,
                () -> activity.startActivity(new Intent(activity, SettingsActivity.class)));
        LinearLayout leave = new LinearLayout(activity);
        tile(rail, leave, R.drawable.nav_exit, R.string.nav_android,
                R.color.quick_primary, R.color.quick_on_primary);
        leave.setOnClickListener(v -> { close(); activity.moveTaskToBack(true); });
        // A short screen scrolls. Keep the opening point aligned with the handle even
        // when the menu has to move away from a cutout or navigation bar.
        final int[] point = new int[2];
        if (compact) {
            handle.getLocationOnScreen(point);
            point[1] += handle.getHeight() / 2;
        }
        overlay.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int[] offset = new int[2];
            overlay.getLocationOnScreen(offset);
            float anchor = compact ? point[1] - offset[1] : v.getHeight() / 2f;
            float top = Math.max(v.getPaddingTop(), Math.min(anchor - scroll.getHeight() / 2f,
                    v.getHeight() - v.getPaddingBottom() - scroll.getHeight()));
            scroll.setY(top);
            scroll.setPivotY(anchor - top);
            scroll.setPivotX(right ? scroll.getWidth() - dp(8) : dp(8));
        });
        dialog.setOnDismissListener(d -> {
            if (d == dialog) dialog = null;
            updateSidebar();
        });
        dialog.setContentView(overlay);
        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0x30000000));
        w.setWindowAnimations(0);
        w.setLayout(-1, -1);
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
        dialog.show();
        updateSidebar();
        if (Build.VERSION.SDK_INT >= 30 && w.getInsetsController() != null) {
            w.getInsetsController().setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            w.getInsetsController().hide(activity.hiddenBars());
            if (activity.hiddenBars() != android.view.WindowInsets.Type.systemBars())
                w.getInsetsController().show(android.view.WindowInsets.Type.navigationBars());
        } else {
            w.getDecorView().setSystemUiVisibility(activity.getWindow().getDecorView().getSystemUiVisibility());
        }
        if (compact) {
            scroll.setScaleX(14f / 82);
            scroll.setScaleY(.18f);
            rail.setAlpha(0);
            scroll.animate().scaleX(1).scaleY(1).setDuration(260)
                    .setInterpolator(new android.view.animation.PathInterpolator(.18f, .86f, .24f, 1f)).start();
            rail.animate().alpha(1).setStartDelay(48).setDuration(130).start();
        }
    }

    private void restart() {
        if (restarting) return;
        restarting = true;
        close();
        Context app = activity.getApplicationContext();
        new Thread(() -> {
            Kernel.restartPhone(app);
            activity.runOnUiThread(() -> {
                if (!activity.isFinishing() && !activity.isDestroyed()) activity.recreate();
            });
        }, "restart guest").start();
    }

    /** Release, leaving the tile, a second pointer or closing the dialog cancels the hold. */
    private final class HoldPower extends LinearLayout {
        private static final long HOLD_MS = 1500;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private long since;
        private final Runnable fire = () -> {
            if (since == 0 || !isShown()) return;
            cancel();
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            restart();
        };

        HoldPower() {
            super(activity);
            setWillNotDraw(false);
            // Keyboard and accessibility users confirm in a dialog instead of holding the screen.
            setOnClickListener(v -> new android.app.AlertDialog.Builder(activity)
                    .setMessage(R.string.nav_confirm_restart)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok, (d, which) -> restart()).show());
        }

        private void cancel() {
            since = 0;
            removeCallbacks(fire);
            invalidate();
        }

        @Override protected void onDetachedFromWindow() { cancel(); super.onDetachedFromWindow(); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    since = SystemClock.uptimeMillis();
                    postDelayed(fire, HOLD_MS);
                    invalidate();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (e.getX() < 0 || e.getY() < 0 || e.getX() >= getWidth() || e.getY() >= getHeight()) cancel();
                    break;
                default: cancel();
            }
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float r = dp(22), x = getWidth() / 2f, y = getChildAt(0).getTop() + dp(20);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            if (since != 0) {
                paint.setColor(activity.getColor(R.color.quick_error));
                c.drawArc(x-r, y-r, x+r, y+r, -90, Math.min(360f,
                        (SystemClock.uptimeMillis()-since) * 360f / HOLD_MS), false, paint);
                postInvalidateOnAnimation();
            }
        }
    }
}
