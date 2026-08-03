/*
 * Copyright (C) 2024 The Android Open Source Project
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

import android.content.Context;
import android.os.Looper;
import android.telephony.TelephonyManager;
import android.net.ConnectivityManager;

import androidx.test.filters.SmallTest;

import com.android.server.telecom.Call;
import com.android.server.telecom.metrics.CallStats;
import com.android.server.telecom.nano.PulledAtomsClass;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import com.android.internal.telecom.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;
import org.mockito.Mock;

import java.io.File;
import java.io.FileOutputStream;

@RunWith(JUnit4.class)
public class CallStatsTest extends TelecomTestCase {
    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    private CallStats mCallStats;
    private Context mSpyContext;
    private Looper mLooper;

    @Mock
    FileOutputStream mFileOutputStream;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        mSpyContext = spy(mContext);
        mLooper = getLooper();
        File tempFile = File.createTempFile("call_stats_test", ".atom");
        doReturn(tempFile).when(mSpyContext).getFileStreamPath(anyString());
        doReturn(mFileOutputStream).when(mSpyContext).openFileOutput(anyString(), anyInt());

        TelephonyManager tm = mock(TelephonyManager.class);
        doReturn(tm).when(mSpyContext).getSystemService(TelephonyManager.class);
        ConnectivityManager cm = mock(ConnectivityManager.class);
        doReturn(cm).when(mSpyContext).getSystemService(ConnectivityManager.class);

        mCallStats = new CallStats(mSpyContext, mLooper, true, false);
        waitForHandlerAction(mCallStats, 1000);
    }

    @After
    @Override
    public void tearDown() throws Exception {
        super.tearDown();
    }

    @SmallTest
    @Test
    public void testLog() {
        int direction = 1;
        boolean isExternal = false;
        boolean isEmergency = false;
        boolean isMultipleAudioAvailable = true;
        int accountType = 1;
        int uid = 10001;
        int disconnectCause = 2;
        int simultaneousType = 0;
        boolean hasVideoCall = false;
        int rat = 1;
        int duration = 5000;

        mCallStats.log(direction, isExternal, isEmergency, isMultipleAudioAvailable, accountType,
                uid, disconnectCause, simultaneousType, hasVideoCall, rat, duration);
        waitForHandlerAction(mCallStats, 1000);

        assertEquals(1, mCallStats.mPulledAtoms.callStats.length);
        PulledAtomsClass.CallStats stats = mCallStats.mPulledAtoms.callStats[0];
        assertEquals(direction, stats.getCallDirection());
        assertEquals(isExternal, stats.getExternalCall());
        assertEquals(isEmergency, stats.getEmergencyCall());
        assertEquals(isMultipleAudioAvailable, stats.getMultipleAudioAvailable());
        assertEquals(accountType, stats.getAccountType());
        assertEquals(uid, stats.getUid());
        assertEquals(disconnectCause, stats.getDisconnectCause());
        assertEquals(simultaneousType, stats.getSimultaneousType());
        assertEquals(hasVideoCall, stats.getVideoCall());
        assertEquals(rat, stats.getRatOnEnd());
        assertEquals(1, stats.getCount());
        assertEquals(duration, stats.getAverageDurationMs());
    }

    @SmallTest
    @Test
    public void testOnAudioDevicesChange() {
        Call mockCall = mock(Call.class);
        doReturn("call_id").when(mockCall).getId();
        doReturn(false).when(mockCall).isIncoming();
        doReturn(true).when(mockCall).isOutgoing();
        doReturn(false).when(mockCall).isExternalCall();
        doReturn(false).when(mockCall).isEmergencyCall();
        doReturn(new android.telecom.DisconnectCause(android.telecom.DisconnectCause.LOCAL))
                .when(mockCall).getDisconnectCause();
        com.android.server.telecom.Call.CallingPackageIdentity identity =
                new com.android.server.telecom.Call.CallingPackageIdentity();
        identity.mCallingPackageUid = 10001;
        doReturn(identity).when(mockCall).getCallingPackageIdentity();

        // 1. Initially no multiple audio devices
        mCallStats.onAudioDevicesChange(false);
        waitForHandlerAction(mCallStats, 1000);

        // 2. Start a call
        mCallStats.onCallStart(mockCall);
        waitForHandlerAction(mCallStats, 1000);

        // 3. Change to multiple audio devices available
        mCallStats.onAudioDevicesChange(true);
        waitForHandlerAction(mCallStats, 1000);

        // 4. End the call
        mCallStats.onCallEnd(mockCall);
        waitForHandlerAction(mCallStats, 1000);

        // 5. Verify that multiple audio was available (it should have been moved)
        assertEquals(1, mCallStats.mPulledAtoms.callStats.length);
        assertEquals(true, mCallStats.mPulledAtoms.callStats[0].getMultipleAudioAvailable());
    }

    @SmallTest
    @Test
    public void testOnNonTelecomCallEnd() {
        int uid = 10001;
        long duration = 3000;
        mCallStats.onNonTelecomCallEnd(true, uid, duration);
        waitForHandlerAction(mCallStats, 1000);

        assertEquals(1, mCallStats.mPulledAtoms.callStats.length);
        PulledAtomsClass.CallStats stats = mCallStats.mPulledAtoms.callStats[0];
        assertEquals(uid, stats.getUid());
        assertEquals(duration, stats.getAverageDurationMs());
    }

    @SmallTest
    @Test
    public void testOnNonTelecomCallEndConcurrently() throws Exception {
        int uid = 10001;
        int threads = 10;
        int callsPerThread = 100;
        java.util.concurrent.CountDownLatch latch =
                new java.util.concurrent.CountDownLatch(threads);

        for (int i = 0; i < threads; i++) {
            new Thread(() -> {
                for (int j = 0; j < callsPerThread; j++) {
                    mCallStats.onNonTelecomCallEnd(true, uid, 1000);
                }
                latch.countDown();
            }).start();
        }

        latch.await();
        waitForHandlerAction(mCallStats, 5000);

        assertEquals(1, mCallStats.mPulledAtoms.callStats.length);
        assertEquals(threads * callsPerThread, mCallStats.mPulledAtoms.callStats[0].getCount());
    }

    @SmallTest
    @Test
    @EnableFlags(Flags.FLAG_ALLOW_VOIP_DISCONNECT_CAUSE_ERROR)
    public void testOnCallEnd_voipDisconnectCauseError_flagEnabled() {
        Call mockCall = mock(Call.class);
        doReturn("call_id_1").when(mockCall).getId();
        doReturn(false).when(mockCall).isIncoming();
        doReturn(true).when(mockCall).isOutgoing();
        doReturn(false).when(mockCall).isExternalCall();
        doReturn(false).when(mockCall).isEmergencyCall();
        doReturn(true).when(mockCall).isDisconnectedByApp();
        doReturn(new android.telecom.DisconnectCause(android.telecom.DisconnectCause.ERROR))
                .when(mockCall).getDisconnectCause();
        com.android.server.telecom.Call.CallingPackageIdentity identity =
                new com.android.server.telecom.Call.CallingPackageIdentity();
        identity.mCallingPackageUid = 10001;
        doReturn(identity).when(mockCall).getCallingPackageIdentity();

        mCallStats.onCallEnd(mockCall);
        waitForHandlerAction(mCallStats, 1000);

        assertEquals(1, mCallStats.mPulledAtoms.callStats.length);
        assertEquals(1000, mCallStats.mPulledAtoms.callStats[0].getDisconnectCause());
    }

    @SmallTest
    @Test
    @DisableFlags(Flags.FLAG_ALLOW_VOIP_DISCONNECT_CAUSE_ERROR)
    public void testOnCallEnd_voipDisconnectCauseError_flagDisabled() {
        Call mockCall = mock(Call.class);
        doReturn("call_id_2").when(mockCall).getId();
        doReturn(false).when(mockCall).isIncoming();
        doReturn(true).when(mockCall).isOutgoing();
        doReturn(false).when(mockCall).isExternalCall();
        doReturn(false).when(mockCall).isEmergencyCall();
        doReturn(true).when(mockCall).isDisconnectedByApp();
        doReturn(new android.telecom.DisconnectCause(android.telecom.DisconnectCause.ERROR))
                .when(mockCall).getDisconnectCause();
        com.android.server.telecom.Call.CallingPackageIdentity identity =
                new com.android.server.telecom.Call.CallingPackageIdentity();
        identity.mCallingPackageUid = 10001;
        doReturn(identity).when(mockCall).getCallingPackageIdentity();

        mCallStats.onCallEnd(mockCall);
        waitForHandlerAction(mCallStats, 1000);

        assertEquals(1, mCallStats.mPulledAtoms.callStats.length);
        assertEquals(android.telecom.DisconnectCause.ERROR,
                mCallStats.mPulledAtoms.callStats[0].getDisconnectCause());
    }
}
