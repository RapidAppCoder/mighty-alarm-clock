// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.stats;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.alarms.AlarmEditBottomSheetFragment;
import com.best.deskclock.provider.Alarm;
import com.google.android.material.color.MaterialColors;

import java.util.HashMap;
import java.util.Map;

/**
 * Shared lookup and navigation for existing alarms referenced from Mighty dialogs.
 */
public final class AlarmLink {

    private AlarmLink() {
    }

    @NonNull
    public static Map<String, Alarm> loadExistingByUuid(@NonNull Context context) {
        final Map<String, Alarm> byUuid = new HashMap<>();
        for (Alarm alarm : Alarm.getAlarms(context.getContentResolver(), null)) {
            if (!TextUtils.isEmpty(alarm.stableUuid)) {
                byUuid.put(alarm.stableUuid, alarm);
            }
        }
        return byUuid;
    }

    @Nullable
    public static Alarm find(@NonNull Map<String, Alarm> existingByUuid, @Nullable String uuid) {
        if (TextUtils.isEmpty(uuid)) {
            return null;
        }
        return existingByUuid.get(uuid);
    }

    @NonNull
    public static String displayLabel(@NonNull Context context, @Nullable Alarm existing,
                                      @Nullable String fallbackLabel, @NonNull String untitled) {
        if (existing != null && !TextUtils.isEmpty(existing.label)) {
            return existing.label;
        }
        if (!TextUtils.isEmpty(fallbackLabel)) {
            return fallbackLabel;
        }
        return untitled;
    }

    @NonNull
    public static CharSequence styleAsLink(@NonNull Context context, @NonNull String label) {
        final SpannableString text = new SpannableString(label);
        final int color = linkColor(context);
        text.setSpan(new ForegroundColorSpan(color), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new StyleSpan(Typeface.BOLD), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new UnderlineSpan(), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    public static void applyNameLink(@NonNull SpannableStringBuilder text, int start, int end,
                                     @NonNull Context context, @NonNull Fragment fragment,
                                     @NonNull Dialog hostDialog, @NonNull Alarm alarm) {
        final int color = linkColor(context);
        text.setSpan(new ClickableSpan() {
            @Override
            public void onClick(@NonNull View widget) {
                open(fragment, hostDialog, alarm);
            }

            @Override
            public void updateDrawState(@NonNull TextPaint ds) {
                ds.setColor(color);
                ds.setFakeBoldText(true);
                ds.setUnderlineText(true);
            }
        }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    public static void open(@NonNull Fragment fragment, @NonNull Dialog hostDialog,
                            @NonNull Alarm alarm) {
        if (!fragment.isAdded()) {
            return;
        }
        final FragmentManager fragmentManager = fragment.getParentFragmentManager();
        hostDialog.hide();
        fragmentManager.registerFragmentLifecycleCallbacks(new FragmentManager.FragmentLifecycleCallbacks() {
            @Override
            public void onFragmentDestroyed(@NonNull FragmentManager fm, @NonNull Fragment destroyed) {
                if (!(destroyed instanceof AlarmEditBottomSheetFragment)) {
                    return;
                }
                fm.unregisterFragmentLifecycleCallbacks(this);
                if (fragment.isAdded() && hostDialog.getWindow() != null) {
                    hostDialog.show();
                }
            }
        }, false);
        final AlarmEditBottomSheetFragment sheet =
            AlarmEditBottomSheetFragment.newInstance(alarm, alarm.id, fragment.getTag(), false);
        AlarmEditBottomSheetFragment.show(fragmentManager, sheet);
    }

    private static int linkColor(@NonNull Context context) {
        return MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK);
    }
}
