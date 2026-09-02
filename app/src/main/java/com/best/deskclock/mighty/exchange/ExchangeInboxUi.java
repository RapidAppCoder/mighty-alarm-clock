// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.exchange;

import android.app.Activity;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/**
 * Sequential accept/reject dialog for pending exchange imports.
 */
public final class ExchangeInboxUi {

    private static AlertDialog sDialog;

    private ExchangeInboxUi() {
    }

    /**
     * Shows the first pending import, if any. Accepting or rejecting advances to the next item.
     * {@code Later} dismisses without changing remaining entries.
     */
    public static void show(@NonNull Context context, @Nullable Runnable onChanged) {
        if (sDialog != null && sDialog.isShowing()) {
            return;
        }
        showNext(context, onChanged);
    }

    public static boolean isShowing() {
        return sDialog != null && sDialog.isShowing();
    }

    private static void showNext(@NonNull Context context, @Nullable Runnable onChanged) {
        if (!canShow(context)) {
            return;
        }

        final List<ExchangeManager.PendingImport> inbox = ExchangeManager.getInbox(context);
        if (inbox.isEmpty()) {
            if (onChanged != null) {
                onChanged.run();
            }
            return;
        }

        final ExchangeManager.PendingImport first = inbox.get(0);
        final String sender = first.fromDeviceName != null
            ? first.fromDeviceName
            : context.getString(R.string.mighty_exchange_unknown_sender);
        final String alarmSummary = formatAlarmSummary(first.alarmJson);
        final String message;
        if (first.toDeviceName != null && !first.toDeviceName.isEmpty()) {
            message = context.getString(R.string.mighty_exchange_inbox_item_message_to,
                first.folderName, sender, first.toDeviceName, alarmSummary);
        } else {
            message = context.getString(R.string.mighty_exchange_inbox_item_message,
                first.folderName, sender, alarmSummary);
        }

        final AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.mighty_exchange_inbox_title_count, inbox.size()))
            .setMessage(message)
            .setPositiveButton(R.string.mighty_accept, (d, which) -> {
                final Context appContext = context.getApplicationContext();
                AppExecutors.getDiskIO().execute(() -> {
                    ExchangeManager.acceptImport(appContext, first);
                    AppExecutors.getMainThread().post(() -> {
                        if (onChanged != null) {
                            onChanged.run();
                        }
                        showNext(context, onChanged);
                    });
                });
            })
            .setNegativeButton(R.string.mighty_reject, (d, which) -> {
                ExchangeManager.rejectImport(context, first);
                if (onChanged != null) {
                    onChanged.run();
                }
                showNext(context, onChanged);
            })
            .setNeutralButton(R.string.mighty_later, null)
            .create();

        dialog.setOnDismissListener(d -> {
            if (sDialog == d) {
                sDialog = null;
            }
        });
        sDialog = dialog;
        dialog.show();
    }

    private static boolean canShow(@NonNull Context context) {
        if (context instanceof Activity activity) {
            return !activity.isFinishing() && !activity.isDestroyed();
        }
        return true;
    }

    @NonNull
    private static String formatAlarmSummary(String alarmJson) {
        try {
            final JSONObject alarm = new JSONObject(alarmJson);
            final int hour = alarm.optInt("hour", 0);
            final int minutes = alarm.optInt("minutes", 0);
            final String label = alarm.optString("label", "");
            final String time = String.format(Locale.getDefault(), "%02d:%02d", hour, minutes);
            if (label.isEmpty()) {
                return time;
            }
            return time + " — " + label;
        } catch (JSONException e) {
            return alarmJson == null ? "" : alarmJson;
        }
    }
}
