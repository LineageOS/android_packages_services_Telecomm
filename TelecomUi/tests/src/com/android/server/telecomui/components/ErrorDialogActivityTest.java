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

package com.android.server.telecomui.components;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.Intent;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class ErrorDialogActivityTest {

    @Rule
    public ActivityTestRule<ErrorDialogActivity> mActivityRule =
            new ActivityTestRule<>(ErrorDialogActivity.class);

    @Test
    public void testActivityLaunch_WithGenericErrorMessage() {
        Intent intent = new Intent();
        intent.putExtra(ErrorDialogActivity.ERROR_MESSAGE_STRING_EXTRA, "Test Error");
        mActivityRule.launchActivity(intent);

        ErrorDialogActivity activity = mActivityRule.getActivity();
        assertNotNull("Activity should be launched", activity);
        assertNotNull("Dialog should be showing", activity.mDialog);
        assertTrue("Dialog should be showing", activity.mDialog.isShowing());
    }

    @Test
    public void testActivityLaunch_WithVoicemailDialog() {
        Intent intent = new Intent();
        intent.putExtra(ErrorDialogActivity.SHOW_MISSING_VOICEMAIL_NO_DIALOG_EXTRA, true);
        mActivityRule.launchActivity(intent);

        ErrorDialogActivity activity = mActivityRule.getActivity();
        assertNotNull("Activity should be launched", activity);
        assertNotNull("Dialog should be showing", activity.mDialog);
        assertTrue("Dialog should be showing", activity.mDialog.isShowing());
    }

    @Test
    public void testActivityLaunch_RecreateDismissesOldDialog() {
        Intent intent = new Intent();
        intent.putExtra(ErrorDialogActivity.ERROR_MESSAGE_STRING_EXTRA, "Test Error");
        mActivityRule.launchActivity(intent);

        ErrorDialogActivity activity = mActivityRule.getActivity();
        assertNotNull("Activity should be launched", activity);
        AlertDialog oldDialog = activity.mDialog;
        assertNotNull("Dialog should be showing", oldDialog);

        activity.runOnUiThread(activity::recreate);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();

        assertTrue("Old dialog should be dismissed after recreate", !oldDialog.isShowing());
    }
}
