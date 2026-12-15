// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** One foreground subscription shared by all readers. No history or location data. */
final class MotionLink implements SensorEventListener {
    // The order, units and validity bits are shared with guest/panel/Motion.h.
    private static final int[] TYPES = {Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_GRAVITY, Sensor.TYPE_LINEAR_ACCELERATION,
            Sensor.TYPE_ROTATION_VECTOR};
    private final SensorManager manager;
    private final long[] times = new long[TYPES.length];
    private final float[] values = new float[21];
    private final float[] matrix = new float[9], angles = new float[3];
    private Handler worker;
    private static MotionLink instance;
    private int users;
    private long until;
    private int accuracy;
    private boolean listening;
    private final Runnable expire = new Runnable() {
        @Override public void run() {
            synchronized (MotionLink.this) {
                long left = until - SystemClock.uptimeMillis();
                if (left > 0) worker.postDelayed(this, left);
                else stop();
            }
        }
    };

    // A blocked accept can outlive LocalServerSocket.close(). Rebinding the same
    // abstract name in onStart then leaves the new activity without a listener.
    // Keep the endpoint for the process lifetime, but sample only while visible.
    private MotionLink(SensorManager manager, LocalServerSocket socket) {
        this.manager = manager;
        new Thread(() -> serve(socket), "motion-link").start();
    }

    static synchronized MotionLink start(Context app) {
        if (instance == null) {
            SensorManager manager = app.getSystemService(SensorManager.class);
            if (manager == null) return null;
            try {
                instance = new MotionLink(manager, new LocalServerSocket("idroid.motion." + Process.myUid()));
            } catch (IOException e) {
                Log.w("iDroid", "Cannot open motion link", e);
                return null;
            }
        }
        synchronized (instance) { instance.users++; }
        return instance;
    }

    private void serve(LocalServerSocket socket) {
        while (true) {
            try (LocalSocket client = socket.accept()) {
                if (client.getPeerCredentials().getUid() != Process.myUid()) continue;
                synchronized (this) {
                    if (users == 0) continue;
                    byte[] data = sample();
                    if (data != null) client.getOutputStream().write(data);
                }
            } catch (IOException ignored) { }  // A reader can leave before the reply.
        }
    }

    synchronized void release() {
        if (--users != 0) return;
        stop();
        if (worker != null) {
            worker.getLooper().quitSafely();
            worker = null;
        }
    }

    private byte[] sample() {
        until = SystemClock.uptimeMillis() + 3000;
        if (!listening) {
            if (worker == null) {
                HandlerThread thread = new HandlerThread("panel-motion");
                thread.start();
                worker = new Handler(thread.getLooper());
            }
            for (int type : TYPES) {
                Sensor sensor = manager.getDefaultSensor(type);
                if (sensor != null) listening |= manager.registerListener(this, sensor,
                        20000, worker);
            }
            if (!listening) return null;
            worker.postDelayed(expire, 3000);
        }
        long now = SystemClock.elapsedRealtimeNanos();
        int mask = 0;
        for (int i = 0; i < times.length; i++) {
            if (times[i] != 0 && now - times[i] <= 1000000000L) mask |= 1 << i;
        }
        if (mask == 0) return null;
        ByteBuffer data = ByteBuffer.allocate(144).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(mask).putInt(accuracy);
        for (long time : times) data.putLong(time);
        for (float value : values) data.putFloat(value);
        return data.array();
    }

    private void stop() {
        if (!listening) return;
        listening = false;
        worker.removeCallbacks(expire);
        manager.unregisterListener(this);
        Arrays.fill(times, 0);
        Arrays.fill(values, 0);
        accuracy = 0;
    }

    @Override public synchronized void onSensorChanged(SensorEvent event) {
        if (!listening) return;
        for (int i = 0; i < TYPES.length; i++) {
            if (event.sensor.getType() != TYPES[i] || event.timestamp <= times[i]) continue;
            float[] v = event.values;
            if (i == 5) {
                SensorManager.getRotationMatrixFromVector(matrix, v);
                SensorManager.getOrientation(matrix, angles);
                values[15] = v[0]; values[16] = v[1]; values[17] = v[2];
                values[18] = v.length > 3 ? v[3] : (float)Math.sqrt(Math.max(0,
                        1 - v[0]*v[0] - v[1]*v[1] - v[2]*v[2]));
                values[19] = (float)((Math.toDegrees(angles[0]) + 360) % 360);
                values[20] = v.length > 4 && v[4] >= 0 ? (float)Math.toDegrees(v[4]) : -1;
            } else System.arraycopy(v, 0, values, 3 * i, 3);
            if (i == 2) accuracy = event.accuracy;
            times[i] = event.timestamp;
            return;
        }
    }
    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
}
