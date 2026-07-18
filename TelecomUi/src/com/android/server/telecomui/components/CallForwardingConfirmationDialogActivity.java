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

import com.android.server.telecomui.R;
import com.android.server.telecom.ui.UiConstants;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.ResultReceiver;
import android.util.Log;
import android.view.LayoutInflater;

import com.android.internal.annotations.VisibleForTesting;

/**
 * Used to display a confirmation dialog from within the Telecom service when the user dials a
 * call forwarding USSD code.
 */
public class CallForwardingConfirmationDialogActivity extends Activity {
    private static final String TAG =
            CallForwardingConfirmationDialogActivity.class.getSimpleName();

    @VisibleForTesting(visibility = VisibleForTesting.Visibility.PRIVATE)
    AlertDialog mConfirmationDialog;

    private ResultReceiver mResultReceiver;
    private boolean mResultSent = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // setTheme() must be called before super.onCreate() so that the theme is applied to the
        // activity context before view inflation. This allows view-level attributes (such as
        // android:filterTouchesWhenObscured) resolved from the theme to take effect, protecting the
        // dialog from overlay (tapjacking) attacks.
        setTheme(R.style.Theme_Telecom_CallForwardingConfirmationDialogActivity_FilterTouches);
        super.onCreate(savedInstanceState);

        mResultReceiver = getIntent().getParcelableExtra(
                UiConstants.EXTRA_CALL_FORWARDING_CONFIRMATION_DIALOG_RESULT_RECEIVER,
                ResultReceiver.class);
        if (mResultReceiver == null) {
            Log.w(TAG,
                    "CallForwardingConfirmationDialogActivity called with no ResultReceiver extra");
            finish();
            return;
        }

        showConfirmationDialog();
    }

    private void showConfirmationDialog() {
        mConfirmationDialog = new AlertDialog.Builder(this)
                .setView(R.layout.call_forwarding_confirmation_dialog)
                // Intentionally swapping the positive and negative buttons here per UX design, so
                // the primary (highlighted/filled) button is the default safe action (canceling the
                // call forwarding USSD code) and the secondary button is the dangerous action
                // (proceeding with call forwarding).
                .setNegativeButton(R.string.call_forwarding_confirmation_dialog_proceed_button,
                        (dialog, which) -> {
                            sendResult(UiConstants.DIALOG_RESULT_OK);
                            finish();
                        })
                .setPositiveButton(android.R.string.cancel, (dialog, which) -> {
                    sendResult(UiConstants.DIALOG_RESULT_CANCEL);
                    finish();
                })
                .setOnCancelListener(dialog -> {
                    sendResult(UiConstants.DIALOG_RESULT_DISMISSED);
                    finish();
                })
                .create();

        mConfirmationDialog.setCanceledOnTouchOutside(false);
        mConfirmationDialog.show();
    }

    private void sendResult(int resultCode) {
        if (!mResultSent && mResultReceiver != null) {
            mResultSent = true;
            mResultReceiver.send(resultCode, null);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mConfirmationDialog != null && mConfirmationDialog.isShowing()) {
            mConfirmationDialog.dismiss();
        }
        if (!isChangingConfigurations()) {
            sendResult(UiConstants.DIALOG_RESULT_DISMISSED);
        }
    }

    @Override
    public void finish() {
        super.finish();
        // Don't show the return to previous task animation to avoid showing a black screen.
        // Just dismiss the dialog and undim the previous activity immediately.
        overridePendingTransition(0, 0);
    }
}
