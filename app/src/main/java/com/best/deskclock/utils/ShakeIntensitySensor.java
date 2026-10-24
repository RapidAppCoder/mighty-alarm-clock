// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;

/**
 * Detects device shakes using the same algorithm as {@link com.best.deskclock.alarms.AlarmService}
 * and {@link com.best.deskclock.timer.TimerService}.
 */
public final class ShakeIntensitySensor implements SensorEventListener {

    private static final int BUFFER = 5;
    private static final float GRAVITY_SMOOTHING_ALPHA = 0.8F;

    public interface Listener {
        void onShakeDetected();
    }

    private final float[] mGravity = new float[3];
    private float mAverage;
    private int mFill;
    private boolean mStopped;
    private boolean mInitialized;

    private float mSensitivityThreshold;
    private Listener mListener;

    public ShakeIntensitySensor(float sensitivityThreshold, Listener listener) {
        mSensitivityThreshold = sensitivityThreshold;
        mListener = listener;
    }

    public void setSensitivityThreshold(float sensitivityThreshold) {
        mSensitivityThreshold = sensitivityThreshold;
    }

    public void setListener(Listener listener) {
        mListener = listener;
    }

    public void reset() {
        mStopped = false;
        mInitialized = false;
        mAverage = 0;
        mFill = 0;
        java.util.Arrays.fill(mGravity, 0f);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (mStopped || mListener == null) {
            return;
        }

        if (!mInitialized) {
            mGravity[0] = event.values[0];
            mGravity[1] = event.values[1];
            mGravity[2] = event.values[2];
            mInitialized = true;
            return;
        }

        for (int i = 0; i < 3; i++) {
            mGravity[i] = GRAVITY_SMOOTHING_ALPHA * mGravity[i]
                + (1 - GRAVITY_SMOOTHING_ALPHA) * event.values[i];
        }

        float x = event.values[0] - mGravity[0];
        float y = event.values[1] - mGravity[1];
        float z = event.values[2] - mGravity[2];

        if (mFill <= BUFFER) {
            mAverage += Math.abs(x) + Math.abs(y) + Math.abs(z);
            mFill++;
        } else {
            if (mAverage / BUFFER >= mSensitivityThreshold) {
                mStopped = true;
                mListener.onShakeDetected();
            }
            mAverage = 0;
            mFill = 0;
        }
    }
}
