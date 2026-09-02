// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.stats;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.EventLogStore;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;
import java.util.Map;

/**
 * Dialog showing time-windowed device statistics aggregated from the event log.
 */
public final class DeviceStatsUi {

    private DeviceStatsUi() {
    }

    public static void show(@NonNull Fragment fragment, @NonNull Runnable onReset) {
        final Context context = fragment.requireContext();
        final Context appContext = context.getApplicationContext();

        AppExecutors.getDiskIO().execute(() -> {
            final List<EventLogStore.EventLogEntry> events =
                EventLogStore.getEvents(appContext.getContentResolver());
            final Map<String, Alarm> existingByUuid = AlarmLink.loadExistingByUuid(appContext);
            AppExecutors.getMainThread().post(() -> {
                if (!fragment.isAdded()) {
                    return;
                }
                showLoaded(fragment, events, existingByUuid, onReset);
            });
        });
    }

    private static void showLoaded(@NonNull Fragment fragment,
                                   @NonNull List<EventLogStore.EventLogEntry> events,
                                   @NonNull Map<String, Alarm> existingByUuid,
                                   @NonNull Runnable onReset) {
        final Context context = fragment.requireContext();
        final View view = LayoutInflater.from(context).inflate(R.layout.mighty_device_stats_dialog, null);
        final MaterialButtonToggleGroup group = view.findViewById(R.id.stats_window_group);
        final TextView totalsView = view.findViewById(R.id.stats_totals);
        final TextView perAlarmTitle = view.findViewById(R.id.stats_per_alarm_title);
        final LinearLayout perAlarmList = view.findViewById(R.id.stats_per_alarm);

        final AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.mighty_device_stats_title)
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(R.string.mighty_reset_stats, (d, which) -> {
                DeviceStats.reset(context);
                onReset.run();
                show(fragment, onReset);
            })
            .create();

        final Runnable bind = () -> {
            final DeviceStats.Window window = windowFromCheckedId(group.getCheckedButtonId());
            bindSnapshot(fragment, dialog, totalsView, perAlarmTitle, perAlarmList, existingByUuid,
                DeviceStats.compute(events, DeviceStats.getStatsSince(context), window,
                    System.currentTimeMillis()));
        };

        group.check(R.id.stats_window_all);
        group.addOnButtonCheckedListener((g, checkedId, isChecked) -> {
            if (isChecked) {
                bind.run();
            }
        });
        bind.run();
        dialog.show();
    }

    private static DeviceStats.Window windowFromCheckedId(int checkedId) {
        if (checkedId == R.id.stats_window_today) {
            return DeviceStats.Window.TODAY;
        }
        if (checkedId == R.id.stats_window_week) {
            return DeviceStats.Window.WEEK;
        }
        if (checkedId == R.id.stats_window_month) {
            return DeviceStats.Window.MONTH;
        }
        return DeviceStats.Window.ALL;
    }

    private static void bindSnapshot(@NonNull Fragment fragment, @NonNull AlertDialog dialog,
                                     @NonNull TextView totalsView, @NonNull TextView perAlarmTitle,
                                     @NonNull LinearLayout perAlarmList,
                                     @NonNull Map<String, Alarm> existingByUuid,
                                     @NonNull DeviceStats.Snapshot snapshot) {
        final Context context = totalsView.getContext();
        totalsView.setText(context.getString(R.string.mighty_device_stats_totals,
            snapshot.rings, snapshot.snoozes, snapshot.dismissed, snapshot.missed, snapshot.deleted));

        perAlarmList.removeAllViews();
        if (snapshot.perAlarm.isEmpty()) {
            perAlarmTitle.setVisibility(View.GONE);
            final TextView empty = new TextView(context);
            empty.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
            empty.setText(R.string.mighty_device_stats_empty_window);
            perAlarmList.addView(empty);
            return;
        }

        perAlarmTitle.setVisibility(View.VISIBLE);
        final LayoutInflater inflater = LayoutInflater.from(context);
        final String untitled = context.getString(R.string.mighty_event_log_untitled_alarm);
        for (DeviceStats.PerAlarm row : snapshot.perAlarm) {
            perAlarmList.addView(createPerAlarmRow(fragment, dialog, inflater, perAlarmList,
                existingByUuid, row, untitled));
        }
    }

    @NonNull
    private static View createPerAlarmRow(@NonNull Fragment fragment, @NonNull AlertDialog dialog,
                                          @NonNull LayoutInflater inflater, @NonNull LinearLayout parent,
                                          @NonNull Map<String, Alarm> existingByUuid,
                                          @NonNull DeviceStats.PerAlarm row, @NonNull String untitled) {
        final Context context = parent.getContext();
        final View item = inflater.inflate(R.layout.mighty_device_stats_per_alarm_item, parent, false);
        final TextView nameView = item.findViewById(R.id.stats_alarm_name);
        final TextView countsView = item.findViewById(R.id.stats_alarm_counts);

        final Alarm existing = AlarmLink.find(existingByUuid, row.uuid);
        final String label = AlarmLink.displayLabel(context, existing, row.label, untitled);

        countsView.setText(context.getString(R.string.mighty_device_stats_per_alarm_counts,
            row.rings, row.snoozes, row.dismissed, row.missed));

        if (existing != null) {
            nameView.setText(AlarmLink.styleAsLink(context, label));
            nameView.setContentDescription(context.getString(R.string.mighty_device_stats_open_alarm, label));
            nameView.setOnClickListener(v -> AlarmLink.open(fragment, dialog, existing));
        } else {
            nameView.setText(label);
        }
        return item;
    }
}
