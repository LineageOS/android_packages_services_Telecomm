/*
 * Copyright (C) 2014 The Android Open Source Project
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
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;

import com.android.internal.telecom.flags.Flags;

/**
 * Utils class that exposes some helper routines to used to manage the QuickResponses
 */
public class QuickResponseUtils {
    public static final String LOG_TAG = "QuickResponseUtils";

    // SharedPreferences file name for our persistent settings.
    public static final String SHARED_PREFERENCES_NAME = "respond_via_sms_prefs";
    private static final String PACKAGE_NAME_TELEPHONY = "com.android.phone";
    private static final String PACKAGE_NAME_TELECOM = "com.android.server.telecom";

    // Preference keys for the 4 "canned responses"; see RespondViaSmsManager$Settings.
    // Since (for now at least) the number of messages is fixed at 4, and since
    // SharedPreferences can't deal with arrays anyway, just store the messages
    // as 4 separate strings.
    public static final int NUM_CANNED_RESPONSES = 4;
    public static final String KEY_CANNED_RESPONSE_PREF_1 = "canned_response_pref_1";
    public static final String KEY_CANNED_RESPONSE_PREF_2 = "canned_response_pref_2";
    public static final String KEY_CANNED_RESPONSE_PREF_3 = "canned_response_pref_3";
    public static final String KEY_CANNED_RESPONSE_PREF_4 = "canned_response_pref_4";

    public static final String AUTHORITY_LEGACY_RESPONSES =
            "com.android.server.telecom.legacy.responses";
    public static final String METHOD_GET_LEGACY_RESPONSES = "getLegacyResponses";

    public static final String ACTION_UPDATE_CANNED_TEXT_MESSAGES =
            "com.android.server.telecom.ACTION_UPDATE_CANNED_TEXT_MESSAGES";
    public static final String EXTRA_CANNED_RESPONSE_1 = "canned_response_1";
    public static final String EXTRA_CANNED_RESPONSE_2 = "canned_response_2";
    public static final String EXTRA_CANNED_RESPONSE_3 = "canned_response_3";
    public static final String EXTRA_CANNED_RESPONSE_4 = "canned_response_4";

    /**
     * Helper routine to save 4 quick response strings into SharedPreferences.
     */
    private static void saveQuickResponses(SharedPreferences prefs, String resp1, String resp2,
            String resp3, String resp4) {
        final SharedPreferences.Editor editor = prefs.edit();
        editor.putString(KEY_CANNED_RESPONSE_PREF_1, resp1);
        editor.putString(KEY_CANNED_RESPONSE_PREF_2, resp2);
        editor.putString(KEY_CANNED_RESPONSE_PREF_3, resp3);
        editor.putString(KEY_CANNED_RESPONSE_PREF_4, resp4);
        editor.apply();
    }

    /**
     * Checks if any of the 4 canned response keys exist in SharedPreferences.
     */
    public static boolean hasAnyQuickResponses(SharedPreferences prefs) {
        if (prefs == null) {
            return false;
        }
        return prefs.contains(KEY_CANNED_RESPONSE_PREF_1)
                || prefs.contains(KEY_CANNED_RESPONSE_PREF_2)
                || prefs.contains(KEY_CANNED_RESPONSE_PREF_3)
                || prefs.contains(KEY_CANNED_RESPONSE_PREF_4);
    }

    /**
     * Checks if any of the 4 canned response keys exist in a Bundle.
     */
    public static boolean hasAnyQuickResponses(Bundle bundle) {
        if (bundle == null) {
            return false;
        }
        return bundle.containsKey(KEY_CANNED_RESPONSE_PREF_1)
                || bundle.containsKey(KEY_CANNED_RESPONSE_PREF_2)
                || bundle.containsKey(KEY_CANNED_RESPONSE_PREF_3)
                || bundle.containsKey(KEY_CANNED_RESPONSE_PREF_4);
    }

    /**
     * As of L, QuickResponses were moved from Telephony to Telecom. Because of
     * this, we need to make sure that we migrate any old QuickResponses to our
     * current SharedPreferences.  This is a lazy migration as it happens only when
     * the QuickResponse settings are viewed or if they are queried via RespondViaSmsManager.
     */
    public static void maybeMigrateLegacyQuickResponses(Context context) {
        // The algorithm will go as such:
        // If Telecom QuickResponses exist, we will skip migration because this implies
        // that a user has already specified their desired QuickResponses and have abandoned any
        // older QuickResponses.
        // Then, if Telephony QuickResponses exist, we will move those to Telecom.
        // If neither exist, we'll populate Telecom with the default QuickResponses.
        // This guarantees the caller that QuickResponses exist in SharedPreferences after this
        // function is called.

        Log.d(LOG_TAG, "maybeMigrateLegacyQuickResponses() - Starting");
        final SharedPreferences prefs = context.getSharedPreferences(
                SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE);

        final boolean responsesExist = hasAnyQuickResponses(prefs);
        if (responsesExist) {
            // Skip if the user has set any canned responses.
            Log.d(LOG_TAG, "maybeMigrateLegacyQuickResponses() - Telecom QuickResponses exist");
            return;
        }
        Log.d(LOG_TAG, "maybeMigrateLegacyQuickResponses() - No local QuickResponses");

        if (Flags.migrateQuickResponsesToTelecomUi()) {
            // ContentProvider migration: allows unprivileged TelecomUi to pull legacy
            // user-defined QuickResponses cross-process from system-privileged Telecom.
            try {
                android.net.Uri uri = android.net.Uri.parse(
                        "content://" + AUTHORITY_LEGACY_RESPONSES);
                android.os.Bundle result = context.getContentResolver().call(
                        uri, METHOD_GET_LEGACY_RESPONSES, null, null);
                if (hasAnyQuickResponses(result)) {
                    Log.d(LOG_TAG, "maybeMigrateLegacyQuickResponses() - "
                            + "Using Telecom QuickResponses via Provider.");
                    String resp1 = result.getString(KEY_CANNED_RESPONSE_PREF_1,
                            TelecomResourceId.getString(
                                    context, "respond_via_sms_canned_response_1"));
                    String resp2 = result.getString(KEY_CANNED_RESPONSE_PREF_2,
                            TelecomResourceId.getString(
                                    context, "respond_via_sms_canned_response_2"));
                    String resp3 = result.getString(KEY_CANNED_RESPONSE_PREF_3,
                            TelecomResourceId.getString(
                                    context, "respond_via_sms_canned_response_3"));
                    String resp4 = result.getString(KEY_CANNED_RESPONSE_PREF_4,
                            TelecomResourceId.getString(
                                    context, "respond_via_sms_canned_response_4"));

                    saveQuickResponses(prefs, resp1, resp2, resp3, resp4);
                    return;
                }
            } catch (IllegalArgumentException | SecurityException e) {
                Log.e(LOG_TAG, "maybeMigrateLegacyQuickResponses() - "
                        + "Provider error during migration.", e);
            } catch (Exception e) {
                // Catch-all to guarantee security or IPC failures never crash caller during boot.
                Log.e(LOG_TAG, "maybeMigrateLegacyQuickResponses() - "
                        + "Failed to pull via ContentProvider.", e);
            }
        } else {
            // Due to splitting Telecom and TelecomUi into separate processes, the Telecom
            // process cannot directly access private SharedPreferences belonging to TelecomUi.
            // This is intended to be run from the TelecomUi context to migrate any existing
            // user-defined QuickResponses from Telecom to TelecomUi, attempting to preserve
            // the user's saved responses.
            Context telecomContext = null;
            try {
                telecomContext = context.createPackageContext(PACKAGE_NAME_TELECOM, 0);
            } catch (PackageManager.NameNotFoundException e) {
                Log.e(LOG_TAG, "maybeMigrateLegacyQuickResponses() - "
                        + "Can't find Telecom package.", e);
            }

            if (telecomContext != null) {
                Log.d(LOG_TAG, "maybeMigrateLegacyQuickResponses() - "
                        + "Using Telecom QuickResponses.");
                final SharedPreferences oldPrefs = telecomContext.getSharedPreferences(
                        SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE);
                if (hasAnyQuickResponses(oldPrefs)) {
                    String cannedResponse1 = oldPrefs.getString(KEY_CANNED_RESPONSE_PREF_1,
                            TelecomResourceId.getString(
                                    context, "respond_via_sms_canned_response_1"));
                    String cannedResponse2 = oldPrefs.getString(KEY_CANNED_RESPONSE_PREF_2,
                            TelecomResourceId.getString(
                                    context, "respond_via_sms_canned_response_2"));
                    String cannedResponse3 = oldPrefs.getString(KEY_CANNED_RESPONSE_PREF_3,
                            TelecomResourceId.getString(
                                    context, "respond_via_sms_canned_response_3"));
                    String cannedResponse4 = oldPrefs.getString(KEY_CANNED_RESPONSE_PREF_4,
                            TelecomResourceId.getString(
                                    context, "respond_via_sms_canned_response_4"));

                    saveQuickResponses(prefs, cannedResponse1, cannedResponse2,
                            cannedResponse3, cannedResponse4);
                    return;
                }
            }
        }

        // We don't have local QuickResponses, let's see if they live in
        // the Telephony package and we'll fall back on using our default values.
        Context telephonyContext = null;
        try {
            telephonyContext = context.createPackageContext(PACKAGE_NAME_TELEPHONY, 0);
        } catch (PackageManager.NameNotFoundException e) {
            Log.e(LOG_TAG, "maybeMigrateLegacyQuickResponses() - Can't find Telephony package.", e);
        }

        // Read the old canned responses from the Telephony SharedPreference if possible.
        if (telephonyContext != null) {
            Log.d(LOG_TAG, "maybeMigrateLegacyQuickResponses() - Using Telephony QuickResponses.");
            final SharedPreferences oldPrefs = telephonyContext.getSharedPreferences(
                    SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE);
            if (!hasAnyQuickResponses(oldPrefs)) {
                // Skip migration if old responses don't exist.
                // If they exist, the first canned response should be present.
                return;
            }
            String cannedResponse1 = oldPrefs.getString(KEY_CANNED_RESPONSE_PREF_1,
                    TelecomResourceId.getString(context, "respond_via_sms_canned_response_1"));
            String cannedResponse2 = oldPrefs.getString(KEY_CANNED_RESPONSE_PREF_2,
                    TelecomResourceId.getString(context, "respond_via_sms_canned_response_2"));
            String cannedResponse3 = oldPrefs.getString(KEY_CANNED_RESPONSE_PREF_3,
                    TelecomResourceId.getString(context, "respond_via_sms_canned_response_3"));
            String cannedResponse4 = oldPrefs.getString(KEY_CANNED_RESPONSE_PREF_4,
                    TelecomResourceId.getString(context, "respond_via_sms_canned_response_4"));

            // Write them into Telecom SharedPreferences.
            final SharedPreferences.Editor editor = prefs.edit();
            editor.putString(KEY_CANNED_RESPONSE_PREF_1, cannedResponse1);
            editor.putString(KEY_CANNED_RESPONSE_PREF_2, cannedResponse2);
            editor.putString(KEY_CANNED_RESPONSE_PREF_3, cannedResponse3);
            editor.putString(KEY_CANNED_RESPONSE_PREF_4, cannedResponse4);
            editor.commit();
        }

        Log.d(LOG_TAG, "maybeMigrateLegacyQuickResponses() - Done.");
        return;
    }

    /**
     * Determine if the user has changed any of the quick responses back to exactly the same text as
     * the default text.  If they did, clear the preference so we'll rely on the default value and
     * still be able to re-translate automatically when language changes occur.
     *
     * @param context The current context.
     * @param prefs   The quick response shared prefs.
     */
    public static void maybeResetQuickResponses(Context context, SharedPreferences prefs) {
        String defaultResponse1 = TelecomResourceId.getString(context,
                "respond_via_sms_canned_response_1");
        String currentValue1 = prefs.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1, "");
        if (currentValue1.equals(defaultResponse1)) {
            prefs.edit().remove(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1).apply();
            Log.i(LOG_TAG,
                     "maybeResetQuickResponses: response 1 is identical to default; clear pref.");
        }

        String defaultResponse2 = TelecomResourceId.getString(context,
                "respond_via_sms_canned_response_2");
        String currentValue2 = prefs.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2, "");
        if (currentValue2.equals(defaultResponse2)) {
            prefs.edit().remove(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2).apply();
            Log.i(LOG_TAG,
                     "maybeResetQuickResponses: response 2 is identical to default; clear pref.");
        }

        String defaultResponse3 = TelecomResourceId.getString(context,
                "respond_via_sms_canned_response_3");
        String currentValue3 = prefs.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3, "");
        if (currentValue3.equals(defaultResponse3)) {
            prefs.edit().remove(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3).apply();
            Log.i(LOG_TAG,
                     "maybeResetQuickResponses: response 3 is identical to default; clear pref.");
        }

        String defaultResponse4 = TelecomResourceId.getString(context,
                "respond_via_sms_canned_response_4");
        String currentValue4 = prefs.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4, "");
        if (currentValue4.equals(defaultResponse4)) {
            prefs.edit().remove(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4).apply();
            Log.i(LOG_TAG,
                     "maybeResetQuickResponses: response 4 is identical to default; clear pref.");
        }
    }
}
