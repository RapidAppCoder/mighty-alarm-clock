// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.stats;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.EventLogStore;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Formatted, filterable event-log dialog.
 */
public final class EventLogUi {

    private static final String FILTER_ALL = "*";

    private EventLogUi() {
    }

    public static void show(@NonNull Fragment fragment, @NonNull Runnable onExport) {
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
                if (events.isEmpty()) {
                    new MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.mighty_view_event_log)
                        .setMessage(R.string.mighty_event_log_empty)
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
                    return;
                }
                showLoaded(fragment, events, existingByUuid, onExport);
            });
        });
    }

    private static void showLoaded(@NonNull Fragment fragment,
                                   @NonNull List<EventLogStore.EventLogEntry> events,
                                   @NonNull Map<String, Alarm> existingByUuid,
                                   @NonNull Runnable onExport) {
        final Context context = fragment.requireContext();
        final View view = LayoutInflater.from(context).inflate(R.layout.mighty_event_log_dialog, null);
        final MaterialButtonToggleGroup windowGroup = view.findViewById(R.id.event_log_window_group);
        final Spinner typeSpinner = view.findViewById(R.id.event_log_type_filter);
        final Spinner alarmSpinner = view.findViewById(R.id.event_log_alarm_filter);
        final ListView listView = view.findViewById(R.id.event_log_list);

        final List<String> typeKeys = new ArrayList<>();
        typeKeys.add(FILTER_ALL);
        final List<String> typeLabels = new ArrayList<>();
        typeLabels.add(context.getString(R.string.mighty_event_log_filter_all_types));
        final Set<String> seenTypes = new LinkedHashSet<>();
        for (EventLogStore.EventLogEntry event : events) {
            if (!TextUtils.isEmpty(event.eventType)) {
                seenTypes.add(event.eventType);
            }
        }
        for (String type : seenTypes) {
            typeKeys.add(type);
            typeLabels.add(formatEventType(context, type));
        }
        typeSpinner.setAdapter(new ArrayAdapter<>(context,
            android.R.layout.simple_spinner_dropdown_item, typeLabels));

        final List<String> alarmKeys = new ArrayList<>();
        alarmKeys.add(FILTER_ALL);
        final List<String> alarmLabels = new ArrayList<>();
        alarmLabels.add(context.getString(R.string.mighty_event_log_filter_all_alarms));
        final Set<String> seenAlarms = new LinkedHashSet<>();
        for (EventLogStore.EventLogEntry event : events) {
            seenAlarms.add(alarmKey(event.alarmLabel));
        }
        final String untitled = context.getString(R.string.mighty_event_log_untitled_alarm);
        for (String key : seenAlarms) {
            alarmKeys.add(key);
            alarmLabels.add(key.isEmpty() ? untitled : key);
        }
        alarmSpinner.setAdapter(new ArrayAdapter<>(context,
            android.R.layout.simple_spinner_dropdown_item, alarmLabels));

        final List<CharSequence> rows = new ArrayList<>();
        final ArrayAdapter<CharSequence> adapter = new ArrayAdapter<>(context,
            R.layout.mighty_event_log_dialog_item, android.R.id.text1, rows) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                final View view = super.getView(position, convertView, parent);
                if (view instanceof TextView textView) {
                    textView.setMovementMethod(LinkMovementMethod.getInstance());
                    textView.setHighlightColor(Color.TRANSPARENT);
                }
                return view;
            }
        };
        listView.setAdapter(adapter);
        listView.setItemsCanFocus(true);

        final AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.mighty_view_event_log)
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.mighty_export_event_log, (d, which) -> onExport.run())
            .create();

        final Runnable refresh = () -> {
            rows.clear();
            rows.addAll(buildRows(fragment, dialog, existingByUuid, events,
                windowFromCheckedId(windowGroup.getCheckedButtonId()),
                typeKeys.get(Math.max(0, typeSpinner.getSelectedItemPosition())),
                alarmKeys.get(Math.max(0, alarmSpinner.getSelectedItemPosition()))));
            adapter.notifyDataSetChanged();
        };

        windowGroup.check(R.id.event_log_window_all);
        windowGroup.addOnButtonCheckedListener((g, checkedId, isChecked) -> {
            if (isChecked) {
                refresh.run();
            }
        });
        final AdapterView.OnItemSelectedListener spinnerListener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View itemView, int position, long id) {
                refresh.run();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        };
        typeSpinner.setOnItemSelectedListener(spinnerListener);
        alarmSpinner.setOnItemSelectedListener(spinnerListener);
        refresh.run();
        dialog.show();
        applyListDividers(dialog, listView);
    }

    @NonNull
    private static List<CharSequence> buildRows(@NonNull Fragment fragment,
                                                @NonNull AlertDialog dialog,
                                                @NonNull Map<String, Alarm> existingByUuid,
                                                @NonNull List<EventLogStore.EventLogEntry> events,
                                                @NonNull DeviceStats.Window window,
                                                @NonNull String typeKey,
                                                @NonNull String alarmKey) {
        final Context context = fragment.requireContext();
        final long start = DeviceStats.windowStartMillis(window, System.currentTimeMillis());
        final java.text.DateFormat timeFormat = android.text.format.DateFormat.getTimeFormat(context);
        final java.text.DateFormat dateFormat = android.text.format.DateFormat.getMediumDateFormat(context);
        final Calendar today = startOfDay(System.currentTimeMillis());
        final Calendar yesterday = (Calendar) today.clone();
        yesterday.add(Calendar.DAY_OF_MONTH, -1);

        final List<CharSequence> rows = new ArrayList<>();
        long lastDayStart = Long.MIN_VALUE;
        for (EventLogStore.EventLogEntry event : events) {
            if (event.timestamp < start) {
                continue;
            }
            if (!FILTER_ALL.equals(typeKey) && !typeKey.equals(event.eventType)) {
                continue;
            }
            if (!FILTER_ALL.equals(alarmKey) && !alarmKey.equals(alarmKey(event.alarmLabel))) {
                continue;
            }
            final long dayStart = startOfDay(event.timestamp).getTimeInMillis();
            if (dayStart != lastDayStart) {
                rows.add(formatDayHeader(context, event.timestamp, today, yesterday, dateFormat));
                lastDayStart = dayStart;
            }
            rows.add(formatEventRow(fragment, dialog, existingByUuid, event, timeFormat));
        }
        if (rows.isEmpty()) {
            rows.add(context.getString(R.string.mighty_event_log_filter_empty));
        }
        return rows;
    }

    @NonNull
    private static CharSequence formatDayHeader(@NonNull Context context, long timestamp,
                                                @NonNull Calendar today, @NonNull Calendar yesterday,
                                                @NonNull java.text.DateFormat dateFormat) {
        final Calendar day = startOfDay(timestamp);
        final String label;
        if (day.getTimeInMillis() == today.getTimeInMillis()) {
            label = context.getString(R.string.mighty_event_log_today);
        } else if (day.getTimeInMillis() == yesterday.getTimeInMillis()) {
            label = context.getString(R.string.mighty_event_log_yesterday);
        } else {
            label = dateFormat.format(new Date(timestamp));
        }
        final SpannableStringBuilder header = new SpannableStringBuilder(label);
        header.setSpan(new StyleSpan(Typeface.BOLD), 0, header.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return header;
    }

    @NonNull
    private static CharSequence formatEventRow(@NonNull Fragment fragment,
                                               @NonNull AlertDialog dialog,
                                               @NonNull Map<String, Alarm> existingByUuid,
                                               @NonNull EventLogStore.EventLogEntry event,
                                               @NonNull java.text.DateFormat timeFormat) {
        final Context context = fragment.requireContext();
        final String time = timeFormat.format(new Date(event.timestamp));
        final String type = formatEventType(context, event.eventType);
        final Alarm existing = AlarmLink.find(existingByUuid, event.alarmUuid);
        final String untitled = context.getString(R.string.mighty_event_log_untitled_alarm);
        final String label = AlarmLink.displayLabel(context, existing, event.alarmLabel, untitled);

        final SpannableStringBuilder row = new SpannableStringBuilder();
        row.append(time).append("  ");
        final int typeStart = row.length();
        row.append(type);
        highlightStatus(context, row, typeStart, row.length());
        row.append('\n');
        final int labelStart = row.length();
        row.append(label);
        if (existing != null) {
            AlarmLink.applyNameLink(row, labelStart, row.length(), context, fragment, dialog, existing);
        } else {
            row.setSpan(new StyleSpan(Typeface.BOLD), labelStart, row.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (!TextUtils.isEmpty(event.details)) {
            row.append('\n');
            final int detailsStart = row.length();
            row.append(event.details);
            final int muted = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY);
            row.setSpan(new ForegroundColorSpan(muted), detailsStart, row.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return row;
    }

    private static void highlightStatus(@NonNull Context context, @NonNull SpannableStringBuilder text,
                                        int start, int end) {
        final int color = MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorSecondary, Color.GRAY);
        text.setSpan(new ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    @NonNull
    static String formatEventType(@NonNull Context context, @Nullable String eventType) {
        if (eventType == null) {
            return "";
        }
        final int resId = switch (eventType) {
            case EventLogStore.EVENT_ALARM_FIRED -> R.string.mighty_event_log_type_fired;
            case EventLogStore.EVENT_ALARM_SNOOZED -> R.string.mighty_event_log_type_snoozed;
            case EventLogStore.EVENT_ALARM_DISMISSED -> R.string.mighty_event_log_type_dismissed;
            case EventLogStore.EVENT_ALARM_MISSED -> R.string.mighty_event_log_type_missed;
            case EventLogStore.EVENT_ALARM_DISABLED -> R.string.mighty_event_log_type_disabled;
            case EventLogStore.EVENT_ALARM_DELETED -> R.string.mighty_event_log_type_deleted;
            case EventLogStore.EVENT_ALARM_CREATED -> R.string.mighty_event_log_type_created;
            case EventLogStore.EVENT_ALARM_UPDATED -> R.string.mighty_event_log_type_updated;
            case EventLogStore.EVENT_STOPWATCH_STOPPED -> R.string.mighty_event_log_stopwatch_stopped;
            case EventLogStore.EVENT_WIFI_RULE_APPLIED -> R.string.mighty_event_log_type_wifi_rule;
            case EventLogStore.EVENT_WAKE_WINDOW -> R.string.mighty_event_log_type_wake_window;
            case EventLogStore.EVENT_ALARM_MOVED_TO_EXCHANGE -> R.string.mighty_event_log_type_moved_exchange;
            case EventLogStore.EVENT_ALARM_ACCEPTED_FROM_EXCHANGE -> R.string.mighty_event_log_type_accepted_exchange;
            case EventLogStore.EVENT_ALARM_IMPORTED_FROM_EXCHANGE -> R.string.mighty_event_log_type_imported_exchange;
            default -> 0;
        };
        return resId == 0 ? eventType : context.getString(resId);
    }

    @NonNull
    private static String alarmKey(@Nullable String label) {
        return label == null ? "" : label;
    }

    private static DeviceStats.Window windowFromCheckedId(int checkedId) {
        if (checkedId == R.id.event_log_window_today) {
            return DeviceStats.Window.TODAY;
        }
        if (checkedId == R.id.event_log_window_week) {
            return DeviceStats.Window.WEEK;
        }
        if (checkedId == R.id.event_log_window_month) {
            return DeviceStats.Window.MONTH;
        }
        return DeviceStats.Window.ALL;
    }

    @NonNull
    private static Calendar startOfDay(long timestampMs) {
        final Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(timestampMs);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal;
    }

    private static void applyListDividers(@NonNull androidx.appcompat.app.AlertDialog dialog,
                                          @NonNull ListView listView) {
        final TypedArray attributes = dialog.getContext()
            .obtainStyledAttributes(new int[]{android.R.attr.listDivider});
        final Drawable divider = attributes.getDrawable(0);
        attributes.recycle();
        if (divider == null) {
            return;
        }
        listView.setDivider(divider);
        final int intrinsicHeight = divider.getIntrinsicHeight();
        listView.setDividerHeight(intrinsicHeight > 0
            ? intrinsicHeight
            : Math.max(1, Math.round(dialog.getContext().getResources().getDisplayMetrics().density)));
    }
}
