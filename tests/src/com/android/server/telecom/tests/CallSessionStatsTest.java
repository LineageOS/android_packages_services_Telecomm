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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Looper;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.provider.CallLog.Calls;
import android.telecom.CallAudioState;
import android.telecom.DisconnectCause;
import android.util.StatsEvent;

import androidx.test.filters.SmallTest;

import com.android.internal.telecom.flags.Flags;
import com.android.server.telecom.Call;
import com.android.server.telecom.metrics.CallSessionMetrics;
import com.android.server.telecom.metrics.CallSessionStats;
import com.android.server.telecom.nano.PulledAtomsClass;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;
import org.mockito.Mock;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

@RunWith(JUnit4.class)
public class CallSessionStatsTest extends TelecomTestCase {
    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    private CallSessionStats mCallSessionStats;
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
        File tempFile = File.createTempFile("call_session_stats_test", ".atom");
        doReturn(tempFile).when(mSpyContext).getFileStreamPath(anyString());
        doReturn(mFileOutputStream).when(mSpyContext).openFileOutput(anyString(), anyInt());

        PackageManager pm = mock(PackageManager.class);
        doReturn(pm).when(mSpyContext).getPackageManager();

        mCallSessionStats = new CallSessionStats(mSpyContext, mLooper, true, false);
        waitForHandlerAction(mCallSessionStats, 1000);
    }

    @After
    @Override
    public void tearDown() throws Exception {
        super.tearDown();
    }

    @SmallTest
    @Test
    @EnableFlags(Flags.FLAG_EXTRACT_TELECOM_CALL_SESSION_METRICS)
    public void testOnCallEnd_recordsSession() {
        Call mockCall = mock(Call.class);
        CallSessionMetrics sessionMetrics = new CallSessionMetrics();
        sessionMetrics.setTelemetryId(101);
        sessionMetrics.setIsEmergency(true);
        sessionMetrics.setIsVideo(false);
        sessionMetrics.setIsRtt(true);
        sessionMetrics.setIsStartedByCallIntent(true);
        sessionMetrics.setDirection(2); // DIR_OUTGOING
        sessionMetrics.setDisconnectCause(new DisconnectCause(DisconnectCause.LOCAL));
        sessionMetrics.setCallFilteringResult(
                CallSessionMetrics.CALL_FILTERING_RESULT_ALLOWED);
        sessionMetrics.setIsMutedInitially(true);
        sessionMetrics.setInitialAudioRoute(CallAudioState.ROUTE_SPEAKER);
        sessionMetrics.setLastAudioRoute(CallAudioState.ROUTE_BLUETOOTH);
        sessionMetrics.setCallSetupFailureCause(0);
        sessionMetrics.setLastAppConnectionEvent(
                CallSessionMetrics.APP_CONNECTION_EVENT_NEW_CALL_CREATED);

        doReturn(sessionMetrics).when(mockCall).getCallSessionMetrics();
        doReturn(0).when(mockCall).getSimultaneousType();
        doReturn(null).when(mockCall).getCallingPackageIdentity();
        doReturn(null).when(mockCall).getTargetPhoneAccount();
        doReturn(null).when(mockCall).getPhoneAccountFromHandle();

        mCallSessionStats.onCallEnd(mockCall);
        waitForHandlerAction(mCallSessionStats, 1000);

        assertEquals(1, mCallSessionStats.mPulledAtoms.callSession.length);
        PulledAtomsClass.CallSession session = mCallSessionStats.mPulledAtoms.callSession[0];
        assertEquals(101, session.getMetricId());
        assertTrue(session.getIsEmergency());
        assertFalse(session.getIsVideo());
        assertTrue(session.getIsRtt());
        assertTrue(session.getIsStartedByCallIntent());
        assertEquals(2, session.getDirection());
        assertEquals(DisconnectCause.LOCAL, session.getDisconnectCause());
        assertEquals(CallSessionMetrics.CALL_FILTERING_RESULT_ALLOWED,
                session.getCallFilteringResult());
        assertTrue(session.getIsMutedInitially());
        assertEquals(1, session.getInitialAudioRoute()); // CALL_AUDIO_PHONE_SPEAKER
        assertEquals(3, session.getLastAudioRoute()); // CALL_AUDIO_BLUETOOTH
        assertEquals(CallSessionMetrics.MISSED_REASON_NOT_MISSED, session.getMissedCallReason());
        assertEquals(CallSessionMetrics.APP_CONNECTION_EVENT_NEW_CALL_CREATED,
                session.getLastAppConnectionEvent());
    }

    @SmallTest
    @Test
    @EnableFlags(Flags.FLAG_EXTRACT_TELECOM_CALL_SESSION_METRICS)
    public void testOnCallEnd_missedCallReasonMapping() {
        Call mockCall = mock(Call.class);
        CallSessionMetrics sessionMetrics = new CallSessionMetrics();
        sessionMetrics.setTelemetryId(102);
        sessionMetrics.setDisconnectCause(new DisconnectCause(DisconnectCause.MISSED));
        sessionMetrics.setMissedCallReason(Calls.USER_MISSED_SHORT_RING);

        doReturn(sessionMetrics).when(mockCall).getCallSessionMetrics();
        doReturn(0).when(mockCall).getSimultaneousType();
        doReturn(null).when(mockCall).getCallingPackageIdentity();
        doReturn(null).when(mockCall).getTargetPhoneAccount();
        doReturn(null).when(mockCall).getPhoneAccountFromHandle();

        mCallSessionStats.onCallEnd(mockCall);
        waitForHandlerAction(mCallSessionStats, 1000);

        assertEquals(1, mCallSessionStats.mPulledAtoms.callSession.length);
        PulledAtomsClass.CallSession session = mCallSessionStats.mPulledAtoms.callSession[0];
        assertEquals(CallSessionMetrics.MISSED_REASON_USER_SHORT_RING,
                session.getMissedCallReason());
    }

    @SmallTest
    @Test
    @EnableFlags(Flags.FLAG_EXTRACT_TELECOM_CALL_SESSION_METRICS)
    public void testOnCallEnd_missedCallReason_nonMissedDisconnectCause() {
        Call mockCall = mock(Call.class);
        CallSessionMetrics sessionMetrics = new CallSessionMetrics();
        sessionMetrics.setTelemetryId(103);
        sessionMetrics.setDisconnectCause(new DisconnectCause(DisconnectCause.REJECTED));
        sessionMetrics.setMissedCallReason(
                Calls.USER_MISSED_CALL_SCREENING_SERVICE_SILENCED);

        doReturn(sessionMetrics).when(mockCall).getCallSessionMetrics();
        doReturn(0).when(mockCall).getSimultaneousType();
        doReturn(null).when(mockCall).getCallingPackageIdentity();
        doReturn(null).when(mockCall).getTargetPhoneAccount();
        doReturn(null).when(mockCall).getPhoneAccountFromHandle();

        mCallSessionStats.onCallEnd(mockCall);
        waitForHandlerAction(mCallSessionStats, 1000);

        assertEquals(1, mCallSessionStats.mPulledAtoms.callSession.length);
        PulledAtomsClass.CallSession session = mCallSessionStats.mPulledAtoms.callSession[0];
        assertEquals(
                CallSessionMetrics.MISSED_REASON_USER_CALL_SCREENING_SERVICE_SILENCED,
                session.getMissedCallReason());
    }

    @SmallTest
    @Test
    @EnableFlags(Flags.FLAG_EXTRACT_TELECOM_CALL_SESSION_METRICS)
    public void testOnCallEnd_missedCallReason_unspecifiedWhenNoMissedReasonBit() {
        Call mockCall = mock(Call.class);
        CallSessionMetrics sessionMetrics = new CallSessionMetrics();
        sessionMetrics.setTelemetryId(104);
        sessionMetrics.setDisconnectCause(new DisconnectCause(DisconnectCause.MISSED));
        sessionMetrics.setMissedCallReason(0);

        doReturn(sessionMetrics).when(mockCall).getCallSessionMetrics();
        doReturn(0).when(mockCall).getSimultaneousType();
        doReturn(null).when(mockCall).getCallingPackageIdentity();
        doReturn(null).when(mockCall).getTargetPhoneAccount();
        doReturn(null).when(mockCall).getPhoneAccountFromHandle();

        mCallSessionStats.onCallEnd(mockCall);
        waitForHandlerAction(mCallSessionStats, 1000);

        assertEquals(1, mCallSessionStats.mPulledAtoms.callSession.length);
        PulledAtomsClass.CallSession session = mCallSessionStats.mPulledAtoms.callSession[0];
        assertEquals(CallSessionMetrics.MISSED_REASON_UNSPECIFIED,
                session.getMissedCallReason());
    }

    @SmallTest
    @Test
    @EnableFlags(Flags.FLAG_EXTRACT_TELECOM_CALL_SESSION_METRICS)
    public void testOnPull_buildsStatsEventAndClears() {
        Call mockCall = mock(Call.class);
        CallSessionMetrics sessionMetrics = new CallSessionMetrics();
        sessionMetrics.setTelemetryId(202);
        sessionMetrics.setIsEmergency(false);
        sessionMetrics.setIsVideo(true);
        sessionMetrics.setDirection(1); // DIR_INCOMING
        sessionMetrics.setDisconnectCause(new DisconnectCause(DisconnectCause.REMOTE));

        doReturn(sessionMetrics).when(mockCall).getCallSessionMetrics();
        doReturn(0).when(mockCall).getSimultaneousType();
        doReturn(null).when(mockCall).getCallingPackageIdentity();
        doReturn(null).when(mockCall).getTargetPhoneAccount();
        doReturn(null).when(mockCall).getPhoneAccountFromHandle();

        mCallSessionStats.onCallEnd(mockCall);
        waitForHandlerAction(mCallSessionStats, 1000);

        List<StatsEvent> statsEvents = new ArrayList<>();
        mCallSessionStats.onPull(statsEvents);

        assertEquals(1, statsEvents.size());
        assertTrue(mCallSessionStats.getCallSessions().isEmpty());
    }

    @Test
    @EnableFlags(Flags.FLAG_EXTRACT_TELECOM_CALL_SESSION_METRICS)
    public void testOnCallEnd_midCallUpgrades() {
        Call mockCall = mock(Call.class);
        CallSessionMetrics sessionMetrics = new CallSessionMetrics();
        sessionMetrics.setTelemetryId(303);
        sessionMetrics.setIsEmergency(false);
        sessionMetrics.setIsVideo(false);
        sessionMetrics.setIsRtt(false);

        doReturn(sessionMetrics).when(mockCall).getCallSessionMetrics();
        doReturn(true).when(mockCall).hasVideoCall();
        doReturn(true).when(mockCall).wasEverRttCall();
        doReturn(true).when(mockCall).isEmergencyCall();
        doReturn(0).when(mockCall).getSimultaneousType();
        doReturn(null).when(mockCall).getCallingPackageIdentity();
        doReturn(null).when(mockCall).getTargetPhoneAccount();
        doReturn(null).when(mockCall).getPhoneAccountFromHandle();

        mCallSessionStats.onCallEnd(mockCall);
        waitForHandlerAction(mCallSessionStats, 1000);

        assertEquals(1, mCallSessionStats.mPulledAtoms.callSession.length);
        PulledAtomsClass.CallSession session = mCallSessionStats.mPulledAtoms.callSession[0];
        assertEquals(303, session.getMetricId());
        assertTrue(session.getIsEmergency());
        assertTrue(session.getIsVideo());
        assertTrue(session.getIsRtt());
    }
}
