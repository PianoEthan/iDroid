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
        if (SidebarHandle.ENABLED.equals(key)) updateSidebar();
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
            handle = new SidebarHandle(activity, prefs, this::show);
            handle.attach(activity.findViewById(android.R.id.content));
        }
        if (handle != null) handle.setVisibility(enabled && dialog == null ? View.VISIBLE : View.GONE);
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
        glyph.setBackground(surface(15, bg));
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
        return transport + " · " + activity.getString(n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                ? R.string.nav_online : R.string.nav_limited);
    }

    void show() {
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
        dialog.setOnDismissListener(d -> {
            if (d == dialog) dialog = null;
            updateSidebar();
        });
        FrameLayout overlay = new FrameLayout(activity);
        overlay.setOnClickListener(v -> close());
        overlay.setContentDescription(activity.getString(R.string.nav_close));
        overlay.setPadding(dp(8), dp(12), dp(8), dp(12));
        ScrollView scroll = new ScrollView(activity);
        scroll.setBackground(surface(28, R.color.quick_surface));
        scroll.setClipToOutline(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        FrameLayout.LayoutParams dock = new FrameLayout.LayoutParams(dp(84), -2,
                Gravity.CENTER_VERTICAL | (right ? Gravity.RIGHT : Gravity.LEFT));
        overlay.addView(scroll, dock);
        LinearLayout rail = new LinearLayout(activity);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setPadding(dp(4), dp(10), dp(4), dp(10));
        scroll.addView(rail, -1, -2);
        action(rail, R.drawable.ic_tray_back, R.string.nav_back, () -> {
            if (panel.backStart(0, panel.getHeight() / 2f)) panel.backEnd(true);
        });
        action(rail, R.drawable.nav_home, R.string.nav_home, panel::home);
        action(rail, R.drawable.ic_tray_switcher, R.string.nav_switcher, panel::appSwitcher);
        LinearLayout control = action(rail, R.drawable.nav_control, R.string.nav_control_label, () -> guest('C'));
        control.setContentDescription(activity.getString(R.string.nav_control_hint));
        control.setOnLongClickListener(v -> { close(); guest('N'); return true; });
        action(rail, R.drawable.nav_bell, R.string.nav_notifications, () -> guest('N'));
        action(rail, R.drawable.nav_assist, R.string.nav_assist_label, () -> guest('E'))
                .setContentDescription(activity.getString(R.string.nav_enable_assist));
        LinearLayout wifi = action(rail, R.drawable.nav_wifi, R.string.nav_wifi_label, () -> guest('W'));
        wifi.setTooltipText(network());
        action(rail, R.drawable.nav_bluetooth, R.string.nav_bluetooth_label, () -> {
            try {
                activity.startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
            } catch (android.content.ActivityNotFoundException | SecurityException e) {
                unavailable();
            }
        });
        action(rail, R.drawable.nav_location, R.string.nav_location_label, () -> guest('L'));
        action(rail, R.drawable.nav_switch, R.string.nav_switch_label,
                () -> activity.startActivity(new Intent(activity, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        View divider = new View(activity);
        divider.setBackgroundColor(ui.line);
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, dp(1));
        line.setMargins(dp(12), dp(6), dp(12), dp(6));
        rail.addView(divider, line);
        HoldPower power = new HoldPower();
        tile(rail, power, R.drawable.nav_restart, R.string.nav_hold,
                R.color.quick_error_container, R.color.quick_error);
        power.setContentDescription(activity.getString(R.string.nav_restart));
        LinearLayout leave = new LinearLayout(activity);
        tile(rail, leave, R.drawable.nav_exit, R.string.nav_android,
                R.color.quick_primary, R.color.quick_on_primary);
        leave.setOnClickListener(v -> { close(); activity.moveTaskToBack(true); });
        dialog.setContentView(overlay);
        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0x30000000));
        w.setWindowAnimations(0);
        w.setLayout(-1, -1);
        updateSidebar();
        if (Build.VERSION.SDK_INT >= 30 && w.getInsetsController() != null) {
            w.getInsetsController().setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            w.getInsetsController().hide(android.view.WindowInsets.Type.systemBars());
        } else {
            w.getDecorView().setSystemUiVisibility(activity.getWindow().getDecorView().getSystemUiVisibility());
        }
        dialog.show();
        scroll.setTranslationX((right ? 1 : -1) * dp(96));
        scroll.animate().translationX(0).setDuration(210)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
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
