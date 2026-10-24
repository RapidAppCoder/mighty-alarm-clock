// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import android.media.AudioManager;
import android.media.MediaActionSound;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;

/**
 * Plays a short feedback beep on the main thread for the shake-intensity test.
 */
public final class ShakeTestBeepPlayer {

    private static final int BEEP_DURATION_MS = 150;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private MediaActionSound mMediaActionSound;

    /**
     * Preloads fallback sounds so the first detection can play audio promptly.
     */
    public void prepare() {
        mHandler.post(() -> {
            if (mMediaActionSound == null) {
                mMediaActionSound = new MediaActionSound();
            }
            mMediaActionSound.load(MediaActionSound.FOCUS_COMPLETE);
        });
    }

    /**
     * Plays a beep on the main thread (safe to call from sensor callbacks).
     */
    public void play() {
        mHandler.post(this::playOnMainThread);
    }

    private void playOnMainThread() {
        if (tryTone(AudioManager.STREAM_ALARM)) {
            return;
        }
        if (tryTone(AudioManager.STREAM_MUSIC)) {
            return;
        }
        if (tryTone(AudioManager.STREAM_NOTIFICATION)) {
            return;
        }

        if (mMediaActionSound != null) {
            mMediaActionSound.play(MediaActionSound.FOCUS_COMPLETE);
        }
    }

    private boolean tryTone(int streamType) {
        ToneGenerator toneGenerator = null;
        try {
            toneGenerator = new ToneGenerator(streamType, 100);
            return toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP2, BEEP_DURATION_MS);
        } catch (RuntimeException ignored) {
            return false;
        } finally {
            if (toneGenerator != null) {
                ToneGenerator toRelease = toneGenerator;
                mHandler.postDelayed(toRelease::release, BEEP_DURATION_MS + 50L);
            }
        }
    }

    public void release() {
        mHandler.post(() -> {
            if (mMediaActionSound != null) {
                mMediaActionSound.release();
                mMediaActionSound = null;
            }
        });
    }
}
