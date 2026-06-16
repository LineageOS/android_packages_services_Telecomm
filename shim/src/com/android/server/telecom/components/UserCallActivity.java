/*
 * Copyright (C) 2013 The Android Open Source Project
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

package com.android.server.telecom.components;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.telecom.TelecomManager;
import android.util.Log;

/**
 * Activity that handles system CALL actions and forwards them to TelecomUi.
 */
public class UserCallActivity extends Activity {
    private static final String TAG = "UserCallActivity[TS]";
    private static final String FALLBACK_TELECOM_UI_PACKAGE = "com.android.server.telecomui";
    private static final String ACTION_CALL_TRAMPOLINE =
            "com.android.internal.telecom.action.CALL_TRAMPOLINE";
    // Note: although the telecom ui package changes, the UserCallActivity namespace
    // stays the same. The prefix should not be overwritten based on UI package name.
    private static final String ACTION_ACTIVITY_NAME =
            "com.android.server.telecomui.components.UserCallActivity";
    private static final String EXTRA_TRAMPOLINE_CALLING_PACKAGE =
            "android.telecom.extra.TRAMPOLINE_CALLING_PACKAGE";
    private static final String EXTRA_TRAMPOLINE_CALLING_UID =
            "android.telecom.extra.TRAMPOLINE_CALLING_UID";


    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        String pkgName = getTelecomUiPackageName();
        Intent intent = getIntent();
        verifyCallAction(intent);
        Intent newIntent = new Intent(intent);
        newIntent.setAction(ACTION_CALL_TRAMPOLINE);
        newIntent.setComponent(new ComponentName(pkgName, ACTION_ACTIVITY_NAME));
        newIntent.setFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT);

        String callingPackage = getLaunchedFromPackage();
        if (callingPackage != null) {
            newIntent.putExtra(EXTRA_TRAMPOLINE_CALLING_PACKAGE, callingPackage);
        } else {
            newIntent.removeExtra(EXTRA_TRAMPOLINE_CALLING_PACKAGE);
        }

        int callingUid = getLaunchedFromUid();
        if (callingUid != android.os.Process.INVALID_UID) {
            newIntent.putExtra(EXTRA_TRAMPOLINE_CALLING_UID, callingUid);
        } else {
            newIntent.removeExtra(EXTRA_TRAMPOLINE_CALLING_UID);
        }

        ActivityOptions options = ActivityOptions.makeBasic();
        // Explicitly share the caller's identity across the IPC boundary so TelecomUi
        // can securely trust the EXTRA_TRAMPOLINE_CALLING_PACKAGE payload.
        options.setShareIdentityEnabled(true);
        startActivity(newIntent, options.toBundle());
        finish();
    }

    private String getTelecomUiPackageName() {
        TelecomManager manager = getSystemService(TelecomManager.class);
        if (manager == null) {
            Log.wtf(TAG, "getTelecomUiPackageName: couldn't get telecommanager");
            return FALLBACK_TELECOM_UI_PACKAGE;
        }

        // This is weird looking, but the idea is that creating this intent will cause
        // TelecomManager to query telecom for the name of TelecomUi in setPackage.
        // Don't use this intent, simply create to extract the correct package name.
        Intent blockedNumbersIntent = manager.createManageBlockedNumbersIntent();

        String pkgName = blockedNumbersIntent.getPackage();
        if (pkgName == null) {
            Log.wtf(TAG, "getTelecomUiPackageName: couldn't resolve");
            return FALLBACK_TELECOM_UI_PACKAGE;
        }

        return pkgName;
    }

    private void verifyCallAction(Intent intent) {
        if (getClass().getName().equals(intent.getComponent().getClassName())) {
            // If we were launched directly from the CallActivity, not one of its more privileged
            // aliases, then make sure that only the non-privileged actions are allowed.
            if (!Intent.ACTION_CALL.equals(intent.getAction())) {
                Log.w(TAG, "Attempt to deliver non-CALL action; forcing to CALL");
                intent.setAction(Intent.ACTION_CALL);
            }
        }
    }
}
