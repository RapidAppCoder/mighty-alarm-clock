/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

import androidx.core.view.HapticFeedbackConstantsCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.best.deskclock.R;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Weekdays;
import com.best.deskclock.databinding.AlarmItemBinding;
import com.best.deskclock.mighty.tags.TagColorUtils;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.Tag;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.FormattedTextUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textview.MaterialTextView;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * ViewHolder for alarm items.
 */
public class AlarmItemViewHolder extends RecyclerView.ViewHolder {

    public static final float CLOCK_ENABLED_ALPHA = 1f;
    public static final float CLOCK_DISABLED_ALPHA = 0.6f;
    public static final int ALPHA_ANIMATION_DURATION = 300;
    public static final String SKELETON = "EEE MMM d";
    public static final String SKELETON_WITH_YEAR = "EEE MMM d yyyy";

    public final AlarmItemBinding mBinding;

    private final Calendar mLocalCalendar = Calendar.getInstance();
    public final SharedPreferences mPrefs;
    private final AlarmAdapter mAdapter;
    private AlarmItemHolder mItemHolder;
    private final Typeface mGeneralTypeface;
    private final Typeface mGeneralBoldTypeface;
    private final Locale mLocale;
    private final String mDatePattern;
    private final String mDatePatternWithYear;
    public int mItemPosition = 0;
    public int mTotalCount = 0;

    public AlarmItemViewHolder(AlarmItemBinding binding, AlarmAdapter alarmAdapter, SharedPreferences prefs, Typeface generalTypeface,
                               Typeface generalBoldTypeface, Locale locale, String datePattern, String datePatternWithYear) {

        super(binding.getRoot());

        final Context context = itemView.getContext();

        mBinding = binding;
        mAdapter = alarmAdapter;
        mPrefs = prefs;
        mGeneralTypeface = generalTypeface;
        mGeneralBoldTypeface = generalBoldTypeface;
        mLocale = locale;
        mDatePattern = datePattern;
        mDatePatternWithYear = datePatternWithYear;

        itemView.setOnClickListener(v ->
            mItemHolder.getAlarmTimeClickHandler().displayBottomSheetDialog(mItemHolder.item, false)
        );

        // Clock handler
        mBinding.digitalClock.setOnClickListener(v -> mItemHolder.getAlarmTimeClickHandler().onClockClicked(mItemHolder.item));
        mBinding.digitalClock.setOnLongClickListener(v -> {
            mItemHolder.getAlarmTimeClickHandler().onClockLongClicked(mItemHolder.item);
            return true;
        });

        // Upcoming date font
        mBinding.upcomingDate.setTypeface(mGeneralTypeface);

        // Preemptive dismiss / postpone buttons
        mBinding.preemptiveDismissButton.setBackground(ThemeUtils.pillRippleDrawable(context, Color.TRANSPARENT));
        mBinding.preemptiveDismissButton.setTypeface(mGeneralBoldTypeface);
        mBinding.preemptiveDismissButton.setOnClickListener(v -> {
            final AlarmInstance alarmInstance = mItemHolder.getAlarmInstance();
            if (alarmInstance != null) {
                Utils.performHapticFeedback(v, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
                mItemHolder.getAlarmTimeClickHandler().dismissAlarmInstance(mItemHolder, alarmInstance);
            }
        });

        mBinding.postpone1hButton.setBackground(ThemeUtils.pillRippleDrawable(context, Color.TRANSPARENT));
        mBinding.postpone1hButton.setTypeface(mGeneralBoldTypeface);
        mBinding.postpone1hButton.setOnClickListener(v -> onPostponeSnoozeClicked(v, 1));

        mBinding.postpone2hButton.setBackground(ThemeUtils.pillRippleDrawable(context, Color.TRANSPARENT));
        mBinding.postpone2hButton.setTypeface(mGeneralBoldTypeface);
        mBinding.postpone2hButton.setOnClickListener(v -> onPostponeSnoozeClicked(v, 2));
    }

    private void onPostponeSnoozeClicked(View v, int hours) {
        final AlarmInstance alarmInstance = mItemHolder.getAlarmInstance();
        if (alarmInstance == null) {
            return;
        }
        Utils.performHapticFeedback(v, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
        mItemHolder.getAlarmTimeClickHandler().postponeSnoozedAlarm(alarmInstance, hours);
    }

    public AlarmItemHolder getItemHolder() {
        return mItemHolder;
    }

    public void updateAlarmFont(Typeface alarmTypeface) {
        mBinding.digitalClock.setTypeface(alarmTypeface);
    }

    public void bind(final AlarmItemHolder itemHolder) {
        this.mItemHolder = itemHolder;
        final Alarm alarm = itemHolder.item;
        final AlarmInstance alarmInstance = itemHolder.getAlarmInstance();
        final Context context = itemView.getContext();

        bindExpressiveCardBackground();
        bindAlarmLabel(context, alarm);
        bindClock(alarm, alarmInstance);
        bindTags(context, alarm);
        bindOnOffSwitch(alarm);
        bindRepeatText(context, alarm, alarmInstance);
        bindUpcomingDate(alarm, alarmInstance);
        bindRepeatIndicator(alarm);
        bindPreemptiveDismissButton(context, alarm, alarmInstance);
        bindAlphaAnimation(alarm);

        itemView.setContentDescription(rowContentDescription(context, alarm));
    }

    private static String wakeWindowOffsetText(Context context, Alarm alarm) {
        final int minutes = Alarm.clampPickupWaitMinutes(alarm.pickupWaitMinutes);
        return minutes % 60 == 0
            ? context.getString(R.string.mighty_wake_window_offset_hours, minutes / 60)
            : context.getString(R.string.mighty_wake_window_offset_minutes, minutes);
    }

    private String rowContentDescription(Context context, Alarm alarm) {
        final String clock = String.valueOf(mBinding.digitalClock.getText());
        final String label = alarm.getLabelOrDefault(context);
        if (!alarm.pickupWaitEnabled) {
            return clock + " " + label;
        }
        return clock + " " + context.getString(R.string.mighty_wake_window_list_description,
            wakeWindowOffsetText(context, alarm)) + " " + label;
    }

    private void bindTags(Context context, Alarm alarm) {
        final ChipGroup chipGroup = mBinding.alarmTags;
        chipGroup.removeAllViews();

        if (alarm.id == Alarm.INVALID_ID) {
            chipGroup.setVisibility(GONE);
            return;
        }

        final List<Tag> tags = Tag.getTagsForAlarm(context.getContentResolver(), alarm.id);
        final boolean hasStatus = alarm.exchangeStatus == Alarm.EXCHANGE_MOVED
            || alarm.exchangeStatus == Alarm.EXCHANGE_ACCEPTED;
        final boolean wakeWindow = alarm.pickupWaitEnabled;
        if (tags.isEmpty() && !hasStatus && !wakeWindow) {
            chipGroup.setVisibility(GONE);
            return;
        }

        final float density = context.getResources().getDisplayMetrics().density;
        if (wakeWindow) {
            addWakeWindowOffset(context, chipGroup, density, wakeWindowOffsetText(context, alarm));
        }
        if (alarm.exchangeStatus == Alarm.EXCHANGE_MOVED) {
            addStatusChip(context, chipGroup, density,
                context.getString(R.string.mighty_exchange_status_moved),
                com.google.android.material.R.attr.colorSecondaryContainer,
                com.google.android.material.R.attr.colorOnSecondaryContainer);
        } else if (alarm.exchangeStatus == Alarm.EXCHANGE_ACCEPTED) {
            addStatusChip(context, chipGroup, density,
                context.getString(R.string.mighty_exchange_status_accepted),
                com.google.android.material.R.attr.colorPrimaryContainer,
                com.google.android.material.R.attr.colorOnPrimaryContainer);
        }
        for (Tag tag : tags) {
            final int bg = TagColorUtils.displayColor(tag);
            final int fg = TagColorUtils.contrastingTextColor(bg);
            addChip(context, chipGroup, density, tag.name, bg, fg);
        }
        chipGroup.setVisibility(VISIBLE);
    }

    private void addWakeWindowOffset(Context context, ChipGroup chipGroup, float density, String text) {
        final MaterialTextView offset = new MaterialTextView(context);
        offset.setText(text);
        offset.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant, Color.BLACK));
        offset.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        offset.setIncludeFontPadding(false);
        offset.setGravity(Gravity.CENTER_VERTICAL);
        offset.setMinHeight((int) (22f * density));
        offset.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        chipGroup.addView(offset, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addStatusChip(Context context, ChipGroup chipGroup, float density, String text,
                               int backgroundAttr, int foregroundAttr) {
        final int bg = MaterialColors.getColor(context, backgroundAttr, Color.GRAY);
        final int fg = MaterialColors.getColor(context, foregroundAttr, Color.BLACK);
        addChip(context, chipGroup, density, text, bg, fg);
    }

    private void addChip(Context context, ChipGroup chipGroup, float density, String text, int bg, int fg) {
        final Chip chip = new Chip(context);
        chip.setText(text);
        chip.setClickable(false);
        chip.setCheckable(false);
        chip.setFocusable(false);
        chip.setEnsureMinTouchTargetSize(false);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        chip.setChipMinHeight(22f * density);
        chip.setChipBackgroundColor(ColorStateList.valueOf(bg));
        chip.setTextColor(fg);
        chip.setChipStrokeWidth(0f);
        chipGroup.addView(chip, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void bindExpressiveCardBackground() {
        if (mAdapter == null) {
            return;
        }

        int position = getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION) {
            return;
        }

        final int totalCount = mAdapter.getItemCount();
        this.mItemPosition = position;
        this.mTotalCount = totalCount;

        if (mItemHolder != null && mItemHolder.lingeringAtTop) {
            itemView.setBackground(lingeringCardBackground(itemView.getContext(), position, totalCount));
            return;
        }

        Drawable.ConstantState bgState;

        if (mAdapter.isUseExpressiveBackground()) {
            if (totalCount <= 1) {
                bgState = mAdapter.getBgSingle();
            } else if (position == 0) {
                bgState = mAdapter.getBgTop();
            } else if (position == totalCount - 1) {
                bgState = mAdapter.getBgBottom();
            } else {
                bgState = mAdapter.getBgMiddle();
            }
        } else {
            // Tablet / Landscape
            bgState = mAdapter.getBgStandard();
        }

        if (bgState != null) {
            itemView.setBackground(bgState.newDrawable());
        }
    }

    /** Tints a card that is only still at the top because it rang a moment ago. */
    private Drawable lingeringCardBackground(Context context, int position, int totalCount) {
        final int color = MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorPrimaryContainer, Color.TRANSPARENT);
        final Drawable card;
        if (!mAdapter.isUseExpressiveBackground() || totalCount <= 1) {
            card = ThemeUtils.expressiveCardBackgroundWithColor(context, 0, 1, color);
        } else if (position == 0) {
            card = ThemeUtils.expressiveCardBackgroundWithColor(context, 0, 3, color);
        } else if (position == totalCount - 1) {
            card = ThemeUtils.expressiveCardBackgroundWithColor(context, 2, 3, color);
        } else {
            card = ThemeUtils.expressiveCardBackgroundWithColor(context, 1, 3, color);
        }
        return ThemeUtils.rippleDrawable(context, card);
    }

    private void bindAlarmLabel(Context context, Alarm alarm) {
        if (alarm.label == null || alarm.label.isEmpty()) {
            mBinding.alarmLabel.setVisibility(GONE);
            return;
        }

        Typeface typeface = alarm.enabled ? mGeneralBoldTypeface : mGeneralTypeface;

        mBinding.alarmLabel.setTypeface(typeface);
        mBinding.alarmLabel.setText(alarm.label);
        mBinding.alarmLabel.setVisibility(VISIBLE);
        mBinding.alarmLabel.setContentDescription(context.getString(R.string.label_description) + " " + alarm.label);
    }

    private void bindOnOffSwitch(Alarm alarm) {
        if (RingtoneUtils.RINGTONE_SILENT.equals(alarm.alert)) {
            mBinding.onOffButton.setThumbIconResource(R.drawable.ic_ringtone_silent_filled);
        } else {
            mBinding.onOffButton.setThumbIconResource(R.drawable.alarm_switch_thumb_icon);
        }

        mBinding.onOffButton.setOnCheckedChangeListener(null);
        mBinding.onOffButton.setChecked(alarm.enabled);
        mBinding.onOffButton.setOnCheckedChangeListener((compoundButton, checked) -> {
            mItemHolder.getAlarmTimeClickHandler().setAlarmEnabled(mItemHolder.item, checked);
            if (checked) {
                Utils.performHapticFeedback(compoundButton, HapticFeedbackConstantsCompat.VIRTUAL_KEY);

                compoundButton.postDelayed(() ->
                    Utils.performHapticFeedback(compoundButton, HapticFeedbackConstantsCompat.VIRTUAL_KEY), 50);
            } else {
                Utils.performHapticFeedback(compoundButton, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
            }
        });
    }

    private void bindClock(Alarm alarm, AlarmInstance alarmInstance) {
        mBinding.digitalClock.refreshFormat();
        // While a wake window is open the list still shows the start time. The offset beside
        // the clock says how much later it may ring; the deadline stays a sort key only.
        if (alarm.pickupWaitEnabled
            && alarmInstance != null
            && alarmInstance.mId > 0
            && alarmInstance.mAlarmState == AlarmInstance.PICKUP_WAIT_STATE) {
            final Calendar start = alarmInstance.getAlarmTime();
            mBinding.digitalClock.setTime(start.get(Calendar.HOUR_OF_DAY), start.get(Calendar.MINUTE));
            return;
        }
        // Show when the alarm will actually ring next (instance / snooze / interval drift),
        // not only the configured template hour:minute.
        final Calendar next = alarm.getSortableNextAlarmTime(alarmInstance, Calendar.getInstance());
        mBinding.digitalClock.setTime(next.get(Calendar.HOUR_OF_DAY), next.get(Calendar.MINUTE));
    }

    private void bindRepeatText(Context context, Alarm alarm, AlarmInstance alarmInstance) {
        if (alarmInstance != null
            && alarm.canPreemptivelyDismiss(context)
            && alarm.instanceState == AlarmInstance.SNOOZE_STATE) {
            mBinding.daysOfWeek.setTypeface(mGeneralBoldTypeface);
            mBinding.daysOfWeek.setText(context.getString(R.string.alarm_alert_snooze_until,
                AlarmUtils.getAlarmText(context, alarmInstance, false)));
        } else if (alarm.isIntervalRepeating()) {
            mBinding.daysOfWeek.setTypeface(mGeneralTypeface);
            mBinding.daysOfWeek.setText(formatIntervalSummary(context, alarm));
        } else if (alarmInstance != null && alarm.daysOfWeek.isRepeating()) {
            setRepeatingDaysDescription(context, alarm, alarmInstance);
        } else if (alarm.isSpecifiedDate()) {
            setSpecifiedDateDescription(context, alarm);
        } else {
            setNonRepeatingDefaultDescription(context, alarm);
        }
    }

    private static String formatIntervalSummary(Context context, Alarm alarm) {
        final String base;
        final int unit = alarm.effectiveRepeatIntervalUnit();
        if (unit == Alarm.REPEAT_INTERVAL_UNIT_DAYS) {
            final int days = Math.max(1, alarm.repeatIntervalMinutes / (24 * 60));
            base = context.getResources().getQuantityString(
                R.plurals.mighty_interval_summary_days, days, days);
        } else if (unit == Alarm.REPEAT_INTERVAL_UNIT_HOURS) {
            base = context.getString(R.string.mighty_interval_summary_hours,
                Math.max(1, alarm.repeatIntervalMinutes / 60));
        } else {
            base = context.getString(R.string.mighty_interval_summary_minutes, alarm.repeatIntervalMinutes);
        }
        final String withMax = alarm.repeatMaxCount > 0
            ? context.getString(R.string.mighty_interval_summary_with_max, base, alarm.repeatMaxCount)
            : base;
        if (alarm.isSpecifiedDate() && !alarm.isDateInThePast()) {
            return context.getString(R.string.mighty_interval_summary_with_date,
                AlarmUtils.formatAlarmDate(alarm), withMax);
        }
        return withMax;
    }

    private void bindRepeatIndicator(Alarm alarm) {
        mBinding.repeatIndicator.setVisibility(alarm.isRecurring() ? VISIBLE : GONE);
    }

    private void bindUpcomingDate(Alarm alarm, AlarmInstance alarmInstance) {
        // Keep the large clock size consistent for every row; the date sits on its own line.
        mBinding.digitalClock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 48);

        if (!alarm.enabled) {
            mBinding.upcomingDate.setVisibility(GONE);
            return;
        }

        final Calendar now = Calendar.getInstance();
        final Calendar nextAlarmTime = alarm.getSortableNextAlarmTime(alarmInstance, now);

        // Weekday repeats: days-of-week line covers near-term days; only show a date far out.
        // Interval / dated alarms: show the date whenever the next ring is not today, so a
        // drifted time like 00:40 is not mistaken for tonight.
        final boolean showDate;
        if (alarm.daysOfWeek.isRepeating() && !alarm.isIntervalRepeating()) {
            final long diffInDays = TimeUnit.MILLISECONDS.toDays(
                nextAlarmTime.getTimeInMillis() - now.getTimeInMillis());
            showDate = diffInDays >= 6;
        } else {
            showDate = !isSameCalendarDay(now, nextAlarmTime);
        }

        if (!showDate) {
            mBinding.upcomingDate.setVisibility(GONE);
            return;
        }

        boolean isDifferentYear = now.get(Calendar.YEAR) != nextAlarmTime.get(Calendar.YEAR);
        String formattedDate = DateFormat.format(isDifferentYear ? mDatePatternWithYear : mDatePattern, nextAlarmTime).toString();
        mBinding.upcomingDate.setText(FormattedTextUtils.capitalizeFirstLetter(formattedDate, mLocale));
        mBinding.upcomingDate.setVisibility(VISIBLE);
    }

    private static boolean isSameCalendarDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
            && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private void bindPreemptiveDismissButton(Context context, Alarm alarm, AlarmInstance alarmInstance) {
        final boolean isSnoozed = alarmInstance != null && alarm.instanceState == AlarmInstance.SNOOZE_STATE;
        final boolean hideDismiss = AlarmVisualCache.isDismissed(alarm.id);
        final boolean canBindDismiss = !hideDismiss
            && alarm.canPreemptivelyDismiss(context)
            && alarmInstance != null;

        if (!canBindDismiss && !isSnoozed) {
            mBinding.preemptiveActions.setVisibility(GONE);
            return;
        }

        mBinding.preemptiveActions.setVisibility(VISIBLE);

        if (isSnoozed) {
            final String label1h = context.getString(R.string.mighty_skip_next_occurrence_hours, 1);
            final String label2h = context.getString(R.string.mighty_skip_next_occurrence_hours, 2);
            mBinding.postpone1hButton.setText(label1h);
            mBinding.postpone1hButton.setContentDescription(
                context.getString(R.string.mighty_postpone_snooze_content_description, 1));
            mBinding.postpone1hButton.setVisibility(VISIBLE);

            mBinding.postpone2hButton.setText(label2h);
            mBinding.postpone2hButton.setContentDescription(
                context.getString(R.string.mighty_postpone_snooze_content_description, 2));
            mBinding.postpone2hButton.setVisibility(VISIBLE);
        } else {
            mBinding.postpone1hButton.setVisibility(GONE);
            mBinding.postpone2hButton.setVisibility(GONE);
        }

        if (!canBindDismiss) {
            mBinding.preemptiveDismissButton.setVisibility(GONE);
            return;
        }

        final String dismissText = formatPreemptiveDismissLabel(context, alarm, alarmInstance);
        mBinding.preemptiveDismissButton.setText(dismissText);
        if (alarm.isRecurring() && !alarm.isDeleteAfterUse()) {
            mBinding.preemptiveDismissButton.setContentDescription(
                context.getString(R.string.mighty_skip_next_occurrence_content_description, dismissText));
        } else {
            mBinding.preemptiveDismissButton.setContentDescription(dismissText);
        }
        mBinding.preemptiveDismissButton.setVisibility(VISIBLE);
    }

    /**
     * Label for the preemptive dismiss / skip-to-next control.
     * Recurring alarms show how far ahead the occurrence after the skipped one is (e.g. "+2d").
     */
    private static String formatPreemptiveDismissLabel(Context context, Alarm alarm,
                                                       AlarmInstance alarmInstance) {
        if (alarm.isDeleteAfterUse()) {
            return context.getString(R.string.alarm_alert_dismiss_and_delete_text_button);
        }
        if (!alarm.isRecurring()) {
            return context.getString(R.string.alarm_alert_dismiss_text);
        }

        final Calendar currentOccurrence = alarmInstance.getAlarmTime();
        final Calendar nextOccurrence = alarm.getNextAlarmTime(currentOccurrence);
        final long diffMs = nextOccurrence.getTimeInMillis() - currentOccurrence.getTimeInMillis();
        if (diffMs <= 0) {
            return context.getString(R.string.alarm_alert_dismiss_text);
        }

        final int days = calendarDaysBetween(currentOccurrence, nextOccurrence);
        if (days >= 1) {
            return context.getString(R.string.mighty_skip_next_occurrence_days, days);
        }

        final long hours = TimeUnit.MILLISECONDS.toHours(diffMs);
        if (hours >= 1) {
            return context.getString(R.string.mighty_skip_next_occurrence_hours, hours);
        }

        final long minutes = Math.max(1, TimeUnit.MILLISECONDS.toMinutes(diffMs));
        return context.getString(R.string.mighty_skip_next_occurrence_minutes, minutes);
    }

    private static int calendarDaysBetween(Calendar from, Calendar to) {
        final Calendar start = (Calendar) from.clone();
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);

        final Calendar end = (Calendar) to.clone();
        end.set(Calendar.HOUR_OF_DAY, 0);
        end.set(Calendar.MINUTE, 0);
        end.set(Calendar.SECOND, 0);
        end.set(Calendar.MILLISECOND, 0);

        return (int) TimeUnit.MILLISECONDS.toDays(end.getTimeInMillis() - start.getTimeInMillis());
    }

    private void bindAlphaAnimation(Alarm alarm) {
        float targetAlpha = alarm.enabled ? CLOCK_ENABLED_ALPHA : CLOCK_DISABLED_ALPHA;

        mBinding.alarmLabel.animate().cancel();
        mBinding.digitalClock.animate().cancel();
        mBinding.daysOfWeek.animate().cancel();
        mBinding.repeatIndicator.animate().cancel();

        if (mBinding.digitalClock.getAlpha() == targetAlpha) {
            return;
        }

        if (!itemView.isAttachedToWindow()) {
            mBinding.alarmLabel.setAlpha(targetAlpha);
            mBinding.digitalClock.setAlpha(targetAlpha);
            mBinding.daysOfWeek.setAlpha(targetAlpha);
            mBinding.repeatIndicator.setAlpha(targetAlpha);
            return;
        }

        mBinding.alarmLabel.animate().alpha(targetAlpha).setDuration(ALPHA_ANIMATION_DURATION).start();
        mBinding.digitalClock.animate().alpha(targetAlpha).setDuration(ALPHA_ANIMATION_DURATION).start();
        mBinding.daysOfWeek.animate().alpha(targetAlpha).setDuration(ALPHA_ANIMATION_DURATION).start();
        mBinding.repeatIndicator.animate().alpha(targetAlpha).setDuration(ALPHA_ANIMATION_DURATION).start();
    }

    // ********************
    // ** HELPER METHODS **
    // ********************

    public void updateBackground() {
        bindExpressiveCardBackground();
    }

    private void setRepeatingDaysDescription(Context context, Alarm alarm, AlarmInstance alarmInstance) {
        Weekdays.Order weekdayOrder = SettingsDAO.getWeekdayOrder(mPrefs);
        String contentDesc = alarm.daysOfWeek.toAccessibilityString(context, weekdayOrder);
        CharSequence styledDaysText;

        if (isPauseEffectivelyActive(alarm, alarmInstance)) {
            String dateRangeStr = AlarmUtils.formatPauseDateRange(context, alarm.pauseStartDate, alarm.pauseEndDate);
            String pauseText = context.getString(R.string.pause_alarm_range, dateRangeStr);

            styledDaysText = pauseText;
            contentDesc = pauseText;
        } else if (alarm.enabled) {
            int nextAlarmDay = alarm.getNextAlarmDayOfWeek(alarmInstance);

            if (alarm.daysOfWeek.isAllDaysSelected()) {
                if (alarm.isRepeatDayStyleEnabled(mPrefs)) {
                    styledDaysText = alarm.daysOfWeek.toStyledString(context, weekdayOrder, false, nextAlarmDay);
                } else {
                    styledDaysText = alarm.daysOfWeek.toString(context, weekdayOrder);
                }
            } else {
                styledDaysText = alarm.daysOfWeek.toStyledString(context, weekdayOrder, false, nextAlarmDay);
            }
        } else {
            styledDaysText = alarm.daysOfWeek.toString(context, weekdayOrder);
        }

        setDaysOfWeekText(styledDaysText);
        mBinding.daysOfWeek.setContentDescription(contentDesc);
    }

    private boolean isPauseEffectivelyActive(Alarm alarm, AlarmInstance nextInstance) {
        if (!alarm.enabled || !alarm.isPauseSet() || nextInstance == null) {
            return false;
        }

        // Check if the pause is not already in the past
        if (AlarmUtils.isPauseExpired(alarm.pauseEndDate)) {
            return false;
        }

        // Check if the instance date is scheduled after the end of the pause
        return nextInstance.getAlarmTime().getTimeInMillis() > alarm.pauseEndDate;
    }

    private void setNonRepeatingDefaultDescription(Context context, Alarm alarm) {
        mLocalCalendar.setTimeInMillis(System.currentTimeMillis());

        if (alarm.isTomorrow(mLocalCalendar)) {
            setDaysOfWeekText(context.getString(R.string.alarm_tomorrow));
        } else {
            setDaysOfWeekText(context.getString(R.string.alarm_today));
        }
    }

    private void setSpecifiedDateDescription(Context context, Alarm alarm) {
        mLocalCalendar.setTimeInMillis(System.currentTimeMillis());

        if (Alarm.isSpecifiedDateTomorrow(alarm.year, alarm.month, alarm.day)) {
            setDaysOfWeekText(context.getString(R.string.alarm_tomorrow));
        } else if (alarm.isDateInThePast()) {
            setDaysOfWeekText(getTodayOrTomorrowBasedOnTime(context, alarm, mLocalCalendar));
        } else {
            setDaysOfWeekText(context.getString(R.string.alarm_scheduled_for, AlarmUtils.formatAlarmDate(alarm)));
        }
    }

    private void setDaysOfWeekText(CharSequence text) {
        mBinding.daysOfWeek.setTypeface(mGeneralTypeface);
        mBinding.daysOfWeek.setText(text);
    }

    private String getTodayOrTomorrowBasedOnTime(Context context, Alarm alarm, Calendar now) {
        // Used when the date has passed, the new alarm will be scheduled either the same day
        // or the next day depending on the time.
        // The text is therefore updated accordingly.
        return context.getString(alarm.isTimeBeforeOrEqual(now) ? R.string.alarm_tomorrow : R.string.alarm_today);
    }

}
