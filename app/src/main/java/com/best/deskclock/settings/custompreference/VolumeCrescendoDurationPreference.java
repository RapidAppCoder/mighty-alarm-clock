// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings.custompreference;

import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_VOLUME_CRESCENDO_DURATION;

import android.content.Context;
import android.util.AttributeSet;

import androidx.preference.DialogPreference;

import com.best.deskclock.R;
import com.best.deskclock.utils.VolumeCrescendoDurationSteps;

public class VolumeCrescendoDurationPreference extends DialogPreference {

    /**
     * Constructs a new VolumeCrescendoDurationPreference instance, used to manage user preferences
     * related to volume crescendo duration.
     *
     * @param context The application context in which this preference is used.
     * @param attrs   The attribute set from XML that may include custom parameters.
     */
    public VolumeCrescendoDurationPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setPersistent(true);
    }

    @Override
    public CharSequence getSummary() {
        return VolumeCrescendoDurationSteps.formatDuration(getContext(), getVolumeCrescendoDuration());
    }

    /**
     * Returns the currently persisted volume crescendo duration in seconds.
     *
     * @return The crescendo duration in seconds, or none if no value has been previously persisted.
     */
    public int getVolumeCrescendoDuration() {
        return getPersistedInt(DEFAULT_VOLUME_CRESCENDO_DURATION);
    }

    /**
     * Persists the volume crescendo duration in seconds.
     *
     * @param seconds The volume crescendo duration to be stored, in seconds.
     */
    public void setVolumeCrescendoDuration(int seconds) {
        persistInt(seconds);
        notifyChanged();
    }

}
