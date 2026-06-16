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

package com.android.server.telecom.tests;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Notification;
import android.content.res.Resources;
import android.net.Uri;
import android.os.UserHandle;
import android.telecom.TelecomManager;
import android.telephony.TelephonyManager;

import androidx.test.filters.SmallTest;

import com.android.internal.telecom.IConnectionService;
import com.android.internal.telecom.ILocalVoicemailService;
import com.android.server.telecom.AppLabelProxy;
import com.android.server.telecom.Call;
import com.android.server.telecom.CallState;
import com.android.server.telecom.LocalVoicemailController;
import com.android.server.telecom.ui.LocalVoicemailNotification;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import java.util.List;
import java.util.concurrent.Executor;

@RunWith(JUnit4.class)
public class LocalVoicemailNotificationTest extends TelecomTestCase {

    @Mock
    private AppLabelProxy mAppLabelProxy;
    @Mock
    private LocalVoicemailController mLocalVoicemailController;
    private Executor mExecutor = Runnable::run;

    private LocalVoicemailNotification mLocalVoicemailNotification;

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();
        mLocalVoicemailNotification = new LocalVoicemailNotification(mContext, mAppLabelProxy,
                mExecutor, mFeatureFlags, mLocalVoicemailController);
        when(mContext.getString(anyInt())).thenReturn("string");
        when(mContext.getText(anyInt())).thenReturn("text");
        when(mAppLabelProxy.getAppLabel(anyString(), any())).thenReturn("AppName");
    }

    @SmallTest
    @Test
    public void testOnCallAddedLocalVoicemail() {
        Call call = mock(Call.class);
        when(call.getState()).thenReturn(CallState.LOCAL_VOICEMAIL);
        when(call.getId()).thenReturn("1");
        when(call.getHandlePresentation()).thenReturn(TelecomManager.PRESENTATION_ALLOWED);

        mLocalVoicemailNotification.onCallAdded(call);
        // Verify notification logic - would need to mock UserUtil.processNotification
    }

    @SmallTest
    @Test
    public void testOnCallStateChanged() {
        Call call = mock(Call.class);
        when(call.getId()).thenReturn("1");
        when(call.getHandlePresentation()).thenReturn(TelecomManager.PRESENTATION_ALLOWED);

        mLocalVoicemailNotification.onCallStateChanged(call, CallState.ACTIVE,
                CallState.LOCAL_VOICEMAIL);
        // Verify tracked
    }

    @SmallTest
    @Test
    public void testOnCallRemovedBeforeVoicemailStarts() {
        Call call = mock(Call.class);
        when(call.getId()).thenReturn("1");
        when(call.getHandlePresentation()).thenReturn(TelecomManager.PRESENTATION_ALLOWED);
        when(call.getAssociatedUser()).thenReturn(UserHandle.CURRENT);

        // Schedule voicemail (shows "Send to Voicemail" notification)
        mLocalVoicemailNotification.onLocalVoicemailScheduled(call);

        // Verify notification was posted.
        verify(mComponentContextFixture.getNotificationManager()).notify(
                anyString(), // tag
                eq(LocalVoicemailNotification.SEND_TO_VOICEMAIL_NOTIFICATION_ID),
                any(Notification.class)
        );

        // Remove the call before it enters LOCAL_VOICEMAIL state
        mLocalVoicemailNotification.onCallRemoved(call);

        // Verify notification was cancelled.
        verify(mComponentContextFixture.getNotificationManager()).cancel(
                anyString(), // tag
                eq(LocalVoicemailNotification.SEND_TO_VOICEMAIL_NOTIFICATION_ID)
        );
    }

    @SmallTest
    @Test
    public void testShowSendToVoicemailNotification_FormattedPhoneNumber() {
        Call call = mock(Call.class);
        when(call.getId()).thenReturn("1");
        when(call.getAssociatedUser()).thenReturn(UserHandle.CURRENT);
        when(call.getCallerDisplayName()).thenReturn("");
        Uri address = Uri.parse("tel:5551234567");
        when(call.getHandle()).thenReturn(address);
        when(call.getHandlePresentation()).thenReturn(TelecomManager.PRESENTATION_ALLOWED);
        when(mLocalVoicemailController.getActiveLocalVoicemailService(call))
                .thenReturn("com.example.vm");

        TelephonyManager telephonyManager = mContext.getSystemService(TelephonyManager.class);
        when(telephonyManager.getNetworkCountryIso()).thenReturn("US");

        Resources resources = mContext.getResources();
        int fakeResId = 12345;
        when(resources.getIdentifier(
                eq("notification_send_to_voicemail_details"), eq("string"), anyString()))
                .thenReturn(fakeResId);

        when(resources.getString(eq(fakeResId), any(), any())).thenReturn(
                "Notification Content");

        mLocalVoicemailNotification.onLocalVoicemailScheduled(call);

        ArgumentCaptor<String> stringCaptor = ArgumentCaptor.forClass(String.class);
        verify(resources).getString(eq(fakeResId), stringCaptor.capture(),
                stringCaptor.capture());
        List<String> args = stringCaptor.getAllValues();
        assertEquals(2, args.size());
        assertEquals("AppName", args.get(0));
        String formatted = args.get(1);
        assertTrue(formatted.contains("555"));
        assertTrue(formatted.contains("123"));
        assertTrue(formatted.contains("4567"));
    }

    @SmallTest
    @Test
    public void testCallAnswerDismissesSendToVmNotification() {
        Call call = mock(Call.class);
        when(call.getId()).thenReturn("1");
        when(call.getHandlePresentation()).thenReturn(TelecomManager.PRESENTATION_ALLOWED);
        when(call.getAssociatedUser()).thenReturn(UserHandle.CURRENT);

        // Schedule voicemail (shows "Send to Voicemail" notification)
        mLocalVoicemailNotification.onLocalVoicemailScheduled(call);

        // Verify notification was posted.
        verify(mComponentContextFixture.getNotificationManager()).notify(
                anyString(), // tag
                eq(LocalVoicemailNotification.SEND_TO_VOICEMAIL_NOTIFICATION_ID),
                any(Notification.class)
        );

        mLocalVoicemailNotification.onCallStateChanged(call, CallState.RINGING,
                CallState.ACTIVE);

        // Verify notification was cancelled.
        verify(mComponentContextFixture.getNotificationManager()).cancel(
                anyString(), // tag
                eq(LocalVoicemailNotification.SEND_TO_VOICEMAIL_NOTIFICATION_ID)
        );
    }

    @SmallTest
    @Test
    public void testLocalVmDismissesSendToVmNotification() {
        Call call = mock(Call.class);
        when(call.getId()).thenReturn("1");
        when(call.getHandlePresentation()).thenReturn(TelecomManager.PRESENTATION_ALLOWED);
        when(call.getAssociatedUser()).thenReturn(UserHandle.CURRENT);

        // Schedule voicemail (shows "Send to Voicemail" notification)
        mLocalVoicemailNotification.onLocalVoicemailScheduled(call);

        // Verify notification was posted.
        verify(mComponentContextFixture.getNotificationManager()).notify(
                anyString(), // tag
                eq(LocalVoicemailNotification.SEND_TO_VOICEMAIL_NOTIFICATION_ID),
                any(Notification.class)
        );

        mLocalVoicemailNotification.onCallStateChanged(call, CallState.RINGING,
                CallState.LOCAL_VOICEMAIL);

        // Verify notification was cancelled.
        verify(mComponentContextFixture.getNotificationManager()).cancel(
                anyString(), // tag
                eq(LocalVoicemailNotification.SEND_TO_VOICEMAIL_NOTIFICATION_ID)
        );
    }

    @SmallTest
    @Test
    public void testShowLocalVoicemailProcessingNotification_FormattedPhoneNumber() {
        Call call = mock(Call.class);
        when(call.getState()).thenReturn(CallState.LOCAL_VOICEMAIL);
        when(call.getId()).thenReturn("1");
        when(call.getAssociatedUser()).thenReturn(UserHandle.CURRENT);
        when(call.getCallerDisplayName()).thenReturn("");
        Uri address = Uri.parse("tel:5551234567");
        when(call.getHandle()).thenReturn(address);
        when(call.getHandlePresentation()).thenReturn(TelecomManager.PRESENTATION_ALLOWED);
        when(mLocalVoicemailController.getActiveLocalVoicemailService(call))
                .thenReturn("com.example.vm");

        TelephonyManager telephonyManager = mContext.getSystemService(TelephonyManager.class);
        when(telephonyManager.getNetworkCountryIso()).thenReturn("US");

        Resources resources = mContext.getResources();
        int fakeResId = 12346;
        when(resources.getIdentifier(
                eq("notification_local_voicemail_details"), eq("string"), anyString()))
                .thenReturn(fakeResId);

        when(resources.getString(eq(fakeResId), any(), any())).thenReturn(
                "Notification Content");

        mLocalVoicemailNotification.onCallAdded(call);

        ArgumentCaptor<String> stringCaptor = ArgumentCaptor.forClass(String.class);
        verify(resources).getString(eq(fakeResId), stringCaptor.capture(),
                stringCaptor.capture());
        List<String> args = stringCaptor.getAllValues();
        assertEquals(2, args.size());
        assertEquals("AppName", args.get(0));
        String formatted = args.get(1);
        assertTrue(formatted.contains("555"));
        assertTrue(formatted.contains("123"));
        assertTrue(formatted.contains("4567"));
    }
}
