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

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/**
 * A ContentProvider hosted in TelecomShim (running with system UID privileges) that exposes
 * legacy user-configured Quick Responses (respond via SMS) to the unprivileged TelecomUi app.
 *
 * <p>Responsibility & Purpose:
 * Prior to Android 17, Telecom and TelecomUi resided in the same system-privileged process, and
 * Quick Responses were saved to system SharedPreferences (respond_via_sms_prefs.xml). Starting in
 * Android 17+, TelecomUi was decoupled into a separate unprivileged Mainline module. Because
 * TelecomUi cannot directly access private SharedPreferences belonging to system UID apps, this
 * provider allows TelecomUi to pull legacy custom responses synchronously across process
 * boundaries via {@link ContentProvider#call(String, String, Bundle)} during first-boot migration.
 *
 * <p>Security:
 * This provider is protected by the {@code com.android.telephonycore.permission.TELECOM_UI_ACCESS}
 * signature permission to restrict access exclusively to system/privileged packages.
 */
public class LegacyQuickResponseProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        getContext().enforceCallingOrSelfPermission(
                "com.android.telephonycore.permission.TELECOM_UI_ACCESS",
                "Requires TELECOM_UI_ACCESS permission");
        if (QuickResponseUtils.METHOD_GET_LEGACY_RESPONSES.equals(method)) {
            SharedPreferences prefs = getContext().getSharedPreferences(
                    QuickResponseUtils.SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE);

            if (!prefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1)) {
                return null;
            }

            Bundle result = new Bundle();
            if (prefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1)) {
                result.putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1,
                        prefs.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1, null));
            }
            if (prefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2)) {
                result.putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2,
                        prefs.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2, null));
            }
            if (prefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3)) {
                result.putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3,
                        prefs.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3, null));
            }
            if (prefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4)) {
                result.putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4,
                        prefs.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4, null));
            }
            return result;
        }
        return super.call(method, arg, extras);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
            String sortOrder) {
        return null; // Not supported
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
