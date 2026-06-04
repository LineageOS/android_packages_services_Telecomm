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

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;

import androidx.test.rule.ActivityTestRule;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class CallForwardingConfirmationDialogActivityTest {

    @Rule
    public ActivityTestRule<CallForwardingConfirmationDialogActivity> mActivityRule =
            new ActivityTestRule<>(CallForwardingConfirmationDialogActivity.class);

    @Test
    public void testActivityLaunch_WithResultReceiver() {
        Intent intent = new Intent();
        ResultReceiver receiver = new ResultReceiver(new Handler(Looper.getMainLooper())) {
            @Override
            protected void onReceiveResult(int resultCode, Bundle resultData) {
            }
        };
        intent.putExtra(
                CallForwardingConfirmationDialogActivity
                        .EXTRA_CALL_FORWARDING_CONFIRMATION_DIALOG_RESULT_RECEIVER,
                receiver);

        mActivityRule.launchActivity(intent);
        CallForwardingConfirmationDialogActivity activity = mActivityRule.getActivity();
        assertNotNull("Activity should be launched", activity);
    }

    @Test
    public void testActivityLaunch_WithoutResultReceiver_FinishesImmediately() {
        Intent intent = new Intent();
        mActivityRule.launchActivity(intent);
        CallForwardingConfirmationDialogActivity activity = mActivityRule.getActivity();
        assertNotNull("Activity should be launched", activity);
        assertTrue("Activity should finish immediately if no ResultReceiver is provided",
                activity.isFinishing());
    }
}
