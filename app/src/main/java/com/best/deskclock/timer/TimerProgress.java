// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import androidx.annotation.Nullable;

import com.best.deskclock.data.Timer;
import com.google.android.material.progressindicator.BaseProgressIndicator;

/**
 * Maps a timer's remaining time onto a progress indicator with millisecond resolution so the
 * indicator can advance smoothly between whole seconds.
 */
final class TimerProgress {

    private TimerProgress() {
    }

    static void apply(@Nullable BaseProgressIndicator<?> indicator, Timer timer, boolean animate) {
        if (indicator == null) {
            return;
        }

        final long totalLength = timer.getTotalLength();
        if (totalLength <= 0) {
            if (indicator.getProgress() != 0) {
                indicator.setProgressCompat(0, animate);
            }
            return;
        }

        final long remaining = Math.max(0L, timer.getRemainingTime());
        final int max;
        final int progress;
        if (totalLength > Integer.MAX_VALUE) {
            max = Integer.MAX_VALUE;
            progress = (int) (remaining * (double) Integer.MAX_VALUE / totalLength);
        } else {
            max = (int) totalLength;
            progress = (int) Math.min(remaining, max);
        }

        if (indicator.getMax() != max) {
            indicator.setMax(max);
        }
        if (indicator.getProgress() != progress) {
            indicator.setProgressCompat(progress, animate);
        }
    }
}
