// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.stats;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.provider.EventLogStore;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tracks simple lifetime device statistics (total number of times any alarm has rung, total
 * number of times any alarm has been snoozed) since a given "stats since" timestamp, and
 * aggregates the event log into time-windowed snapshots.
 */
public final class DeviceStats {

    public enum Window { TODAY, WEEK, MONTH, ALL }

    public static final class PerAlarm {
        @Nullable
        public final String uuid;
        @Nullable
        public String label;
        public int rings;
        public int snoozes;
        public int dismissed;
        public int missed;
        public int deleted;

        PerAlarm(@Nullable String uuid, @Nullable String label) {
            this.uuid = uuid;
            this.label = label;
        }
    }

    public static final class Snapshot {
        public int rings;
        public int snoozes;
        public int dismissed;
        public int missed;
        public int deleted;
        public final List<PerAlarm> perAlarm = new ArrayList<>();
    }

    private static final String PREFS_NAME = "device_stats";
    private static final String KEY_TOTAL_RING_COUNT = "total_ring_count";
    private static final String KEY_TOTAL_SNOOZE_COUNT = "total_snooze_count";
    private static final String KEY_STATS_SINCE = "stats_since";

    private DeviceStats() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static void ensureStatsSince(SharedPreferences prefs) {
        if (!prefs.contains(KEY_STATS_SINCE)) {
            prefs.edit().putLong(KEY_STATS_SINCE, System.currentTimeMillis()).apply();
        }
    }

    public static void onAlarmFired(Context context) {
        final SharedPreferences prefs = prefs(context);
        ensureStatsSince(prefs);
        prefs.edit().putInt(KEY_TOTAL_RING_COUNT, prefs.getInt(KEY_TOTAL_RING_COUNT, 0) + 1).apply();
    }

    public static void onAlarmSnoozed(Context context) {
        final SharedPreferences prefs = prefs(context);
        ensureStatsSince(prefs);
        prefs.edit().putInt(KEY_TOTAL_SNOOZE_COUNT, prefs.getInt(KEY_TOTAL_SNOOZE_COUNT, 0) + 1).apply();
    }

    public static int getTotalRingCount(Context context) {
        return prefs(context).getInt(KEY_TOTAL_RING_COUNT, 0);
    }

    public static int getTotalSnoozeCount(Context context) {
        return prefs(context).getInt(KEY_TOTAL_SNOOZE_COUNT, 0);
    }

    public static long getStatsSince(Context context) {
        final SharedPreferences prefs = prefs(context);
        ensureStatsSince(prefs);
        return prefs.getLong(KEY_STATS_SINCE, System.currentTimeMillis());
    }

    /**
     * Resets every counter and restarts the "stats since" timestamp at the current time.
     */
    public static void reset(Context context) {
        prefs(context).edit().clear().putLong(KEY_STATS_SINCE, System.currentTimeMillis()).apply();
    }

    /**
     * Start of {@code window} in local time. {@link Window#ALL} returns {@code 0}.
     */
    public static long windowStartMillis(@NonNull Window window, long nowMs) {
        if (window == Window.ALL) {
            return 0L;
        }
        final Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(nowMs);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (window == Window.WEEK) {
            final int first = cal.getFirstDayOfWeek();
            int diff = cal.get(Calendar.DAY_OF_WEEK) - first;
            if (diff < 0) {
                diff += 7;
            }
            cal.add(Calendar.DAY_OF_MONTH, -diff);
        } else if (window == Window.MONTH) {
            cal.set(Calendar.DAY_OF_MONTH, 1);
        }
        return cal.getTimeInMillis();
    }

    @NonNull
    public static Snapshot compute(@NonNull List<EventLogStore.EventLogEntry> events,
                                   long statsSince, @NonNull Window window, long nowMs) {
        final long start = Math.max(statsSince, windowStartMillis(window, nowMs));
        final Snapshot snapshot = new Snapshot();
        final Map<String, PerAlarm> byKey = new LinkedHashMap<>();

        for (EventLogStore.EventLogEntry event : events) {
            if (event.timestamp < start) {
                continue;
            }
            final String type = event.eventType;
            if (type == null) {
                continue;
            }
            final boolean counted = EventLogStore.EVENT_ALARM_FIRED.equals(type)
                || EventLogStore.EVENT_ALARM_SNOOZED.equals(type)
                || EventLogStore.EVENT_ALARM_DISMISSED.equals(type)
                || EventLogStore.EVENT_ALARM_MISSED.equals(type)
                || EventLogStore.EVENT_ALARM_DELETED.equals(type);
            if (!counted) {
                continue;
            }

            final String key = !TextUtils.isEmpty(event.alarmUuid)
                ? event.alarmUuid
                : "label:" + (event.alarmLabel == null ? "" : event.alarmLabel);
            PerAlarm row = byKey.get(key);
            if (row == null) {
                row = new PerAlarm(event.alarmUuid, event.alarmLabel);
                byKey.put(key, row);
            } else if (TextUtils.isEmpty(row.label) && !TextUtils.isEmpty(event.alarmLabel)) {
                row.label = event.alarmLabel;
            }

            switch (type) {
                case EventLogStore.EVENT_ALARM_FIRED -> {
                    snapshot.rings++;
                    row.rings++;
                }
                case EventLogStore.EVENT_ALARM_SNOOZED -> {
                    snapshot.snoozes++;
                    row.snoozes++;
                }
                case EventLogStore.EVENT_ALARM_DISMISSED -> {
                    snapshot.dismissed++;
                    row.dismissed++;
                }
                case EventLogStore.EVENT_ALARM_MISSED -> {
                    snapshot.missed++;
                    row.missed++;
                }
                case EventLogStore.EVENT_ALARM_DELETED -> {
                    snapshot.deleted++;
                    row.deleted++;
                }
                default -> {
                }
            }
        }

        snapshot.perAlarm.addAll(byKey.values());
        Collections.sort(snapshot.perAlarm, (a, b) -> Integer.compare(b.rings, a.rings));
        return snapshot;
    }
}
