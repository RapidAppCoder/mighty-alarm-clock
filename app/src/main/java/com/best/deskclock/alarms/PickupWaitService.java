/*
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.best.deskclock.alarms;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.hardware.TriggerEvent;
import android.hardware.TriggerEventListener;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import androidx.annotation.Nullable;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.best.deskclock.base.AlarmAlertWakeLock;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.SdkUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stays alive while one or more alarms are inside a wake window. Rings them when the phone is
 * moved or used, and lets the already scheduled deadline ring them if neither happens.
 */
public class PickupWaitService extends Service {

    public static final String REASON_MOTION = "motion";
    public static final String REASON_USE = "use";
    public static final String REASON_DEADLINE = "deadline";

    private static final String ACTION_START = "com.best.deskclock.action.WAKE_WINDOW_START";
    private static final String ACTION_SYNC = "com.best.deskclock.action.WAKE_WINDOW_SYNC";
    private static final String ACTION_REEVALUATE = "com.best.deskclock.action.WAKE_WINDOW_REEVALUATE";
    private static final String ACTION_WATCHDOG = "com.best.deskclock.action.WAKE_WINDOW_WATCHDOG";
    private static final String WAKE_WINDOW_TAG = "WAKE_WINDOW_TAG";

    private static final int WATCHDOG_REQUEST_CODE = 0x574B57;
    private static final long WATCHDOG_INTERVAL_MS = 15 * 60 * 1000L;

    private static final ConcurrentHashMap<Long, String> sReasons = new ConcurrentHashMap<>();

    private final Set<Long> mDispatched = new HashSet<>();
    private final Set<Integer> mPostedNotificationIds = new HashSet<>();
    private boolean mReceiverRegistered;
    private boolean mWatching;

    private SensorManager mSensorManager;
    private TriggerEventListener mTriggerListener;
    private final Set<Sensor> mArmedSensors = new HashSet<>();

    private final BroadcastReceiver mUseReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) {
                return;
            }
            if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())
                || Intent.ACTION_USER_PRESENT.equals(intent.getAction())) {
                fireAllWaiting(REASON_USE);
            }
        }
    };

    public static void markReason(long instanceId, String reason) {
        sReasons.put(instanceId, reason);
    }

    /**
     * @return the trigger recorded for this instance, or {@code null} when the deadline fired it.
     */
    @Nullable
    public static String consumeReason(long instanceId) {
        return sReasons.remove(instanceId);
    }

    /** Enters or resumes the wake window and rings immediately if the phone is already in use. */
    public static void start(Context context) {
        final Context app = context.getApplicationContext();
        ContextCompat.startForegroundService(app, new Intent(app, PickupWaitService.class).setAction(ACTION_START));
    }

    /** Refreshes the watcher after a state change without treating the screen as a new use. */
    public static void sync(Context context) {
        deliver(context, ACTION_SYNC);
    }

    /**
     * After the user has dealt with another alarm, ring open wake windows if the phone is in use.
     */
    public static void reevaluate(Context context) {
        deliver(context, ACTION_REEVALUATE);
    }

    private static void deliver(Context context, String action) {
        final Context app = context.getApplicationContext();
        final boolean waiting = !waitingInstances(app).isEmpty();
        final Intent intent = new Intent(app, PickupWaitService.class).setAction(action);
        try {
            if (waiting) {
                ContextCompat.startForegroundService(app, intent);
            } else {
                app.startService(intent);
            }
        } catch (IllegalStateException e) {
            LogUtils.i("Wake window service not started: " + e.getMessage());
        }
    }

    private static List<AlarmInstance> waitingInstances(Context context) {
        return AlarmInstance.getInstancesByState(context.getContentResolver(), AlarmInstance.PICKUP_WAIT_STATE);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mSensorManager = getSystemService(SensorManager.class);
        mTriggerListener = new TriggerEventListener() {
            @Override
            public void onTrigger(TriggerEvent event) {
                if (event != null && event.sensor != null) {
                    mArmedSensors.remove(event.sensor);
                }
                fireAllWaiting(REASON_MOTION);
            }
        };
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        final List<AlarmInstance> waiting = waitingInstances(this);
        if (waiting.isEmpty()) {
            // startForegroundService and the watchdog both require a foreground call
            // before the service is allowed to stop.
            becomeForeground(List.of());
            stopWatching();
            return START_NOT_STICKY;
        }

        becomeForeground(waiting);
        final String action = intent == null ? ACTION_WATCHDOG : intent.getAction();
        final boolean ringIfInUse = ACTION_START.equals(action)
            || ACTION_REEVALUATE.equals(action)
            || ACTION_WATCHDOG.equals(action)
            || intent == null;
        refresh(waiting);
        if (ringIfInUse && isInteractive() && !isBlockedByFiringAlarm()) {
            fireAllWaiting(REASON_USE);
        }
        return mWatching ? START_STICKY : START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        releaseSensors();
        unregisterUseReceiver();
        super.onDestroy();
    }

    private void refresh(List<AlarmInstance> waiting) {
        mWatching = true;
        final Set<Long> stillWaiting = new HashSet<>();
        for (AlarmInstance instance : waiting) {
            stillWaiting.add(instance.mId);
        }
        mDispatched.retainAll(stillWaiting);
        postInstanceNotifications(waiting);
        registerUseReceiver();
        armMotionSensors();
        scheduleWatchdog();
    }

    private void becomeForeground(List<AlarmInstance> waiting) {
        final int type = SdkUtils.isAtLeastAndroid14()
            ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            : 0;
        ServiceCompat.startForeground(this, AlarmNotifications.WAKE_WINDOW_FOREGROUND_NOTIFICATION_ID,
            AlarmNotifications.buildWakeWindowServiceNotification(this, waiting), type);
    }

    private void postInstanceNotifications(List<AlarmInstance> waiting) {
        final Set<Integer> currentIds = new HashSet<>();
        if (waiting.size() > 1) {
            for (AlarmInstance instance : waiting) {
                final int id = instance.hashCode();
                currentIds.add(id);
                AlarmNotifications.showPickupWaitNotification(this, instance);
            }
        }
        for (Integer oldId : mPostedNotificationIds) {
            if (!currentIds.contains(oldId)) {
                AlarmNotifications.clearNotificationId(this, oldId);
            }
        }
        mPostedNotificationIds.clear();
        mPostedNotificationIds.addAll(currentIds);
    }

    private void fireAllWaiting(String reason) {
        if (!mWatching) {
            return;
        }
        if (isBlockedByFiringAlarm()) {
            armMotionSensors();
            return;
        }
        final List<AlarmInstance> waiting = waitingInstances(this);
        if (waiting.isEmpty()) {
            stopWatching();
            return;
        }
        boolean dispatchedAny = false;
        for (AlarmInstance instance : waiting) {
            if (!mDispatched.add(instance.mId)) {
                continue;
            }
            if (!dispatchedAny) {
                AlarmAlertWakeLock.acquireCpuWakeLock(this);
            }
            dispatchedAny = true;
            markReason(instance.mId, reason);
            final Intent fire = AlarmStateManager.createStateChangeIntent(
                this, WAKE_WINDOW_TAG, instance, AlarmInstance.FIRED_STATE);
            startService(fire);
        }
        if (!dispatchedAny && mWatching) {
            armMotionSensors();
        }
    }

    private boolean isBlockedByFiringAlarm() {
        return !AlarmInstance.getInstancesByState(getContentResolver(), AlarmInstance.FIRED_STATE).isEmpty();
    }

    private boolean isInteractive() {
        final PowerManager powerManager = getSystemService(PowerManager.class);
        return powerManager != null && powerManager.isInteractive();
    }

    private void registerUseReceiver() {
        if (mReceiverRegistered) {
            return;
        }
        final IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        if (SdkUtils.isAtLeastAndroid13()) {
            registerReceiver(mUseReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(mUseReceiver, filter);
        }
        mReceiverRegistered = true;
    }

    private void unregisterUseReceiver() {
        if (!mReceiverRegistered) {
            return;
        }
        unregisterReceiver(mUseReceiver);
        mReceiverRegistered = false;
    }

    private void armMotionSensors() {
        if (mSensorManager == null) {
            return;
        }
        armTriggerSensor(Sensor.TYPE_SIGNIFICANT_MOTION);
        if (SdkUtils.isAtLeastAndroid7()) {
            armTriggerSensor(Sensor.TYPE_MOTION_DETECT);
        }
    }

    private void armTriggerSensor(int type) {
        final Sensor sensor = mSensorManager.getDefaultSensor(type);
        if (sensor == null || mArmedSensors.contains(sensor)) {
            return;
        }
        if (sensor.getReportingMode() != Sensor.REPORTING_MODE_ONE_SHOT) {
            return;
        }
        final boolean armed = mSensorManager.requestTriggerSensor(mTriggerListener, sensor);
        if (armed) {
            mArmedSensors.add(sensor);
        } else {
            LogUtils.i("Wake window could not arm sensor type " + type);
        }
    }

    private void releaseSensors() {
        if (mSensorManager == null || mTriggerListener == null) {
            mArmedSensors.clear();
            return;
        }
        for (Sensor sensor : mArmedSensors) {
            mSensorManager.cancelTriggerSensor(mTriggerListener, sensor);
        }
        mArmedSensors.clear();
    }

    private void scheduleWatchdog() {
        final AlarmManager alarmManager = getSystemService(AlarmManager.class);
        if (alarmManager == null) {
            return;
        }
        final Intent intent = new Intent(this, PickupWaitService.class).setAction(ACTION_WATCHDOG);
        final int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        final PendingIntent pendingIntent;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            pendingIntent = PendingIntent.getForegroundService(this, WATCHDOG_REQUEST_CODE, intent, flags);
        } else {
            pendingIntent = PendingIntent.getService(this, WATCHDOG_REQUEST_CODE, intent, flags);
        }
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + WATCHDOG_INTERVAL_MS, pendingIntent);
    }

    private void cancelWatchdog() {
        final AlarmManager alarmManager = getSystemService(AlarmManager.class);
        if (alarmManager == null) {
            return;
        }
        final Intent intent = new Intent(this, PickupWaitService.class).setAction(ACTION_WATCHDOG);
        final int flags = PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE;
        final PendingIntent pendingIntent;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            pendingIntent = PendingIntent.getForegroundService(this, WATCHDOG_REQUEST_CODE, intent, flags);
        } else {
            pendingIntent = PendingIntent.getService(this, WATCHDOG_REQUEST_CODE, intent, flags);
        }
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent);
            pendingIntent.cancel();
        }
    }

    private void stopWatching() {
        mWatching = false;
        mDispatched.clear();
        releaseSensors();
        unregisterUseReceiver();
        cancelWatchdog();
        for (Integer id : mPostedNotificationIds) {
            AlarmNotifications.clearNotificationId(this, id);
        }
        mPostedNotificationIds.clear();
        if (SdkUtils.isAtLeastAndroid7()) {
            stopForeground(Service.STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
        stopSelf();
    }
}
