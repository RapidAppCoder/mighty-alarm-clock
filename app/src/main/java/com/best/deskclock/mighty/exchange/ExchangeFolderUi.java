// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.exchange;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.ArrayAdapter;
import android.widget.ListView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.google.android.material.color.MaterialColors;

import java.util.Calendar;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Shared labels and list styling for exchange-folder pickers.
 */
public final class ExchangeFolderUi {

    public interface LatestOtherCallback {
        void onLatestOther(int folderIndex, @NonNull ExchangeManager.OtherPresence presence);
    }

    private ExchangeFolderUi() {
    }

    @NonNull
    public static ArrayAdapter<CharSequence> createListAdapter(@NonNull Context context,
                                                               @NonNull List<CharSequence> items) {
        return new ArrayAdapter<>(context, R.layout.mighty_exchange_folder_dialog_item,
            android.R.id.text1, items);
    }

    /**
     * Reads presence files one folder at a time and delivers each result on the main thread.
     */
    public static void loadLatestOthersAsync(@NonNull Context context,
                                             @NonNull List<ExchangeManager.ExchangeFolder> folders,
                                             @NonNull LatestOtherCallback callback) {
        final Context appContext = context.getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            for (int i = 0; i < folders.size(); i++) {
                final int folderIndex = i;
                final ExchangeManager.OtherPresence presence =
                    ExchangeManager.getOtherPresence(appContext, folders.get(i));
                AppExecutors.getMainThread().post(() -> callback.onLatestOther(folderIndex, presence));
            }
        });
    }

    @NonNull
    public static CharSequence joinLines(@NonNull CharSequence... lines) {
        final SpannableStringBuilder builder = new SpannableStringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                builder.append('\n');
            }
            builder.append(lines[i]);
        }
        return builder;
    }

    @NonNull
    public static CharSequence styleAsSetting(@NonNull Context context, @NonNull CharSequence label) {
        final SpannableStringBuilder text = new SpannableStringBuilder(label);
        final int color = MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorSecondary, Color.GRAY);
        text.setSpan(new ForegroundColorSpan(color), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new StyleSpan(Typeface.ITALIC), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    @NonNull
    public static CharSequence formatImportPolicy(@NonNull Context context,
                                                  @NonNull ExchangeManager.ImportPolicy policy) {
        final String label = policy == ExchangeManager.ImportPolicy.AUTO
            ? context.getString(R.string.mighty_exchange_import_policy_auto)
            : context.getString(R.string.mighty_exchange_import_policy_ask);
        return styleAsSetting(context, label);
    }

    @NonNull
    public static CharSequence formatLastParticipantAge(@NonNull Context context,
                                                       @NonNull ExchangeManager.OtherPresence presence) {
        if (presence.latest == null) {
            return context.getString(R.string.mighty_exchange_no_other_participants);
        }
        final String deviceName = TextUtils.isEmpty(presence.latest.deviceName)
            ? context.getString(R.string.mighty_exchange_unknown_sender)
            : presence.latest.deviceName;
        final int daysAgo = calendarDaysAgo(presence.latest.lastSeenAt);
        final String age;
        if (daysAgo <= 0) {
            final int hours = hoursAgo(presence.latest.lastSeenAt);
            if (hours < 1) {
                final int minutes = Math.max(1, minutesAgo(presence.latest.lastSeenAt));
                age = context.getResources().getQuantityString(
                    R.plurals.mighty_exchange_last_participant_minutes_ago, minutes, deviceName, minutes);
            } else {
                age = context.getResources().getQuantityString(
                    R.plurals.mighty_exchange_last_participant_hours_ago, hours, deviceName, hours);
            }
        } else {
            age = context.getResources().getQuantityString(
                R.plurals.mighty_exchange_last_participant_days_ago, daysAgo, deviceName, daysAgo);
        }
        final SpannableStringBuilder result = new SpannableStringBuilder(age);
        highlightDeviceName(context, result, deviceName);
        final int extra = presence.extraCount();
        if (extra > 0) {
            result.append(' ');
            result.append(context.getResources().getQuantityString(
                R.plurals.mighty_exchange_more_participants, extra, extra));
        }
        return result;
    }

    private static void highlightDeviceName(@NonNull Context context,
                                            @NonNull SpannableStringBuilder text,
                                            @NonNull String deviceName) {
        final int start = text.toString().indexOf(deviceName);
        if (start < 0) {
            return;
        }
        final int end = start + deviceName.length();
        final int color = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK);
        text.setSpan(new ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    public static void applyListDividers(@NonNull AlertDialog dialog) {
        final ListView listView = dialog.getListView();
        if (listView == null) {
            return;
        }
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

    private static int hoursAgo(long timestampMs) {
        return (int) elapsedUnit(timestampMs, TimeUnit.HOURS);
    }

    private static int minutesAgo(long timestampMs) {
        return (int) elapsedUnit(timestampMs, TimeUnit.MINUTES);
    }

    private static long elapsedUnit(long timestampMs, TimeUnit unit) {
        final long elapsed = System.currentTimeMillis() - timestampMs;
        if (elapsed <= 0L) {
            return 0L;
        }
        return unit.convert(elapsed, TimeUnit.MILLISECONDS);
    }

    private static int calendarDaysAgo(long timestampMs) {
        final Calendar then = Calendar.getInstance();
        then.setTimeInMillis(timestampMs);
        then.set(Calendar.HOUR_OF_DAY, 0);
        then.set(Calendar.MINUTE, 0);
        then.set(Calendar.SECOND, 0);
        then.set(Calendar.MILLISECOND, 0);

        final Calendar now = Calendar.getInstance();
        now.set(Calendar.HOUR_OF_DAY, 0);
        now.set(Calendar.MINUTE, 0);
        now.set(Calendar.SECOND, 0);
        now.set(Calendar.MILLISECOND, 0);

        if (!then.before(now)) {
            return 0;
        }

        int days = 0;
        while (then.before(now)) {
            then.add(Calendar.DAY_OF_MONTH, 1);
            days++;
        }
        return days;
    }
}
