/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.server.telecom;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.RemoteCallbackList;
import android.os.RemoteException;
import android.util.IndentingPrintWriter;
import android.util.Log;

import com.android.internal.telecom.IOemCallScreeningEnabledCallback;

/**
 * Manages user preference for OEM Call Screening Service enablement.
 */
public class OemCallScreeningSettings {
    private static final String TAG = "OemCallScreeningSettings";

    public static final String SHARED_PREFERENCES_NAME = "oem_call_screening_prefs";
    private static final String SHARED_PREFERENCES_KEY_ENABLED = "oem_call_screening_enabled";

    private final RemoteCallbackList<IOemCallScreeningEnabledCallback> mCallbacks =
            new RemoteCallbackList<>();
    private final SharedPreferences mPrefs;
    private boolean mEnabled = true;

    public OemCallScreeningSettings(Context context) {
        SharedPreferences prefs = null;
        try {
            prefs = context.getSharedPreferences(
                    SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE);
            if (prefs != null) {
                mEnabled = prefs.getBoolean(SHARED_PREFERENCES_KEY_ENABLED, true);
            }
        } catch (Exception e) {
            Log.w(TAG, "Error loading OEM call screening preferences", e);
        }
        mPrefs = prefs;
    }

    public synchronized boolean isOemCallScreeningServiceEnabled() {
        return mEnabled;
    }

    public void registerCallback(IOemCallScreeningEnabledCallback callback) {
        if (callback != null) {
            mCallbacks.register(callback);
        }
    }

    public void unregisterCallback(IOemCallScreeningEnabledCallback callback) {
        if (callback != null) {
            mCallbacks.unregister(callback);
        }
    }

    public void setOemCallScreeningServiceEnabled(boolean enabled) {
        synchronized (this) {
            if (mEnabled == enabled) {
                return;
            }
            mEnabled = enabled;
            try {
                if (mPrefs != null) {
                    final SharedPreferences.Editor editor = mPrefs.edit();
                    if (editor != null) {
                        editor.putBoolean(SHARED_PREFERENCES_KEY_ENABLED, mEnabled);
                        editor.apply();
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Error saving OEM call screening preferences", e);
            }
        }
        notifyCallbacks(enabled);
    }

    private void notifyCallbacks(boolean enabled) {
        int count = mCallbacks.beginBroadcast();
        try {
            for (int i = 0; i < count; i++) {
                try {
                    mCallbacks.getBroadcastItem(i).onOemCallScreeningEnabledChanged(enabled);
                } catch (RemoteException e) {
                    Log.e(TAG, "Error notifying OEM call screening callback", e);
                }
            }
        } finally {
            mCallbacks.finishBroadcast();
        }
    }

    public synchronized void dump(IndentingPrintWriter pw) {
        pw.println("mOemCallScreeningSettings:");
        pw.increaseIndent();
        pw.println("mEnabled: " + mEnabled);
        pw.println("mCallbacks: " + mCallbacks.getRegisteredCallbackCount());
        pw.decreaseIndent();
    }
}
