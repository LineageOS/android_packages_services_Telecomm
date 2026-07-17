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

/**
 * Used to display a confirmation dialog from within the Telecom service when the user dials a
 * call forwarding USSD code.
 */
public class CallForwardingConfirmationDialogActivity extends Activity {
    private static final String TAG =
            CallForwardingConfirmationDialogActivity.class.getSimpleName();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ResultReceiver resultReceiver = getIntent().getParcelableExtra(
                UiConstants.EXTRA_CALL_FORWARDING_CONFIRMATION_DIALOG_RESULT_RECEIVER,
                ResultReceiver.class);
        if (resultReceiver == null) {
            Log.w(TAG,
                    "CallForwardingConfirmationDialogActivity called with no ResultReceiver extra");
            finish();
            return;
        }

        showConfirmationDialog(resultReceiver);
    }

    private void showConfirmationDialog(ResultReceiver resultReceiver) {
        AlertDialog confirmationDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.call_forwarding_confirmation_dialog_header)
                .setMessage(R.string.call_forwarding_confirmation_dialog_description)
                // Intentionally swapping the positive and negative buttons here per UX design, so
                // the primary (highlighted/filled) button is the default safe action (canceling the
                // call forwarding USSD code) and the secondary button is the dangerous action
                // (proceeding with call forwarding).
                .setNegativeButton(R.string.call_forwarding_confirmation_dialog_proceed_button,
                        (dialog, which) -> {
                            resultReceiver.send(UiConstants.DIALOG_RESULT_OK, null);
                            finish();
                        })
                .setPositiveButton(android.R.string.cancel, (dialog, which) -> {
                    resultReceiver.send(UiConstants.DIALOG_RESULT_CANCEL, null);
                    finish();
                })
                .setOnCancelListener(dialog -> {
                    resultReceiver.send(UiConstants.DIALOG_RESULT_DISMISSED, null);
                    finish();
                })
                .create();

        confirmationDialog.setCanceledOnTouchOutside(false);
        confirmationDialog.show();
    }

    @Override
    public void finish() {
        super.finish();
        // Don't show the return to previous task animation to avoid showing a black screen.
        // Just dismiss the dialog and undim the previous activity immediately.
        overridePendingTransition(0, 0);
    }
}
