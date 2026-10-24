// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import android.content.Context;

import com.best.deskclock.R;

import java.util.Locale;

/**
 * Maps slider positions to crescendo durations from off ({@code 0}) up to {@link #MAX_SECONDS}.
 * Steps are denser at low durations and sparser toward three minutes.
 */
public final class VolumeCrescendoDurationSteps {

    /** Maximum configurable crescendo duration (three minutes). */
    public static final int MAX_SECONDS = 180;

    /**
     * Durations in seconds for each slider step; index {@code 0} is off.
     */
    private static final int[] SECONDS_BY_STEP = {
        0,
        1, 2, 3, 4, 5, 6, 7, 8, 9, 10,
        12, 14, 16, 18, 20,
        25, 30, 35, 40, 45, 50,
        60, 72, 84, 96,
        120, 150, 180,
    };

    private VolumeCrescendoDurationSteps() {
    }

    public static int getStepCount() {
        return SECONDS_BY_STEP.length;
    }

    public static int getMaxStepIndex() {
        return SECONDS_BY_STEP.length - 1;
    }

    public static int secondsAtStep(int step) {
        if (step <= 0) {
            return 0;
        }
        if (step >= SECONDS_BY_STEP.length) {
            return MAX_SECONDS;
        }
        return SECONDS_BY_STEP[step];
    }

    /**
     * @return the slider step that best represents {@code seconds}; values above {@link #MAX_SECONDS}
     * map to the last step.
     */
    public static int stepForSeconds(int seconds) {
        if (seconds <= 0) {
            return 0;
        }
        if (seconds >= MAX_SECONDS) {
            return getMaxStepIndex();
        }

        int bestStep = 1;
        int bestDistance = Integer.MAX_VALUE;

        for (int step = 1; step < SECONDS_BY_STEP.length; step++) {
            int candidate = SECONDS_BY_STEP[step];
            int distance = Math.abs(candidate - seconds);
            if (distance < bestDistance) {
                bestDistance = distance;
                bestStep = step;
            }
        }

        return bestStep;
    }

    /**
     * @return a user-visible label for a duration in seconds (off, seconds only, or minutes + seconds).
     */
    public static CharSequence formatDuration(Context context, int seconds) {
        if (seconds <= 0) {
            return context.getString(R.string.label_off);
        }

        int minutes = seconds / 60;
        int remainderSeconds = seconds % 60;

        if (minutes > 0 && remainderSeconds > 0) {
            String minutesString = context.getResources().getQuantityString(R.plurals.minutes_short, minutes, minutes);
            String secondsString = remainderSeconds + " " + context.getString(R.string.seconds_label);
            return String.format(Locale.getDefault(), "%s %s", minutesString, secondsString);
        } else if (minutes > 0) {
            return context.getResources().getQuantityString(R.plurals.minutes_short, minutes, minutes);
        } else {
            return context.getResources().getQuantityString(R.plurals.seconds, seconds, seconds);
        }
    }
}
