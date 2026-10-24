// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_VOLUME_CRESCENDO_DURATION;
import static com.best.deskclock.utils.VolumeCrescendoDurationSteps.formatDuration;
import static com.best.deskclock.utils.VolumeCrescendoDurationSteps.getMaxStepIndex;
import static com.best.deskclock.utils.VolumeCrescendoDurationSteps.secondsAtStep;
import static com.best.deskclock.utils.VolumeCrescendoDurationSteps.stepForSeconds;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.R;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.VolumeCrescendoDurationDialogBinding;
import com.best.deskclock.uicomponents.CustomDialog;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;
import com.google.android.material.slider.Slider;

/**
 * DialogFragment to set the volume crescendo duration for alarms and timers.
 */
public class VolumeCrescendoDurationDialogFragment extends DialogFragment {

    /**
     * The tag that identifies instances of VolumeCrescendoDurationDialogFragment in the fragment manager.
     */
    private static final String TAG = "set_volume_crescendo_duration_dialog";

    private static final String VOLUME_CRESCENDO_DURATION = "volume_crescendo_duration_";
    private static final String ARG_PREF_KEY = VOLUME_CRESCENDO_DURATION + "arg_pref_key";
    private static final String ARG_SLIDER_STEP = VOLUME_CRESCENDO_DURATION + "arg_slider_step";

    public static final String RESULT_PREF_KEY = VOLUME_CRESCENDO_DURATION + "result_pref_key";
    public static final String REQUEST_KEY = VOLUME_CRESCENDO_DURATION + "request_key";
    public static final String VOLUME_CRESCENDO_DURATION_VALUE = VOLUME_CRESCENDO_DURATION + "value";

    private VolumeCrescendoDurationDialogBinding mBinding;

    private String mPrefKey;
    private Button mDefaultButton;
    private Typeface mTypeFace;
    private int mInitialStep;

    /**
     * Creates a new instance for the settings screen.
     *
     * @param key               The shared preference key used to identify the setting.
     * @param crescendoDuration The crescendo duration in seconds.
     */
    public static VolumeCrescendoDurationDialogFragment newInstance(String key, int crescendoDuration) {
        Bundle args = new Bundle();
        args.putString(ARG_PREF_KEY, key);
        args.putInt(ARG_SLIDER_STEP, stepForSeconds(crescendoDuration));

        VolumeCrescendoDurationDialogFragment frag = new VolumeCrescendoDurationDialogFragment();
        frag.setArguments(args);
        return frag;
    }

    /**
     * Creates a new instance for a specific alarm.
     *
     * @param crescendoDuration The crescendo duration in seconds.
     */
    public static VolumeCrescendoDurationDialogFragment newInstance(int crescendoDuration) {
        final Bundle args = new Bundle();
        args.putInt(ARG_SLIDER_STEP, stepForSeconds(crescendoDuration));

        final VolumeCrescendoDurationDialogFragment fragment = new VolumeCrescendoDurationDialogFragment();
        fragment.setArguments(args);
        return fragment;
    }

    /**
     * Displays {@link VolumeCrescendoDurationDialogFragment}.
     */
    public static void show(FragmentManager manager, VolumeCrescendoDurationDialogFragment fragment) {
        Utils.showDialogFragment(manager, fragment, TAG);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(ARG_SLIDER_STEP, (int) mBinding.crescendoSlider.getValue());
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        SharedPreferences prefs = getDefaultSharedPreferences(requireContext());
        mTypeFace = ThemeUtils.loadFont(SettingsDAO.getGeneralFont(prefs));

        final Bundle args = requireArguments();

        mPrefKey = args.getString(ARG_PREF_KEY, null);
        mInitialStep = args.getInt(ARG_SLIDER_STEP, 0);
        if (savedInstanceState != null) {
            mInitialStep = savedInstanceState.getInt(ARG_SLIDER_STEP, mInitialStep);
        }

        mBinding = VolumeCrescendoDurationDialogBinding.inflate(getLayoutInflater());

        mBinding.crescendoValue.setTypeface(mTypeFace);
        mBinding.crescendoSliderMinLabel.setTypeface(mTypeFace);
        mBinding.crescendoSliderMaxLabel.setTypeface(mTypeFace);
        mBinding.crescendoSliderMaxLabel.setText(
            formatDuration(requireContext(), secondsAtStep(getMaxStepIndex())));

        mBinding.crescendoSlider.setValueFrom(0);
        mBinding.crescendoSlider.setValueTo(getMaxStepIndex());
        mBinding.crescendoSlider.setStepSize(1);
        mBinding.crescendoSlider.setValue(mInitialStep);

        updateValueLabel(mInitialStep);

        mBinding.crescendoSlider.addOnChangeListener(this::onSliderChanged);

        return CustomDialog.create(
            requireContext(),
            null,
            mPrefKey != null ? null : AppCompatResources.getDrawable(requireContext(), R.drawable.ic_crescendo),
            getString(R.string.crescendo_duration_title),
            null,
            mBinding.getRoot(),
            getString(android.R.string.ok),
            (d, w) -> applyVolumeCrescendoDurationInSeconds(secondsAtStep((int) mBinding.crescendoSlider.getValue())),
            getString(android.R.string.cancel),
            null,
            getString(R.string.label_default),
            (d, w) -> {
                mBinding.crescendoSlider.setValue(0);
                applyVolumeCrescendoDurationInSeconds(DEFAULT_VOLUME_CRESCENDO_DURATION);
            },
            alertDialog -> {
                mDefaultButton = alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL);
                updateDefaultButtonState((int) mBinding.crescendoSlider.getValue());
            },
            CustomDialog.SoftInputMode.NONE
        );
    }

    @Override
    public void onDestroyView() {
        if (mBinding != null) {
            mBinding.crescendoSlider.clearOnChangeListeners();
        }

        mBinding = null;
        mDefaultButton = null;
        mTypeFace = null;

        super.onDestroyView();
    }

    private void onSliderChanged(Slider slider, float value, boolean fromUser) {
        updateValueLabel((int) value);
        updateDefaultButtonState((int) value);
    }

    private void updateValueLabel(int step) {
        mBinding.crescendoValue.setText(formatDuration(requireContext(), secondsAtStep(step)));
    }

    private void updateDefaultButtonState(int step) {
        if (mDefaultButton != null) {
            mDefaultButton.setEnabled(secondsAtStep(step) != DEFAULT_VOLUME_CRESCENDO_DURATION);
        }
    }

    private void applyVolumeCrescendoDurationInSeconds(int crescendoDurationInSeconds) {
        Bundle result = new Bundle();
        result.putInt(VOLUME_CRESCENDO_DURATION_VALUE, crescendoDurationInSeconds);

        if (mPrefKey != null) {
            result.putString(RESULT_PREF_KEY, requireArguments().getString(ARG_PREF_KEY));
        }

        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
    }
}
