/*
 * Copyright (C) 2015 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.alarms;

import static android.view.View.GONE;
import static android.view.View.INVISIBLE;
import static android.view.View.VISIBLE;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;
import static com.best.deskclock.settings.PreferencesDefaultValues.SORT_ALARM_BY_NAME;
import static com.best.deskclock.settings.PreferencesDefaultValues.SORT_ALARM_BY_NEXT_ALARM_TIME;
import static com.best.deskclock.settings.PreferencesDefaultValues.SORT_ALARM_MANUALLY;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_FONT;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_LIST_EXTRA_SORT;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_LIST_FILTER_ENABLED;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_LIST_FILTER_ONE_SHOT;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_LIST_FILTER_REPEATING;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_LIST_FILTER_TAG_ID;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_LIST_SEARCH_HISTORY;
import static com.best.deskclock.settings.PreferencesKeys.KEY_DISPLAY_LOW_ALARM_VOLUME_WARNING;
import static com.best.deskclock.uidata.UiDataModel.Tab.ALARMS;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Filter;
import android.widget.Filterable;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.view.HapticFeedbackConstantsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.LifecycleOwner;
import androidx.loader.app.LoaderManager;
import androidx.loader.content.Loader;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;
import androidx.transition.ChangeBounds;
import androidx.transition.Fade;
import androidx.transition.Transition;
import androidx.transition.TransitionManager;
import androidx.transition.TransitionSet;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.DeskClockFragment;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.AlarmFragmentBinding;
import com.best.deskclock.dialogfragment.AlarmDelayPickerDialogFragment;
import com.best.deskclock.dialogfragment.AlarmVolumeDialogFragment;
import com.best.deskclock.dialogfragment.MaterialTimePickerDialogFragment;
import com.best.deskclock.dialogfragment.SpinnerTimePickerDialogFragment;
import com.best.deskclock.events.Events;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.Tag;
import com.best.deskclock.mighty.tags.TagColorUtils;
import com.best.deskclock.uicomponents.CustomTooltip;
import com.best.deskclock.uicomponents.EmptyViewController;
import com.best.deskclock.uicomponents.toast.SnackbarManager;
import com.best.deskclock.uicomponents.toast.ToastManager;
import com.best.deskclock.uidata.UiDataModel;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.ThemeUtils;
import com.best.deskclock.utils.Utils;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.timepicker.MaterialTimePicker;

import org.json.JSONArray;
import org.json.JSONException;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A fragment that displays a list of alarm time and allows interaction with them.
 */
public final class AlarmFragment extends DeskClockFragment
    implements LoaderManager.LoaderCallbacks<Cursor>, ScrollHandler, AlarmTouchContract {

    // This extra is used when receiving an intent to create an alarm, but no alarm details
    // have been passed in, so the alarm page should start the process of creating a new alarm.
    public static final String ALARM_CREATE_NEW_INTENT_EXTRA = "deskclock.create.new";

    // This extra is used when receiving an intent to scroll to specific alarm. If alarm
    // can not be found, and toast message will pop up that the alarm has be deleted.
    public static final String SCROLL_TO_ALARM_INTENT_EXTRA = "deskclock.scroll.to.alarm";

    // Opens the alarm editor for the parcelable Alarm stored under this extra.
    public static final String EDIT_ALARM_INTENT_EXTRA = "deskclock.edit.alarm";

    private static final String KEY_SELECTED_ALARM = "key_selected_alarm";

    private static final String KEY_SIDE_BUTTONS_VISIBLE = "side_buttons_visible";

    private static final int SEARCH_HISTORY_MAX = 10;

    private AlarmFragmentBinding mBinding;

    private SharedPreferences mPrefs;
    private DisplayMetrics mDisplayMetrics;
    private Typeface mAlarmTypeface;

    // Updates "Today/Tomorrow" in the UI when midnight passes.
    private final Runnable mMidnightUpdater = new MidnightRunnable();

    private boolean mIsTablet;
    private boolean mIsLandscape;
    private boolean mIs24HourFormat;
    private boolean mIsLowAlarmVolumeWarningEnabled;
    private boolean mSideButtonsVisible = false;
    private boolean mIsUiTransitioning = false;
    private boolean mIsReordering = false;
    private boolean mAreSettingsChanged = false;
    private final SharedPreferences.OnSharedPreferenceChangeListener mPrefListener = (prefs, key) -> {
        if (key != null) {
            switch (key) {
                case KEY_ALARM_FONT, KEY_DISPLAY_LOW_ALARM_VOLUME_WARNING -> {

                    mAreSettingsChanged = true;

                    if (isResumed()) {
                        applySettingsChanges();
                    }
                }
            }
        }
    };

    // Data
    private Loader<?> mCursorLoader;
    private Alarm mPendingAlarmToEdit = null;
    private boolean mPendingAlarmToEditIsNew = true;
    private long mScrollToAlarmId = Alarm.INVALID_ID;
    private long mCurrentUpdateToken;
    private String mLastSortOrder = null;

    // Search/filter state (persisted to SharedPreferences so it survives app restarts)
    private List<AlarmItemHolder> mAllItemHolders = new ArrayList<>();
    private String mSearchQuery = "";
    private final List<String> mSearchHistory = new ArrayList<>();
    /** Rows currently shown in the history dropdown. Rebuilt before each refresh. */
    private final List<String> mVisibleSearchHistory = new ArrayList<>();
    private SearchHistoryAdapter mSearchHistoryAdapter;
    private int mSearchHistoryRevision;
    private boolean mSuppressHistorySelection;
    private boolean mFilterEnabledOnly = false;
    private boolean mFilterRepeatingOnly = false;
    private boolean mFilterOneShotOnly = false;
    private int mExtraSortMode = 0; // 0=default, 1=ring count desc, 2=created desc, 3=updated desc, 4=next alarm time asc
    /** How long a just-top or just-rung alarm stays at the top of a chronological list. */
    private static final long RECENT_TOP_HOLD_MS = 3 * 60 * 1000L;
    /** Alarm ids pinned to the top, oldest pin first. A fresh pin is moved to the end. */
    private final LinkedHashMap<Long, Long> mRecentTopExpiry = new LinkedHashMap<>();
    /** Subset of {@link #mRecentTopExpiry} that should use the overdue highlight color. */
    private final Set<Long> mRecentTopHighlightIds = new HashSet<>();
    /** Soonest alarm plus any firing or snoozing alarm, from the previous chronological sort. */
    private final Set<Long> mPreviousImminentIds = new HashSet<>();
    /** List head from the previous {@link #sortByNextAlarmTime} pass (natural order, no pins). */
    private Long mPreviousTopAlarmId = null;
    /** Firing or snoozing alarms from the previous {@link #sortByNextAlarmTime} pass. */
    private final Set<Long> mPreviousFiringOrSnoozedIds = new HashSet<>();
    /** Spinner sentinel: show every alarm regardless of tags. */
    private static final long FILTER_TAG_ALL = Tag.INVALID_ID;
    /** Spinner sentinel: show only alarms that have no tags assigned. */
    private static final long FILTER_TAG_UNTAGGED = -2L;

    private long mFilterTagId = FILTER_TAG_ALL;
    private Set<Long> mFilterTagAlarmIds = null; // whitelist of alarm ids for the active tag filter, or null if inactive
    /** Uppercased, space-separated tag names keyed by alarm id; rebuilt when associations change. */
    private Map<Long, String> mAlarmTagSearchText;
    /** Suppresses preference writes while restoring UI state from SharedPreferences. */
    private boolean mRestoringFilterUi = false;
    /** Tag ids corresponding to spinner positions 2..n (loaded asynchronously). */
    private List<Long> mTagFilterSpinnerIds = new ArrayList<>();

    // Controllers
    private AlarmAdapter mItemAdapter;
    private AlarmUpdateHandler mAlarmUpdateHandler;
    private EmptyViewController mEmptyViewController;
    private AlarmTimeClickHandler mAlarmTimeClickHandler;

    private final BroadcastReceiver mVolumeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (RingtoneUtils.VOLUME_CHANGED_ACTION.equals(intent.getAction())) {
                updateWarningBannerVisibility();
            }
        }
    };

    /**
     * The public no-arg constructor required by all fragments.
     */
    public AlarmFragment() {
        super(ALARMS);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mPrefs = getDefaultSharedPreferences(requireContext());
        mDisplayMetrics = getResources().getDisplayMetrics();
        mIsTablet = ThemeUtils.isTablet();
        mIsLandscape = ThemeUtils.isLandscape();

        if (savedInstanceState != null) {
            mSideButtonsVisible = savedInstanceState.getBoolean(KEY_SIDE_BUTTONS_VISIBLE, false);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        super.onCreateView(inflater, container, savedInstanceState);

        mBinding = AlarmFragmentBinding.inflate(inflater, container, false);

        mBinding.alarmVolumeWarningBanner.volumeWarningButton.setOnClickListener(v -> {
                Utils.performHapticFeedback(v, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
                RingtoneUtils.fixAlarmStreamLow(requireContext());
            }
        );

        mEmptyViewController = new EmptyViewController(mBinding.alarmRootView, mBinding.alarmRecyclerView, mBinding.alarmEmptyView);
        mAlarmUpdateHandler = new AlarmUpdateHandler(requireContext(), this, mBinding.alarmRootView);
        mAlarmTimeClickHandler = new AlarmTimeClickHandler(this, mAlarmUpdateHandler);

        final GestureDetector gestureDetector = new GestureDetector(requireContext(), new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(@NonNull MotionEvent e) {
                hideSideButtonsWithFabAnimation();
                return true;
            }
        });

        mBinding.alarmRootView.setOnClickListener(v -> hideSideButtonsWithFabAnimation());

        mBinding.alarmRecyclerView.setOnTouchListener((v, event) -> {
            gestureDetector.onTouchEvent(event);
            return false;
        });

        mBinding.alarmRecyclerView.setLayoutManager(getLayoutManager());

        mBinding.alarmRecyclerView.addItemDecoration(new GridSpacingItemDecoration(requireContext(), mDisplayMetrics));

        RecyclerView.ItemAnimator animator = mBinding.alarmRecyclerView.getItemAnimator();
        if (animator instanceof SimpleItemAnimator) {
            // Disable flash/blinking during updates (notifyItemChanged)
            ((SimpleItemAnimator) animator).setSupportsChangeAnimations(false);
        }

        // Schedule a runnable to update the "Today/Tomorrow" values displayed for non-repeating
        // alarms when midnight passes.
        UiDataModel.getUiDataModel().addMidnightCallback(mMidnightUpdater, 100);

        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        refreshSettings();
        String generalFontPath = SettingsDAO.getGeneralFont(mPrefs);
        Typeface generalTypeface = ThemeUtils.loadFont(generalFontPath);
        Typeface generalBoldTypeface = ThemeUtils.boldTypeface(generalFontPath);

        mBinding.alarmVolumeWarningBanner.volumeWarningText.setTypeface(generalBoldTypeface);
        mBinding.alarmVolumeWarningBanner.volumeWarningButton.setTypeface(generalBoldTypeface);

        mItemAdapter = new AlarmAdapter(requireContext(), mPrefs, generalTypeface, generalBoldTypeface, mAlarmTypeface);

        mBinding.alarmRecyclerView.setAdapter(mItemAdapter);

        AlarmItemTouchHelper callback =
            new AlarmItemTouchHelper(requireContext(), this, mBinding.alarmRecyclerView, mIsTablet, mIsLandscape);

        ItemTouchHelper itemTouchHelper = new ItemTouchHelper(callback);

        if (ThemeUtils.areSystemAnimationsDisabled(requireContext())) {
            itemTouchHelper.attachToRecyclerView(null);
        } else {
            itemTouchHelper.attachToRecyclerView(mBinding.alarmRecyclerView);
        }

        mCursorLoader = LoaderManager.getInstance(this).initLoader(0, null, this);

        updateWarningBannerVisibility();

        if (savedInstanceState != null) {
            Alarm restoredAlarm = SdkUtils.isAtLeastAndroid13()
                ? savedInstanceState.getParcelable(KEY_SELECTED_ALARM, Alarm.class)
                : savedInstanceState.getParcelable(KEY_SELECTED_ALARM);

            if (restoredAlarm != null && mAlarmTimeClickHandler != null) {
                mAlarmTimeClickHandler.setSelectedAlarm(restoredAlarm);
            }
        }

        setupFragmentResultListeners();
        setupFilterBar();

        mPrefs.registerOnSharedPreferenceChangeListener(mPrefListener);
    }

    /**
     * Wires up the search field, filter chips, sort/tag spinners and reset control above the alarm list.
     */
    private void setupFilterBar() {
        restoreFilterStateFromPrefs();
        restoreSearchHistoryFromPrefs();

        mSearchHistoryAdapter = new SearchHistoryAdapter();
        refreshSearchHistoryAdapter();
        mBinding.alarmSearchEditText.setAdapter(mSearchHistoryAdapter);
        mBinding.alarmSearchEditText.setThreshold(0);

        mBinding.alarmSearchEditText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                mSearchQuery = s == null ? "" : s.toString();
                updateFilterResetVisibility();
                applyFilters();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        mBinding.alarmSearchEditText.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                || actionId == EditorInfo.IME_ACTION_DONE) {
                rememberSearchQuery();
                mBinding.alarmSearchEditText.dismissDropDown();
                return true;
            }
            return false;
        });

        mBinding.alarmSearchEditText.setOnFocusChangeListener((v, hasFocus) -> {
            if (mRestoringFilterUi) {
                return;
            }
            if (hasFocus) {
                showSearchHistoryDropdown();
            } else {
                rememberSearchQuery();
            }
        });

        mBinding.alarmSearchEditText.setOnClickListener(v -> {
            if (!mRestoringFilterUi) {
                showSearchHistoryDropdown();
            }
        });

        mBinding.alarmSearchEditText.setOnItemClickListener((parent, view, position, id) -> {
            if (mSuppressHistorySelection) {
                mSuppressHistorySelection = false;
                return;
            }
            rememberSearchQuery();
            mBinding.alarmSearchEditText.dismissDropDown();
        });

        mRestoringFilterUi = true;
        mBinding.alarmFilterChipEnabled.setChecked(mFilterEnabledOnly);
        mBinding.alarmFilterChipRepeating.setChecked(mFilterRepeatingOnly);
        mBinding.alarmFilterChipOneShot.setChecked(mFilterOneShotOnly);
        mBinding.alarmSortSpinner.setSelection(mExtraSortMode, false);
        mRestoringFilterUi = false;

        mBinding.alarmFilterChipEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (mRestoringFilterUi) {
                return;
            }
            mFilterEnabledOnly = isChecked;
            persistFilterState();
            updateFilterResetVisibility();
            applyFilters();
        });

        mBinding.alarmFilterChipRepeating.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (mRestoringFilterUi) {
                return;
            }
            mFilterRepeatingOnly = isChecked;
            if (isChecked && mFilterOneShotOnly) {
                mFilterOneShotOnly = false;
                mRestoringFilterUi = true;
                mBinding.alarmFilterChipOneShot.setChecked(false);
                mRestoringFilterUi = false;
            }
            persistFilterState();
            updateFilterResetVisibility();
            applyFilters();
        });

        mBinding.alarmFilterChipOneShot.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (mRestoringFilterUi) {
                return;
            }
            mFilterOneShotOnly = isChecked;
            if (isChecked && mFilterRepeatingOnly) {
                mFilterRepeatingOnly = false;
                mRestoringFilterUi = true;
                mBinding.alarmFilterChipRepeating.setChecked(false);
                mRestoringFilterUi = false;
            }
            persistFilterState();
            updateFilterResetVisibility();
            applyFilters();
        });

        mBinding.alarmFilterChipReset.setOnClickListener(v -> resetFilters());

        mBinding.alarmSortSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (mRestoringFilterUi) {
                    return;
                }
                mExtraSortMode = position;
                persistFilterState();
                updateFilterResetVisibility();
                applyFilters();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        updateFilterResetVisibility();
        setupTagFilterSpinner();
    }

    private void restoreFilterStateFromPrefs() {
        mFilterEnabledOnly = mPrefs.getBoolean(KEY_ALARM_LIST_FILTER_ENABLED, false);
        mFilterRepeatingOnly = mPrefs.getBoolean(KEY_ALARM_LIST_FILTER_REPEATING, false);
        mFilterOneShotOnly = mPrefs.getBoolean(KEY_ALARM_LIST_FILTER_ONE_SHOT, false);
        mExtraSortMode = mPrefs.getInt(KEY_ALARM_LIST_EXTRA_SORT, 0);
        mFilterTagId = mPrefs.getLong(KEY_ALARM_LIST_FILTER_TAG_ID, FILTER_TAG_ALL);

        // Repeating and one-shot are mutually exclusive.
        if (mFilterRepeatingOnly && mFilterOneShotOnly) {
            mFilterOneShotOnly = false;
        }
        if (mExtraSortMode < 0 || mExtraSortMode > 4) {
            mExtraSortMode = 0;
        }
    }

    private void persistFilterState() {
        mPrefs.edit()
            .putBoolean(KEY_ALARM_LIST_FILTER_ENABLED, mFilterEnabledOnly)
            .putBoolean(KEY_ALARM_LIST_FILTER_REPEATING, mFilterRepeatingOnly)
            .putBoolean(KEY_ALARM_LIST_FILTER_ONE_SHOT, mFilterOneShotOnly)
            .putInt(KEY_ALARM_LIST_EXTRA_SORT, mExtraSortMode)
            .putLong(KEY_ALARM_LIST_FILTER_TAG_ID, mFilterTagId)
            .apply();
    }

    private void resetFilters() {
        mRestoringFilterUi = true;
        mFilterEnabledOnly = false;
        mFilterRepeatingOnly = false;
        mFilterOneShotOnly = false;
        // Keep mExtraSortMode / sort spinner as-is — reset clears filters only.
        mFilterTagId = FILTER_TAG_ALL;
        mFilterTagAlarmIds = null;
        mSearchQuery = "";

        mBinding.alarmSearchEditText.setText("");
        mBinding.alarmSearchEditText.dismissDropDown();
        mBinding.alarmFilterChipEnabled.setChecked(false);
        mBinding.alarmFilterChipRepeating.setChecked(false);
        mBinding.alarmFilterChipOneShot.setChecked(false);
        if (mBinding.alarmTagSpinner.getAdapter() != null
            && mBinding.alarmTagSpinner.getAdapter().getCount() > 0) {
            mBinding.alarmTagSpinner.setSelection(0, false);
        }
        mRestoringFilterUi = false;

        persistFilterState();
        updateFilterResetVisibility();
        applyFilters();
    }

    private void updateFilterResetVisibility() {
        if (mBinding == null) {
            return;
        }
        final boolean hasActiveFilter = mFilterEnabledOnly
            || mFilterRepeatingOnly
            || mFilterOneShotOnly
            || mFilterTagId != FILTER_TAG_ALL
            || (mSearchQuery != null && !mSearchQuery.trim().isEmpty());
        mBinding.alarmFilterChipReset.setVisibility(hasActiveFilter ? VISIBLE : GONE);
    }

    private void restoreSearchHistoryFromPrefs() {
        mSearchHistory.clear();
        final String raw = mPrefs.getString(KEY_ALARM_LIST_SEARCH_HISTORY, "[]");
        try {
            final JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length() && mSearchHistory.size() < SEARCH_HISTORY_MAX; i++) {
                final String item = array.optString(i, "").trim();
                if (!item.isEmpty()) {
                    mSearchHistory.add(item);
                }
            }
        } catch (JSONException ignored) {
        }
    }

    private void persistSearchHistory() {
        final JSONArray array = new JSONArray();
        for (String item : mSearchHistory) {
            array.put(item);
        }
        mPrefs.edit().putString(KEY_ALARM_LIST_SEARCH_HISTORY, array.toString()).apply();
    }

    /**
     * Records the current search text as the most recent history entry, if it is non-blank.
     * Duplicates (case-insensitive) are moved to the front rather than stored twice.
     */
    private void rememberSearchQuery() {
        if (mBinding == null) {
            return;
        }
        final CharSequence text = mBinding.alarmSearchEditText.getText();
        final String query = text == null ? "" : text.toString().trim();
        if (query.isEmpty()) {
            return;
        }

        for (int i = mSearchHistory.size() - 1; i >= 0; i--) {
            if (mSearchHistory.get(i).equalsIgnoreCase(query)) {
                mSearchHistory.remove(i);
            }
        }
        mSearchHistory.add(0, query);
        while (mSearchHistory.size() > SEARCH_HISTORY_MAX) {
            mSearchHistory.remove(mSearchHistory.size() - 1);
        }
        persistSearchHistory();
        refreshSearchHistoryAdapter();
    }

    /**
     * Keeps the current search text when an existing alarm is opened for editing.
     * Tapping a list row does not move focus off the search field, so the usual
     * focus-loss save does not run.
     */
    void rememberSearchQueryForEdit() {
        rememberSearchQuery();
        if (mBinding != null) {
            mBinding.alarmSearchEditText.dismissDropDown();
        }
    }

    private void removeSearchHistoryEntry(String query) {
        if (query == null || mBinding == null) {
            return;
        }
        boolean removed = false;
        for (int i = mSearchHistory.size() - 1; i >= 0; i--) {
            if (query.equals(mSearchHistory.get(i))) {
                mSearchHistory.remove(i);
                removed = true;
            }
        }
        if (!removed) {
            return;
        }
        persistSearchHistory();
        refreshSearchHistoryAdapter();
        if (mVisibleSearchHistory.isEmpty()) {
            mBinding.alarmSearchEditText.dismissDropDown();
        } else if (mBinding.alarmSearchEditText.isPopupShowing()) {
            // Rebuild after the click returns, so the popup measures the remaining rows.
            mBinding.alarmSearchEditText.post(this::showSearchHistoryDropdown);
        }
    }

    private void selectSearchHistoryEntry(String query) {
        if (mBinding == null || query == null) {
            return;
        }
        mBinding.alarmSearchEditText.setText(query);
        mBinding.alarmSearchEditText.setSelection(query.length());
        rememberSearchQuery();
        mBinding.alarmSearchEditText.dismissDropDown();
    }

    private final class SearchHistoryAdapter extends BaseAdapter implements Filterable {
        private final LayoutInflater mInflater = LayoutInflater.from(requireContext());
        private final Filter mFilter = new Filter() {
            @Override
            protected FilterResults performFiltering(CharSequence constraint) {
                final int revision = mSearchHistoryRevision;
                final List<String> source;
                synchronized (mSearchHistory) {
                    source = new ArrayList<>(mSearchHistory);
                }
                final FilterResults results = new FilterResults();
                final List<String> filtered = filterSearchHistory(source, constraint);
                results.values = new HistoryFilterPayload(revision, filtered);
                results.count = filtered.size();
                return results;
            }

            @Override
            protected void publishResults(CharSequence constraint, FilterResults results) {
                if (!(results.values instanceof HistoryFilterPayload payload)
                    || payload.revision != mSearchHistoryRevision) {
                    return;
                }
                mVisibleSearchHistory.clear();
                mVisibleSearchHistory.addAll(payload.items);
                notifyDataSetChanged();
            }
        };

        @Override
        public int getCount() {
            return mVisibleSearchHistory.size();
        }

        @Override
        public String getItem(int position) {
            return mVisibleSearchHistory.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            return bindHistoryRow(convertView, parent, position);
        }

        @Override
        public View getDropDownView(int position, View convertView, ViewGroup parent) {
            return bindHistoryRow(convertView, parent, position);
        }

        @Override
        public @NonNull Filter getFilter() {
            return mFilter;
        }

        private View bindHistoryRow(View convertView, ViewGroup parent, int position) {
            final View view = convertView != null
                ? convertView
                : mInflater.inflate(R.layout.alarm_search_history_item, parent, false);
            final String item = getItem(position);
            final TextView text = view.findViewById(android.R.id.text1);
            text.setText(item);
            text.setOnClickListener(v -> selectSearchHistoryEntry(item));
            view.findViewById(R.id.alarm_search_history_delete).setOnClickListener(v -> {
                mSuppressHistorySelection = true;
                Utils.performHapticFeedback(v, HapticFeedbackConstantsCompat.VIRTUAL_KEY);
                // After this click returns, otherwise the open popup keeps the old row layout.
                v.post(() -> removeSearchHistoryEntry(item));
            });
            return view;
        }
    }

    private static final class HistoryFilterPayload {
        final int revision;
        final List<String> items;

        HistoryFilterPayload(int revision, List<String> items) {
            this.revision = revision;
            this.items = items;
        }
    }

    /**
     * Same prefix match as {@link ArrayAdapter}: the whole entry or any word may start
     * with the current search text.
     */
    private static List<String> filterSearchHistory(List<String> source, CharSequence constraint) {
        if (constraint == null || constraint.length() == 0) {
            return new ArrayList<>(source);
        }
        final String prefix = constraint.toString().toLowerCase(Locale.getDefault());
        final List<String> filtered = new ArrayList<>();
        for (String item : source) {
            final String value = item.toLowerCase(Locale.getDefault());
            if (value.startsWith(prefix)) {
                filtered.add(item);
                continue;
            }
            for (String word : value.split(" ")) {
                if (word.startsWith(prefix)) {
                    filtered.add(item);
                    break;
                }
            }
        }
        return filtered;
    }

    private void refreshSearchHistoryAdapter() {
        mSearchHistoryRevision++;
        final CharSequence constraint = mBinding == null
            ? ""
            : mBinding.alarmSearchEditText.getText();
        final List<String> source;
        synchronized (mSearchHistory) {
            source = new ArrayList<>(mSearchHistory);
        }
        mVisibleSearchHistory.clear();
        mVisibleSearchHistory.addAll(filterSearchHistory(source, constraint));
        if (mSearchHistoryAdapter != null) {
            mSearchHistoryAdapter.notifyDataSetChanged();
        }
    }

    private void showSearchHistoryDropdown() {
        if (mBinding == null || mSearchHistory.isEmpty()) {
            return;
        }
        mBinding.alarmSearchEditText.post(() -> {
            if (mBinding != null && mBinding.alarmSearchEditText.isAttachedToWindow()) {
                mBinding.alarmSearchEditText.showDropDown();
            }
        });
    }

    /**
     * Loads every user-defined {@link Tag} in the background and populates
     * {@code alarmTagSpinner} with "All tags", "No tags", then each tag's name.
     */
    private void setupTagFilterSpinner() {
        final Context context = requireContext();
        final ContentResolver cr = context.getContentResolver();
        final long savedTagId = mFilterTagId;

        AppExecutors.getDiskIO().execute(() -> {
            final List<Tag> tags = Tag.getTags(cr);

            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null) {
                    return;
                }

                final List<String> labels = new ArrayList<>();
                final List<Long> tagIds = new ArrayList<>();
                labels.add(getString(R.string.mighty_tag_filter_labeled,
                    getString(R.string.mighty_tag_filter_all)));
                labels.add(getString(R.string.mighty_tag_filter_labeled,
                    getString(R.string.mighty_tag_filter_untagged)));
                for (Tag tag : tags) {
                    labels.add(getString(R.string.mighty_tag_filter_labeled, tag.name));
                    tagIds.add(tag.id);
                }
                mTagFilterSpinnerIds = tagIds;

                final ArrayAdapter<String> adapter =
                    new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, labels);
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);

                mRestoringFilterUi = true;
                mBinding.alarmTagSpinner.setAdapter(adapter);

                int selectedPosition = 0;
                if (savedTagId == FILTER_TAG_UNTAGGED) {
                    selectedPosition = 1;
                } else if (savedTagId != FILTER_TAG_ALL) {
                    for (int i = 0; i < tagIds.size(); i++) {
                        if (tagIds.get(i) == savedTagId) {
                            selectedPosition = i + 2;
                            break;
                        }
                    }
                    // Saved tag was deleted — fall back to "all".
                    if (selectedPosition == 0 && savedTagId != FILTER_TAG_ALL) {
                        mFilterTagId = FILTER_TAG_ALL;
                        persistFilterState();
                    }
                }
                mBinding.alarmTagSpinner.setSelection(selectedPosition, false);

                mBinding.alarmTagSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                        if (mRestoringFilterUi) {
                            return;
                        }
                        if (position == 0) {
                            mFilterTagId = FILTER_TAG_ALL;
                            mFilterTagAlarmIds = null;
                            persistFilterState();
                            updateFilterResetVisibility();
                            applyFilters();
                        } else if (position == 1) {
                            mFilterTagId = FILTER_TAG_UNTAGGED;
                            persistFilterState();
                            updateFilterResetVisibility();
                            applyUntaggedFilter();
                        } else {
                            final long tagId = mTagFilterSpinnerIds.get(position - 2);
                            mFilterTagId = tagId;
                            persistFilterState();
                            updateFilterResetVisibility();
                            applyTagFilter(tagId);
                        }
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {
                    }
                });
                mRestoringFilterUi = false;

                // Apply the restored tag filter now that the spinner is ready.
                refreshActiveTagFilter();
                updateFilterResetVisibility();
            });
        });
    }

    /**
     * Re-resolves the alarm-id whitelist for the currently selected tag filter.
     * Call this whenever the alarm list or tag associations may have changed.
     */
    private void refreshActiveTagFilter() {
        mAlarmTagSearchText = null;
        if (mFilterTagId == FILTER_TAG_ALL) {
            mFilterTagAlarmIds = null;
            applyFilters();
        } else if (mFilterTagId == FILTER_TAG_UNTAGGED) {
            applyUntaggedFilter();
        } else {
            applyTagFilter(mFilterTagId);
        }
    }

    /**
     * Asynchronously resolves the ids of every alarm associated with {@code tagId} and, once
     * loaded (provided the selection hasn't changed in the meantime), applies it as a filter.
     */
    private void applyTagFilter(long tagId) {
        final Context context = getContext();
        if (context == null) {
            return;
        }
        final ContentResolver cr = context.getContentResolver();

        AppExecutors.getDiskIO().execute(() -> {
            final Set<Long> alarmIds = new HashSet<>(Tag.getAlarmIdsForTag(cr, tagId));

            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null || mFilterTagId != tagId) {
                    // The selection changed again while the query was running; ignore this result.
                    return;
                }
                mFilterTagAlarmIds = alarmIds;
                applyFilters();
            });
        });
    }

    /**
     * Asynchronously builds the set of alarm ids that have no tags and applies it as a filter.
     */
    private void applyUntaggedFilter() {
        final Context context = getContext();
        if (context == null) {
            return;
        }
        final ContentResolver cr = context.getContentResolver();

        AppExecutors.getDiskIO().execute(() -> {
            final Set<Long> taggedAlarmIds = new HashSet<>(Tag.getAlarmIdsWithAnyTag(cr));

            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null || mFilterTagId != FILTER_TAG_UNTAGGED) {
                    return;
                }
                final Set<Long> untaggedAlarmIds = new HashSet<>();
                for (AlarmItemHolder holder : mAllItemHolders) {
                    if (holder.item != null && !taggedAlarmIds.contains(holder.item.id)) {
                        untaggedAlarmIds.add(holder.item.id);
                    }
                }
                mFilterTagAlarmIds = untaggedAlarmIds;
                applyFilters();
            });
        });
    }

    /**
     * Applies the current search text, filter chip states and extra sort mode (if any) on top of
     * {@link #mAllItemHolders} and pushes the result to the adapter.
     */
    private void applyFilters() {
        if (mBinding == null) {
            return;
        }

        final String query = mSearchQuery == null ? "" : mSearchQuery.trim().toUpperCase(Locale.getDefault());
        final List<AlarmItemHolder> filtered = new ArrayList<>();

        for (AlarmItemHolder holder : mAllItemHolders) {
            final Alarm alarm = holder.item;

            if (mFilterEnabledOnly && !alarm.enabled) {
                continue;
            }
            if (mFilterRepeatingOnly && !alarm.isRecurring()) {
                continue;
            }
            if (mFilterOneShotOnly && alarm.isRecurring()) {
                continue;
            }
            if (mFilterTagAlarmIds != null && !mFilterTagAlarmIds.contains(alarm.id)) {
                continue;
            }

            if (!query.isEmpty()) {
                final String label = alarm.label == null ? "" : alarm.label.toUpperCase(Locale.getDefault());
                final AlarmInstance instance = holder.getAlarmInstance();
                final Calendar time = instance != null ? instance.getAlarmTime() : Calendar.getInstance();
                final String formattedTime =
                    com.best.deskclock.utils.AlarmUtils.getFormattedTime(requireContext(), time).toString().toUpperCase(Locale.getDefault());
                final String tagNames = tagNamesForAlarm(alarm.id);

                if (!label.contains(query) && !formattedTime.contains(query) && !tagNames.contains(query)) {
                    continue;
                }
            }

            filtered.add(holder);
        }

        switch (mExtraSortMode) {
            case 1 -> filtered.sort((a, b) -> Integer.compare(b.item.ringCount, a.item.ringCount));
            case 2 -> filtered.sort((a, b) -> Long.compare(b.item.createdAt, a.item.createdAt));
            case 3 -> filtered.sort((a, b) -> Long.compare(b.item.updatedAt, a.item.updatedAt));
            case 4 -> sortByNextAlarmTime(filtered, false);
            default -> {
                // Keep the order computed in onLoadFinished (respects the user's alarm sort preference).
            }
        }

        updateFilterResetVisibility();
        markLingeringAtTop(filtered);
        setAdapterItems(filtered, SystemClock.elapsedRealtime());
    }

    private boolean usesChronologicalBaseSort() {
        return SettingsDAO.getAlarmSorting(mPrefs).equals(SORT_ALARM_BY_NEXT_ALARM_TIME);
    }

    /**
     * Orders by next ring time. When {@code recordDrops} is set, alarms that were the soonest
     * or were firing or snoozing and have since fallen back stay at the top for three minutes.
     */
    private void sortByNextAlarmTime(List<AlarmItemHolder> holders, boolean recordDrops) {
        final Calendar now = Calendar.getInstance();
        final boolean enabledFirst = recordDrops && SettingsDAO.areEnabledAlarmsDisplayedFirst(mPrefs);
        if (recordDrops) {
            holders.sort((a, b) -> compareNextAlarmTime(a, b, now, enabledFirst, false));
            noteImminentAndPinDropped(holders, now.getTimeInMillis());
        }
        holders.sort((a, b) -> compareNextAlarmTime(a, b, now, enabledFirst, true));
    }

    private int compareNextAlarmTime(AlarmItemHolder a, AlarmItemHolder b, Calendar now,
            boolean enabledFirst, boolean honorPins) {
        if (honorPins) {
            final int rankA = recentTopRank(a.item.id);
            final int rankB = recentTopRank(b.item.id);
            if (rankA != rankB) {
                return Integer.compare(rankB, rankA);
            }
        }
        if (enabledFirst && a.item.enabled != b.item.enabled) {
            return a.item.enabled ? -1 : 1;
        }
        return Long.compare(nextAlarmMillis(a, now), nextAlarmMillis(b, now));
    }

    private static long nextAlarmMillis(AlarmItemHolder holder, Calendar now) {
        return holder.item.getSortableNextAlarmTime(holder.getAlarmInstance(), now).getTimeInMillis();
    }

    private static boolean isFiringOrSnoozed(AlarmItemHolder holder) {
        final AlarmInstance instance = holder.getAlarmInstance();
        if (instance == null || instance.mId <= 0) {
            return false;
        }
        return instance.mAlarmState == AlarmInstance.FIRED_STATE
            || instance.mAlarmState == AlarmInstance.SNOOZE_STATE;
    }

    /** Marks alarms pinned at the top whose scheduled time is already due. */
    private void markLingeringAtTop(List<AlarmItemHolder> holders) {
        for (AlarmItemHolder holder : holders) {
            holder.lingeringAtTop = mRecentTopHighlightIds.contains(holder.item.id)
                && recentTopRank(holder.item.id) > 0;
        }
    }

    /** Newest pin has the highest rank. Expired and unknown ids rank as zero. */
    private int recentTopRank(long alarmId) {
        final Long expiry = mRecentTopExpiry.get(alarmId);
        if (expiry == null || expiry <= System.currentTimeMillis()) {
            return 0;
        }
        int rank = 1;
        for (Long id : mRecentTopExpiry.keySet()) {
            if (id == alarmId) {
                return rank;
            }
            rank++;
        }
        return 0;
    }

    private void noteImminentAndPinDropped(List<AlarmItemHolder> naturalOrder, long nowMs) {
        mRecentTopExpiry.entrySet().removeIf(entry -> {
            if (entry.getValue() <= nowMs) {
                mRecentTopHighlightIds.remove(entry.getKey());
                return true;
            }
            return false;
        });

        final Calendar now = Calendar.getInstance();
        now.setTimeInMillis(nowMs);

        final Set<Long> present = new HashSet<>();
        final Set<Long> imminent = new HashSet<>();
        final Set<Long> firingOrSnoozed = new HashSet<>();
        for (AlarmItemHolder holder : naturalOrder) {
            present.add(holder.item.id);
            if (isFiringOrSnoozed(holder)) {
                imminent.add(holder.item.id);
                firingOrSnoozed.add(holder.item.id);
            }
        }
        final Long currentTopId = naturalOrder.isEmpty() ? null : naturalOrder.get(0).item.id;
        if (currentTopId != null) {
            imminent.add(currentTopId);
        }

        for (Long id : mPreviousImminentIds) {
            if (!present.contains(id) || imminent.contains(id)) {
                continue;
            }
            final AlarmItemHolder holder = findHolderByAlarmId(naturalOrder, id);
            if (holder == null) {
                continue;
            }
            if (mPreviousFiringOrSnoozedIds.contains(id)) {
                // Finished ringing or snoozing — keep at the top briefly, but not as "overdue".
                pinRecentTop(id, nowMs, false);
            } else if (id.equals(mPreviousTopAlarmId) && nextAlarmMillis(holder, now) <= nowMs) {
                // Was the soonest alarm and its scheduled time has passed.
                pinRecentTop(id, nowMs, true);
            }
        }

        mRecentTopExpiry.keySet().retainAll(present);
        mRecentTopHighlightIds.retainAll(present);

        mPreviousImminentIds.clear();
        mPreviousImminentIds.addAll(imminent);
        mPreviousTopAlarmId = currentTopId;
        mPreviousFiringOrSnoozedIds.clear();
        mPreviousFiringOrSnoozedIds.addAll(firingOrSnoozed);
    }

    private static AlarmItemHolder findHolderByAlarmId(List<AlarmItemHolder> holders, long alarmId) {
        for (AlarmItemHolder holder : holders) {
            if (holder.item.id == alarmId) {
                return holder;
            }
        }
        return null;
    }

    private void pinRecentTop(long alarmId, long nowMs, boolean highlightAsOverdue) {
        mRecentTopExpiry.remove(alarmId);
        mRecentTopExpiry.put(alarmId, nowMs + RECENT_TOP_HOLD_MS);
        if (highlightAsOverdue) {
            mRecentTopHighlightIds.add(alarmId);
        } else {
            mRecentTopHighlightIds.remove(alarmId);
        }
    }

    private String tagNamesForAlarm(long alarmId) {
        if (mAlarmTagSearchText == null) {
            final Context context = getContext();
            if (context == null) {
                return "";
            }
            mAlarmTagSearchText = Tag.getTagNamesByAlarmId(context.getContentResolver());
        }
        final String names = mAlarmTagSearchText.get(alarmId);
        return names == null ? "" : names;
    }

    @Override
    public void onStart() {
        super.onStart();

        IntentFilter filter = new IntentFilter(RingtoneUtils.VOLUME_CHANGED_ACTION);
        if (SdkUtils.isAtLeastAndroid13()) {
            requireContext().registerReceiver(mVolumeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            requireContext().registerReceiver(mVolumeReceiver, filter);
        }
    }

    @Override
    public void onResume() {
        super.onResume();

        // Tag names may have changed while this fragment was paused (editor, tag manager).
        mAlarmTagSearchText = null;
        if (mBinding != null && mSearchQuery != null && !mSearchQuery.trim().isEmpty()) {
            applyFilters();
        }

        boolean isSystem24Hour = DataModel.getDataModel().is24HourFormat();

        if (mAreSettingsChanged || mIs24HourFormat != isSystem24Hour) {
            applySettingsChanges();
        }

        // Check if another app asked us to create a blank new alarm.
        final Intent intent = requireActivity().getIntent();

        if (intent != null) {
            if (intent.hasExtra(ALARM_CREATE_NEW_INTENT_EXTRA)) {
                UiDataModel.getUiDataModel().setSelectedTab(ALARMS);
                if (intent.getBooleanExtra(ALARM_CREATE_NEW_INTENT_EXTRA, false)) {
                    // An external app asked us to create a blank alarm.
                    startCreatingAlarm();
                }

                // Remove the CREATE_NEW extra now that we've processed it.
                intent.removeExtra(ALARM_CREATE_NEW_INTENT_EXTRA);
            } else if (intent.hasExtra(SCROLL_TO_ALARM_INTENT_EXTRA)
                || intent.hasExtra(EDIT_ALARM_INTENT_EXTRA)) {
                UiDataModel.getUiDataModel().setSelectedTab(ALARMS);

                final Alarm editAlarm = SdkUtils.isAtLeastAndroid13()
                    ? intent.getParcelableExtra(EDIT_ALARM_INTENT_EXTRA, Alarm.class)
                    : intent.getParcelableExtra(EDIT_ALARM_INTENT_EXTRA);
                if (editAlarm != null) {
                    mPendingAlarmToEdit = editAlarm;
                    mPendingAlarmToEditIsNew = false;
                    intent.removeExtra(EDIT_ALARM_INTENT_EXTRA);
                }

                long alarmId = intent.getLongExtra(SCROLL_TO_ALARM_INTENT_EXTRA, Alarm.INVALID_ID);
                if (alarmId == Alarm.INVALID_ID && editAlarm != null) {
                    alarmId = editAlarm.id;
                }
                if (alarmId != Alarm.INVALID_ID) {
                    setSmoothScrollStableId(alarmId);
                    if (mCursorLoader != null && mCursorLoader.isStarted()) {
                        // We need to force a reload here to make sure we have the latest view
                        // of the data to scroll to.
                        mCursorLoader.forceLoad();
                    } else if (editAlarm != null && mBinding != null) {
                        mBinding.alarmRecyclerView.post(() -> {
                            if (mBinding != null && mPendingAlarmToEdit != null) {
                                final Alarm alarmToOpen = mPendingAlarmToEdit;
                                final boolean isNew = mPendingAlarmToEditIsNew;
                                mPendingAlarmToEdit = null;
                                mPendingAlarmToEditIsNew = true;
                                openBottomSheetWhenIdle(alarmToOpen, isNew);
                            }
                        });
                    }
                }

                if (intent.hasExtra(AlarmNotifications.EXTRA_MISSED_ALARM_NOTIFICATION)) {
                    if (intent.getBooleanExtra(AlarmNotifications.EXTRA_MISSED_ALARM_NOTIFICATION, false)) {
                        int notificationId = intent.getIntExtra(AlarmNotifications.EXTRA_NOTIFICATION_ID, -1);
                        long instanceId = intent.getLongExtra(AlarmNotifications.EXTRA_MISSED_ALARM_INSTANCE_ID, -1);

                        // Cancel the missed alarm notification
                        if (notificationId != -1) {
                            NotificationManagerCompat.from(requireContext()).cancel(notificationId);
                        }

                        // Update the missed alarm notifications group
                        AlarmNotifications.updateMissedAlarmGroupNotification(requireContext(), notificationId, null);

                        // Clean instance
                        if (instanceId != -1) {
                            Context appContext = requireContext().getApplicationContext();
                            AppExecutors.getDiskIO().execute(() -> {
                                AlarmInstance instance = AlarmInstance.getInstance(appContext.getContentResolver(), instanceId);
                                if (instance != null) {
                                    AlarmStateManager.deleteInstanceAndUpdateParent(appContext, instance, false);
                                }
                            });
                        }

                        // Remove Extras related to missed alarms
                        intent.removeExtra(AlarmNotifications.EXTRA_MISSED_ALARM_NOTIFICATION);
                        intent.removeExtra(AlarmNotifications.EXTRA_NOTIFICATION_ID);
                        intent.removeExtra(AlarmNotifications.EXTRA_MISSED_ALARM_INSTANCE_ID);
                    }
                }

                // Remove the SCROLL_TO_ALARM extra now that we've processed it.
                intent.removeExtra(SCROLL_TO_ALARM_INTENT_EXTRA);
            }
        }

        if (getView() != null) {
            getView().post(() -> {
                if (!isAdded()) {
                    return;
                }

                // If the sort order has changed since last time, reload the alarms
                String currentSortOrder = SettingsDAO.getAlarmSorting(mPrefs)
                    + "_enabledFirst="
                    + SettingsDAO.areEnabledAlarmsDisplayedFirst(mPrefs);

                if (!currentSortOrder.equals(mLastSortOrder)) {
                    mLastSortOrder = currentSortOrder;
                    LoaderManager.getInstance(this).restartLoader(0, null, this);
                }

                updateWarningBannerVisibility();
            });
        }

        restoreMaterialTimePickerListener();
    }

    @Override
    public void onPause() {
        super.onPause();

        rememberSearchQuery();

        // When the user places the app in the background by pressing "home",
        // dismiss the toast bar. However, since there is no way to determine if
        // home was pressed, just dismiss any existing toast bar when restarting
        // the app.
        mAlarmUpdateHandler.hideUndoBar();

        // Hide side buttons only if we're leaving the activity (not rotating the screen)
        if (!requireActivity().isChangingConfigurations()) {
            resetFabAndButtonsState();
        }
    }

    @Override
    public void onStop() {
        super.onStop();

        requireContext().unregisterReceiver(mVolumeReceiver);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);

        if (mAlarmTimeClickHandler != null && mAlarmTimeClickHandler.getSelectedAlarm() != null) {
            outState.putParcelable(KEY_SELECTED_ALARM, mAlarmTimeClickHandler.getSelectedAlarm());
        }

        outState.putBoolean(KEY_SIDE_BUTTONS_VISIBLE, mSideButtonsVisible);
    }

    @Override
    public void onDestroyView() {
        UiDataModel.getUiDataModel().removePeriodicCallback(mMidnightUpdater);

        mPrefs.unregisterOnSharedPreferenceChangeListener(mPrefListener);

        mAreSettingsChanged = false;

        mBinding.alarmRecyclerView.setAdapter(null);

        mSearchHistoryAdapter = null;
        mBinding = null;

        mEmptyViewController = null;
        mAlarmUpdateHandler = null;
        mAlarmTimeClickHandler = null;

        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        ToastManager.cancelToast();

        super.onDestroy();
    }

    @NonNull
    @Override
    public Loader<Cursor> onCreateLoader(int id, Bundle args) {
        return Alarm.getAlarmsCursorLoader(getActivity());
    }

    @Override
    public void onLoadFinished(@NonNull Loader<Cursor> cursorLoader, Cursor data) {
        TagColorUtils.ensureColorsAssigned(requireContext().getContentResolver());
        final List<AlarmItemHolder> itemHolders = new ArrayList<>(data.getCount());

        // Convert each row in the cursor into an AlarmItemHolder.
        // Note: If the user selected Manual Sort or Creation Date, the cursor is ALREADY correctly sorted by the SQL query
        // in getAlarmsCursorLoader().
        for (data.moveToFirst(); !data.isAfterLast(); data.moveToNext()) {
            final Alarm alarm = new Alarm(data);
            final AlarmInstance alarmInstance = data.isNull(Alarm.INSTANCE_ID_INDEX)
                ? null
                : new AlarmInstance(data, true);
            final AlarmItemHolder itemHolder = new AlarmItemHolder(alarm, alarmInstance, mAlarmTimeClickHandler);

            itemHolders.add(itemHolder);
        }

        final boolean wantsSortByNextAlarmTime = SettingsDAO.getAlarmSorting(mPrefs).equals(SORT_ALARM_BY_NEXT_ALARM_TIME);
        final boolean wantsSortByName = SettingsDAO.getAlarmSorting(mPrefs).equals(SORT_ALARM_BY_NAME);
        final boolean areEnabledAlarmsFirst = SettingsDAO.areEnabledAlarmsDisplayedFirst(mPrefs);

        // We only need to manually sort in memory for complex calculations that SQL cannot handle natively
        // (like Collator accents or Calendar next alarm times).

        // Sort by name if requested
        if (wantsSortByName) {
            final Collator collator = Collator.getInstance();
            // Ignore case and respect accents
            collator.setStrength(Collator.SECONDARY);

            Collections.sort(itemHolders, (h1, h2) -> {
                if (areEnabledAlarmsFirst && h1.item.enabled != h2.item.enabled) {
                    return h1.item.enabled ? -1 : 1;
                }

                String l1 = h1.item.label != null ? h1.item.label : "";
                String l2 = h2.item.label != null ? h2.item.label : "";
                return collator.compare(l1, l2);
            });
        } else if (wantsSortByNextAlarmTime) {
            sortByNextAlarmTime(itemHolders, true);
        }

        // Keep the full sorted list around so search/filter/extra-sort can be re-applied without
        // reloading from the database, then refresh the tag whitelist (if any) before filtering.
        // Tag associations can change without altering alarm rows; always re-resolve the whitelist
        // so newly tagged / duplicated alarms appear under the active tag filter immediately.
        mAllItemHolders = itemHolders;
        refreshActiveTagFilter();
    }

    @Override
    public void onLoaderReset(@NonNull Loader<Cursor> cursorLoader) {
    }

    @Override
    public void setSmoothScrollStableId(long stableId) {
        mScrollToAlarmId = stableId;
    }

    @Override
    public void onFabClick() {
        mAlarmUpdateHandler.hideUndoBar();

        if (SettingsDAO.isAlarmFabLongPressEnabled(mPrefs)) {
            startCreatingAlarm();
        } else {
            mSideButtonsVisible = true;
            updateFab(FAB_AND_BUTTONS_SHRINK_AND_EXPAND);
        }
    }

    @Override
    public void onUpdateFab(@NonNull ImageView fab) {
        fab.setImageResource(R.drawable.ic_add);
        fab.setContentDescription(getString(R.string.button_alarms));

        if (SettingsDAO.isAlarmFabLongPressEnabled(mPrefs)) {
            fab.setVisibility(VISIBLE);

            fab.setOnLongClickListener(v -> {
                mAlarmUpdateHandler.hideUndoBar();
                startCreatingAlarmWithDelay();
                return true;
            });
        } else {
            if (mSideButtonsVisible) {
                fab.setVisibility(INVISIBLE);
            } else {
                fab.setVisibility(VISIBLE);
                fab.setOnLongClickListener(v -> {
                    CustomTooltip.showAbove(v, fab.getContentDescription().toString(), true);
                    return true;
                });
            }
        }
    }

    @Override
    public void onUpdateFabButtons(@NonNull ImageView left, @NonNull ImageView right) {
        if (SettingsDAO.isAlarmFabLongPressEnabled(mPrefs)) {
            left.setVisibility(INVISIBLE);
            right.setVisibility(INVISIBLE);
        } else {
            if (mSideButtonsVisible) {
                left.setVisibility(VISIBLE);
                right.setVisibility(VISIBLE);

                left.setClickable(true);
                left.setImageDrawable(AppCompatResources.getDrawable(requireContext(), R.drawable.ic_av_timer));
                left.setContentDescription(getString(R.string.button_alarms));
                left.setOnClickListener(v -> {
                    startCreatingAlarmWithDelay();
                    hideSideButtonsWithFabAnimation();
                });

                right.setClickable(true);
                right.setImageDrawable(AppCompatResources.getDrawable(requireContext(), R.drawable.ic_alarm_add));
                right.setContentDescription(getString(R.string.button_alarms));
                right.setOnClickListener(v -> {
                    startCreatingAlarm();
                    hideSideButtonsWithFabAnimation();
                });
            } else {
                left.setVisibility(INVISIBLE);
                right.setVisibility(INVISIBLE);
            }
        }
    }

    @Override
    public boolean canDrag() {
        return SettingsDAO.getAlarmSorting(mPrefs).equals(SORT_ALARM_MANUALLY);
    }

    @Override
    public boolean canSwipe() {
        Fragment bottomSheet = getParentFragmentManager().findFragmentByTag(AlarmEditBottomSheetFragment.TAG);
        Fragment delayDialog = getParentFragmentManager().findFragmentByTag(AlarmDelayPickerDialogFragment.TAG);

        return !(bottomSheet != null && bottomSheet.isAdded()) && !(delayDialog != null && delayDialog.isAdded());
    }

    @Override
    public void onRowMoved(int fromPosition, int toPosition) {
        mItemAdapter.swapItems(fromPosition, toPosition);
    }

    @Override
    public void onRowSelected(RecyclerView.ViewHolder viewHolder) {
        // Draw a shadow under the alarm card when it's dragging
        viewHolder.itemView.setTranslationZ(dpToPx(6, mDisplayMetrics));
    }

    @Override
    public void onRowClear(RecyclerView.ViewHolder viewHolder) {
        // Remove the shadow under the alarm card when the drag is complete.
        viewHolder.itemView.setTranslationZ(0f);
    }

    @Override
    public void onRowSaved() {
        mIsReordering = true;
        saveManualSortOrder();
    }

    @Override
    public void onRowSwiped(RecyclerView.ViewHolder viewHolder) {
        AlarmItemViewHolder alarmHolder = (AlarmItemViewHolder) viewHolder;
        AlarmItemHolder itemHolder = alarmHolder.getItemHolder();

        mItemAdapter.removeItem(itemHolder);
        final Alarm alarm = itemHolder.item;
        Events.sendAlarmEvent(R.string.action_delete, R.string.label_deskclock);
        mAlarmUpdateHandler.asyncDeleteAlarm(alarm);
    }

    @Override
    public void onSwipeStarted() {
        hideSideButtonsWithFabAnimation();
    }

    /**
     * Perform smooth scroll to position.
     */
    public void smoothScrollTo(int position) {
        if (mBinding == null) {
            return;
        }
        mBinding.alarmRecyclerView.smoothScrollToPosition(position);
    }

    private LinearLayoutManager getLayoutManager() {
        if (mIsTablet && mIsLandscape) {
            return new GridLayoutManager(requireContext(), 3);
        }

        if (mIsTablet || mIsLandscape) {
            return new GridLayoutManager(requireContext(), 2);
        }

        return new LinearLayoutManager(requireContext());
    }

    private void setupFragmentResultListeners() {
        // We use Fragment Result API instead of a direct listener to safely pass data back from
        // DialogFragment. This approach allows the result to survive configuration changes and
        // fragment recreation.
        // Direct interface callbacks would be lost after a configuration change because
        // the original Fragment instance (and its listener) would be destroyed.

        FragmentManager parentFragmentManager = getParentFragmentManager();
        LifecycleOwner viewLifecycleOwner = getViewLifecycleOwner();

        parentFragmentManager.setFragmentResultListener(
            AlarmEditBottomSheetFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, bundle) -> {
                long alarmId = bundle.getLong(AlarmEditBottomSheetFragment.SCROLL_TO_ALARM_ID, Alarm.INVALID_ID);
                if (alarmId != Alarm.INVALID_ID) {
                    setSmoothScrollStableId(alarmId);
                }
            }
        );

        parentFragmentManager.setFragmentResultListener(MaterialTimePickerDialogFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, result) -> {
                int hours = result.getInt(MaterialTimePickerDialogFragment.BUNDLE_KEY_HOURS);
                int minutes = result.getInt(MaterialTimePickerDialogFragment.BUNDLE_KEY_MINUTES);

                Alarm selected = mAlarmTimeClickHandler.getSelectedAlarm();
                if (selected != null) {
                    setSmoothScrollStableId(selected.id);
                }

                mAlarmTimeClickHandler.setAlarm(hours, minutes);
            });

        parentFragmentManager.setFragmentResultListener(SpinnerTimePickerDialogFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, result) -> {
                int hours = result.getInt(SpinnerTimePickerDialogFragment.BUNDLE_KEY_HOURS);
                int minutes = result.getInt(SpinnerTimePickerDialogFragment.BUNDLE_KEY_MINUTES);

                Alarm selectedAlarm = mAlarmTimeClickHandler.getSelectedAlarm();
                if (selectedAlarm != null) {
                    setSmoothScrollStableId(selectedAlarm.id);
                }

                mAlarmTimeClickHandler.setAlarm(hours, minutes);
            });

        parentFragmentManager.setFragmentResultListener(AlarmDelayPickerDialogFragment.REQUEST_KEY, viewLifecycleOwner,
            (requestKey, result) -> {
                int hours = result.getInt(AlarmDelayPickerDialogFragment.BUNDLE_KEY_HOURS);
                int minutes = result.getInt(AlarmDelayPickerDialogFragment.BUNDLE_KEY_MINUTES);

                Alarm selectedAlarm = mAlarmTimeClickHandler.getSelectedAlarm();
                if (selectedAlarm != null) {
                    setSmoothScrollStableId(selectedAlarm.id);
                }

                mAlarmTimeClickHandler.setAlarmWithDelay(hours, minutes);
            });
    }

    /**
     * Restores the positive button click listener for the Material time picker.
     *
     * <p>This ensures that the time selection callback is not lost and remains
     * functional after a configuration change, such as a screen rotation.</p>
     */
    private void restoreMaterialTimePickerListener() {
        FragmentManager fragmentManager = getParentFragmentManager();

        Fragment fragment = fragmentManager.findFragmentByTag(AlarmTimeClickHandler.TAG);

        if (fragment instanceof MaterialTimePicker materialTimePicker) {
            materialTimePicker.clearOnPositiveButtonClickListeners();

            materialTimePicker.addOnPositiveButtonClickListener(dialog -> {
                Bundle result = new Bundle();
                result.putInt(MaterialTimePickerDialogFragment.BUNDLE_KEY_HOURS, materialTimePicker.getHour());
                result.putInt(MaterialTimePickerDialogFragment.BUNDLE_KEY_MINUTES, materialTimePicker.getMinute());

                fragmentManager.setFragmentResult(MaterialTimePickerDialogFragment.REQUEST_KEY, result);
            });
        }
    }

    /**
     * Updates the adapters items, deferring the update until the current animation is finished or
     * if no animation is running then the listener will be automatically be invoked immediately.
     *
     * @param items       the new list of {@link AlarmItemHolder} to use
     * @param updateToken a monotonically increasing value used to preserve ordering of deferred
     *                    updates
     */
    private void setAdapterItems(final List<AlarmItemHolder> items, final long updateToken) {
        if (mBinding == null || !isAdded() || mIsReordering) {
            return;
        }

        if (updateToken < mCurrentUpdateToken) {
            LogUtils.v("Ignoring adapter update: %d < %d", updateToken, mCurrentUpdateToken);
            return;
        }

        if (Objects.requireNonNull(mBinding.alarmRecyclerView.getItemAnimator()).isRunning()) {
            // RecyclerView is currently animating -> defer update.
            mBinding.alarmRecyclerView.getItemAnimator().isRunning(() -> setAdapterItems(items, updateToken));
        } else if (mBinding.alarmRecyclerView.isComputingLayout()) {
            // RecyclerView is currently computing a layout -> defer update.
            mBinding.alarmRecyclerView.post(() -> {
                if (mBinding != null) {
                    setAdapterItems(items, updateToken);
                }
            });
        } else {
            mCurrentUpdateToken = updateToken;

            mItemAdapter.setItems(items);

            // Show or hide the empty view as appropriate.
            final boolean noAlarms = items.isEmpty();
            boolean hasActiveAlarms = false;

            for (AlarmItemHolder holder : items) {
                if (holder.item.enabled) {
                    hasActiveAlarms = true;
                    break;
                }
            }

            updateUIStatesAndAnimate(noAlarms, hasActiveAlarms);

            // Scroll to the selected alarm.
            if (mScrollToAlarmId != Alarm.INVALID_ID) {
                scrollToAlarm(mScrollToAlarmId);
                setSmoothScrollStableId(Alarm.INVALID_ID);
            }

            // Check if a newly created alarm is waiting to be edited.
            if (mPendingAlarmToEdit != null) {
                final Alarm alarmToOpen = mPendingAlarmToEdit;
                final boolean isNew = mPendingAlarmToEditIsNew;
                mPendingAlarmToEdit = null;
                mPendingAlarmToEditIsNew = true;

                mBinding.alarmRecyclerView.post(() -> {
                    if (mBinding != null) {
                        openBottomSheetWhenIdle(alarmToOpen, isNew);
                    }
                });
            }
        }
    }

    /**
     * @param alarmId identifies the alarm to be displayed
     */
    private void scrollToAlarm(long alarmId) {
        final int alarmCount = mItemAdapter.getItemCount();
        int alarmPosition = RecyclerView.NO_POSITION;
        for (int i = 0; i < alarmCount; i++) {
            long id = mItemAdapter.getItemId(i);
            if (id == alarmId) {
                alarmPosition = i;
                break;
            }
        }

        if (alarmPosition != RecyclerView.NO_POSITION) {
            final int finalPosition = alarmPosition;
            mBinding.alarmRecyclerView.post(() -> {
                if (mBinding != null) {
                    smoothScrollTo(finalPosition);
                }
            });
        } else {
            // Trying to display a deleted alarm should only happen from a missed notification for
            // an alarm that has been marked deleted after use.
            SnackbarManager.show(Snackbar.make(mBinding.alarmRootView, R.string.missed_alarm_has_been_deleted, Snackbar.LENGTH_LONG));
        }
    }

    private void hideSideButtonsWithFabAnimation() {
        if (mSideButtonsVisible) {
            mSideButtonsVisible = false;
            updateFab(FAB_AND_BUTTONS_SHRINK_AND_EXPAND);
        }
    }

    public void hideSideButtonsOnlyAnimated() {
        if (mSideButtonsVisible) {
            mSideButtonsVisible = false;
            updateFab(BUTTONS_SHRINK_AND_EXPAND);
        }
    }

    public void resetFabAndButtonsState() {
        if (mSideButtonsVisible) {
            mSideButtonsVisible = false;
            updateFab(FAB_AND_BUTTONS_IMMEDIATE);
        }
    }

    private void startCreatingAlarm() {
        // Clear the currently selected alarm and run the create wizard:
        // name → time (+ optional date) → category.
        mAlarmTimeClickHandler.setSelectedAlarm(null);
        mAlarmTimeClickHandler.beginCreateAlarmWizard();
    }

    private void startCreatingAlarmWithDelay() {
        // Clear the currently selected alarm.
        mAlarmTimeClickHandler.setSelectedAlarm(null);
        mAlarmTimeClickHandler.showAlarmDelayPickerDialog();
    }

    /**
     * Safely initiates the process to open the BottomSheet for a newly created alarm.
     *
     * <p>It handles potential race conditions between the database Loader and the async callback.</p>
     */
    public void setPendingAlarmToEdit(Alarm newAlarm) {
        if (mBinding == null || !isAdded()) {
            mPendingAlarmToEdit = newAlarm;
            mPendingAlarmToEditIsNew = true;
            setSmoothScrollStableId(newAlarm.id);
            return;
        }

        // Check if the database Loader has already updated the adapter before this callback.
        boolean alreadyInList = false;
        for (int i = 0; i < mItemAdapter.getItemCount(); i++) {
            if (mItemAdapter.getItemId(i) == newAlarm.id) {
                alreadyInList = true;
                break;
            }
        }

        if (alreadyInList) {
            // The Loader was faster than the callback; the list is already up-to-date.
            // We can trigger the scroll and wait for the animation to open the BottomSheet.
            scrollToAlarm(newAlarm.id);
            setSmoothScrollStableId(Alarm.INVALID_ID);

            mBinding.alarmRecyclerView.post(() -> {
                if (mBinding != null) {
                    openBottomSheetWhenIdle(newAlarm, true);
                }
            });
        } else {
            // The callback was faster than the Loader; 'setAdapterItems' will handle it once the Loader finishes.
            mPendingAlarmToEdit = newAlarm;
            mPendingAlarmToEditIsNew = true;
            setSmoothScrollStableId(newAlarm.id);
        }
    }

    /**
     * Waits for the RecyclerView's smooth scrolling to finish before proceeding.
     */
    private void openBottomSheetWhenIdle(Alarm alarm, boolean isNewAlarm) {
        if (mBinding == null || !isAdded()) {
            return;
        }

        // Check if the list scrolls to the new alarm.
        if (mBinding.alarmRecyclerView.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) {
            mBinding.alarmRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        recyclerView.removeOnScrollListener(this);
                        checkAnimatorAndOpen(alarm, isNewAlarm);
                    }
                }
            });
        } else {
            // No scrolling in progress, proceed directly.
            checkAnimatorAndOpen(alarm, isNewAlarm);
        }
    }

    /**
     * Waits for both global UI transitions (EmptyView) and RecyclerView item animations to finish.
     */
    private void checkAnimatorAndOpen(Alarm alarm, boolean isNewAlarm) {
        if (mBinding == null || !isAdded()) {
            return;
        }

        // Check if a global layout transition (like Fade IN/OUT of the empty view) is running.
        if (mIsUiTransitioning) {
            // Check again on the next rendering frame.
            mBinding.alarmRecyclerView.postOnAnimation(() -> checkAnimatorAndOpen(alarm, isNewAlarm));
            return;
        }

        // Check if a RecyclerView-specific item animation (insertion/expansion) is running.
        RecyclerView.ItemAnimator animator = mBinding.alarmRecyclerView.getItemAnimator();
        if (animator != null && animator.isRunning()) {
            animator.isRunning(() -> displayBottomSheet(alarm, isNewAlarm));
        } else {
            // The list is perfectly static and fully rendered.
            displayBottomSheet(alarm, isNewAlarm);
        }
    }

    /**
     * Final trigger to safely display the BottomSheet.
     */
    private void displayBottomSheet(Alarm alarm, boolean isNewAlarm) {
        if (!isAdded() || mAlarmTimeClickHandler == null) {
            return;
        }
        mAlarmTimeClickHandler.displayBottomSheetDialog(alarm, isNewAlarm);
    }

    public void removeItem(AlarmItemHolder itemHolder) {
        mItemAdapter.removeItem(itemHolder);
    }

    private void saveManualSortOrder() {
        List<AlarmItemHolder> currentItems = mItemAdapter.getItems();

        Context context = getContext();
        if (context == null) {
            return;
        }

        AppExecutors.getDiskIO().execute(() -> {
            ContentResolver cr = context.getContentResolver();

            for (int i = 0; i < currentItems.size(); i++) {
                Alarm alarm = currentItems.get(i).item;

                if (alarm.manualSortOrder != i) {
                    alarm.manualSortOrder = i;

                    alarm.updateAlarm(cr);
                }
            }

            AppExecutors.getMainThread().post(() -> {
                mIsReordering = false;

                if (mCursorLoader != null) {
                    mCursorLoader.forceLoad();
                }
            });
        });
    }

    /**
     * Handles the display and animation of the volume banner and the empty view, ensuring there are no visual conflicts.
     */
    private void updateUIStatesAndAnimate(boolean noAlarms, boolean hasActiveAlarms) {
        boolean shouldShowBanner = mIsLowAlarmVolumeWarningEnabled && hasActiveAlarms && RingtoneUtils.isAlarmStreamLow(requireContext());
        int targetVisibility = shouldShowBanner ? VISIBLE : GONE;
        boolean bannerWillChange = mBinding.alarmVolumeWarningBanner.volumeWarningBanner.getVisibility() != targetVisibility;

        // Check if the empty view state is about to toggle.
        boolean emptyStateWillChange = mEmptyViewController.isEmpty() != noAlarms;

        Transition transitionToTrack = null;

        if (bannerWillChange) {
            TransitionSet combinedTransition = new TransitionSet()
                .setOrdering(TransitionSet.ORDERING_TOGETHER)
                .addTransition(mEmptyViewController.getTransition())
                .addTransition(new ChangeBounds())
                .addTransition(new Fade().addTarget(mBinding.alarmVolumeWarningBanner.volumeWarningBanner));

            TransitionManager.beginDelayedTransition(mBinding.alarmRootView, combinedTransition);

            mBinding.alarmVolumeWarningBanner.volumeWarningBanner.setVisibility(targetVisibility);
            mEmptyViewController.setEmpty(noAlarms, false);

            transitionToTrack = combinedTransition;
        } else if (emptyStateWillChange) {
            // The state will change, the EmptyViewController will trigger its own delayed transition.
            transitionToTrack = mEmptyViewController.getTransition();
            mEmptyViewController.setEmpty(noAlarms, true);
        } else {
            mEmptyViewController.setEmpty(noAlarms, false);
        }

        // If a transition was triggered, attach a listener to block the BottomSheet until it finishes.
        if (transitionToTrack != null) {
            mIsUiTransitioning = true;
            transitionToTrack.addListener(new Transition.TransitionListener() {
                @Override public void onTransitionStart(@NonNull Transition transition) {}
                @Override public void onTransitionCancel(@NonNull Transition transition) {}
                @Override public void onTransitionPause(@NonNull Transition transition) {}
                @Override public void onTransitionResume(@NonNull Transition transition) {}

                @Override
                public void onTransitionEnd(@NonNull Transition transition) {
                    // Remove listener to prevent memory leaks and clear the flag.
                    transition.removeListener(this);
                    mIsUiTransitioning = false;
                }
            });
        }
    }

    /**
     * Updates the visibility of the volume warning banner.
     */
    public void updateWarningBannerVisibility() {
        if (!isAdded() || mBinding == null) {
            return;
        }

        Context context = getContext();
        if (context == null) {
            return;
        }

        Fragment bottomSheet = getParentFragmentManager().findFragmentByTag(AlarmEditBottomSheetFragment.TAG);

        boolean isCustomAlarmVolumePlaying = false;
        if (SettingsDAO.isPerAlarmVolumeEnabled(mPrefs) && bottomSheet != null && bottomSheet.isAdded()) {
            Fragment volumeDialog = bottomSheet.getChildFragmentManager().findFragmentByTag(AlarmVolumeDialogFragment.TAG);
            isCustomAlarmVolumePlaying = volumeDialog != null && volumeDialog.isAdded();
        }

        if (isCustomAlarmVolumePlaying) {
            return;
        }

        if (!mIsLowAlarmVolumeWarningEnabled || !RingtoneUtils.isAlarmStreamLow(context)) {
            if (mBinding.alarmVolumeWarningBanner.volumeWarningBanner.getVisibility() != GONE) {
                TransitionSet strictTransition = new TransitionSet()
                    .setOrdering(TransitionSet.ORDERING_TOGETHER)
                    .addTransition(new ChangeBounds())
                    .addTransition(new Fade(Fade.OUT).addTarget(mBinding.alarmVolumeWarningBanner.volumeWarningBanner));

                TransitionManager.beginDelayedTransition(mBinding.alarmRootView, strictTransition);

                mBinding.alarmVolumeWarningBanner.volumeWarningBanner.setVisibility(GONE);
            }

            return;
        }

        AppExecutors.getDiskIO().execute(() -> {
            List<Alarm> activeAlarms = Alarm.getEnabledAlarms(context);
            boolean shouldShow = !activeAlarms.isEmpty();

            AppExecutors.getMainThread().post(() -> {
                if (mBinding != null) {
                    mBinding.alarmVolumeWarningBanner.volumeWarningBanner.setVisibility(shouldShow ? VISIBLE : GONE);
                }
            });
        });
    }

    private void refreshSettings() {
        String alarmFontPath = SettingsDAO.getAlarmFont(mPrefs);
        mAlarmTypeface = ThemeUtils.boldTypeface(alarmFontPath);

        mIs24HourFormat = DataModel.getDataModel().is24HourFormat();

        mIsLowAlarmVolumeWarningEnabled = SettingsDAO.isLowAlarmVolumeWarningDisplayed(mPrefs);
    }

    private void applySettingsChanges() {
        refreshSettings();

        if (mItemAdapter != null) {
            mItemAdapter.updateAlarmFont(mAlarmTypeface);
        }

        updateWarningBannerVisibility();

        mAreSettingsChanged = false;
    }

    /**
     * A custom {@link RecyclerView.ItemDecoration} that applies consistent and even spacing
     * between items in a grid layout for tablets.
     *
     * <p>It dynamically calculates the item offsets to ensure that both the internal
     * spacing between columns/rows and the outer edges of the grid are perfectly aligned.
     * This decoration only affects the layout if the {@link RecyclerView} uses a
     * {@link GridLayoutManager}.</p>
     */
    private static class GridSpacingItemDecoration extends RecyclerView.ItemDecoration {

        private final int margin;
        private final int bottomMargin;
        private final boolean mIsRTL;

        public GridSpacingItemDecoration(Context context, DisplayMetrics displayMetrics) {
            this.margin = (int) dpToPx(10, displayMetrics);
            this.bottomMargin = (int) dpToPx(2, displayMetrics);
            this.mIsRTL = ThemeUtils.isRTL(context);
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent,
                                   @NonNull RecyclerView.State state) {

            int position = parent.getChildAdapterPosition(view);

            if (position == RecyclerView.NO_POSITION) {
                position = parent.getChildLayoutPosition(view);
            }

            if (position < 0) {
                return;
            }

            RecyclerView.LayoutManager layoutManager = parent.getLayoutManager();
            if (layoutManager instanceof GridLayoutManager gridLayoutManager) {
                int spanCount = gridLayoutManager.getSpanCount();
                int column = position % spanCount;

                // Formula for having, for example, 10dp on the outside and 5dp on the inside
                int standardLeft = margin - column * margin / spanCount;
                int standardRight = (column + 1) * margin / spanCount;

                outRect.left = mIsRTL ? standardRight : standardLeft;
                outRect.right = mIsRTL ? standardLeft : standardRight;
                outRect.bottom = margin;
            } else {
                outRect.left = margin;
                outRect.right = margin;
                outRect.bottom = bottomMargin;
            }
        }
    }

    /**
     * This runnable executes at midnight and refreshes the display of all alarms. Collapsed alarms
     * that do no repeat will have their "Tomorrow" strings updated to say "Today".
     */
    private final class MidnightRunnable implements Runnable {
        @Override
        public void run() {
            int itemCount = mItemAdapter.getItemCount();
            if (itemCount > 0) {
                mItemAdapter.notifyItemRangeChanged(0, itemCount);
            }
        }
    }
}
