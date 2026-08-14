/*
 * Copyright (C) 2016 The Android Open Source Project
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
 * limitations under the License
 */

package com.android.server.telecom.tests;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.HandlerThread;

import androidx.test.filters.SmallTest;

import com.android.dx.mockito.inline.extended.ExtendedMockito;
import com.android.server.telecom.Call;
import com.android.server.telecom.CallAudioManager;
import com.android.server.telecom.CallAudioModeStateMachine;
import com.android.server.telecom.CallAudioModeStateMachine.MessageArgs.Builder;
import com.android.server.telecom.CallAudioRouteAdapter;
import com.android.server.telecom.CallAudioRouteController;
import com.android.server.telecom.CrsAudioController;
import com.android.server.telecom.SystemStateHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;
import org.mockito.Mock;
import org.mockito.MockitoSession;
import org.mockito.quality.Strictness;

@RunWith(JUnit4.class)
public class CallAudioModeStateMachineTest extends TelecomTestCase {
    private static final int TEST_TIMEOUT = 1000;

    @Mock private SystemStateHelper mSystemStateHelper;
    @Mock private AudioManager mAudioManager;
    @Mock private CallAudioManager mCallAudioManager;
    @Mock private CallAudioRouteController mCallAudioRouteController;

    private HandlerThread mTestThread;
    private MockitoSession mMockitoSession;

    @Override
    @Before
    public void setUp() throws Exception {
        mTestThread = new HandlerThread("CallAudioModeStateMachineTest");
        mTestThread.start();
        super.setUp();
        mMockitoSession = ExtendedMockito.mockitoSession()
                .strictness(Strictness.LENIENT)
                .mockStatic(com.android.internal.telecom.flags.Flags.class)
                .startMocking();
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(false);

        when(mCallAudioManager.getCallAudioRouteAdapter())
                .thenReturn(mCallAudioRouteController);
        when(mAudioManager.isScoManagedByAudio()).thenReturn(true);
        when(mFeatureFlags.telecomResolveHiddenDependencies()).thenReturn(false);
    }

    @Override
    @After
    public void tearDown() throws Exception {
        mTestThread.quit();
        mTestThread.join();
        if (mMockitoSession != null) {
            mMockitoSession.finishMocking();
        }
        super.tearDown();
    }

    @SmallTest
    @Test
    public void testNoFocusWhenRingerSilenced() throws Throwable {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        when(mCallAudioManager.startRinging()).thenReturn(false);

        sm.sendMessage(CallAudioModeStateMachine.NEW_RINGING_CALL, new Builder()
                .setHasActiveOrDialingCalls(false)
                .setHasRingingCalls(true)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.RING_STATE_NAME, sm.getCurrentStateName());

        verify(mAudioManager, never()).requestAudioFocus(any(), any());
        verify(mAudioManager, never()).setMode(anyInt());

        verify(mCallAudioManager, never()).stopRinging();
        verify(mCallAudioManager).stopCallWaiting();
    }

    @SmallTest
    @Test
    public void testRingerSilencedDropsFocus() throws Throwable {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        when(mCallAudioManager.startRinging()).thenReturn(true);

        // Enter ringing state
        sm.sendMessage(CallAudioModeStateMachine.NEW_RINGING_CALL, new Builder()
                .setHasActiveOrDialingCalls(false)
                .setHasRingingCalls(true)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.RING_STATE_NAME, sm.getCurrentStateName());

        // Receive RINGER_SILENCED
        sm.sendMessage(CallAudioModeStateMachine.RINGER_SILENCED);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        // We should remain in RING_STATE_NAME but focus and mode are reset.
        assertEquals(CallAudioModeStateMachine.RING_STATE_NAME, sm.getCurrentStateName());
        verify(mCallAudioManager).setCallAudioRouteFocusState(
                CallAudioRouteController.NO_FOCUS);
    }

    @SmallTest
    @Test
    public void testSwitchToStreamingMode() {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        when(mCallAudioManager.startRinging()).thenReturn(false);

        sm.sendMessage(CallAudioModeStateMachine.START_CALL_STREAMING, new Builder()
                .setHasActiveOrDialingCalls(true)
                .setHasRingingCalls(false)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setHasActiveOrDialingCalls(true)
                .setForegroundCallIsVoip(true)
                .setIsStreaming(true)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.STREAMING_STATE_NAME, sm.getCurrentStateName());

        verify(mAudioManager, never()).requestAudioFocus(any(), any());
        verify(mAudioManager).setMode(eq(AudioManager.MODE_COMMUNICATION_REDIRECT));
    }

    @SmallTest
    @Test
    public void testExitStreamingMode() {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ENTER_STREAMING_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        when(mCallAudioManager.startRinging()).thenReturn(false);

        sm.sendMessage(CallAudioModeStateMachine.STOP_CALL_STREAMING, new Builder()
                .setHasActiveOrDialingCalls(false)
                .setHasRingingCalls(false)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(true)
                .setIsStreaming(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.UNFOCUSED_STATE_NAME, sm.getCurrentStateName());

        verify(mAudioManager, never()).requestAudioFocus(any(), any());
    }

    @SmallTest
    @Test
    public void testStreamingModePreservedOnNewActiveCall() {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ENTER_STREAMING_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.STREAMING_STATE_NAME, sm.getCurrentStateName());

        // Send NEW_ACTIVE_OR_DIALING_CALL while streaming is active
        sm.sendMessage(CallAudioModeStateMachine.NEW_ACTIVE_OR_DIALING_CALL, new Builder()
                .setHasActiveOrDialingCalls(true)
                .setHasRingingCalls(false)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(true)
                .setIsStreaming(true)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        // State machine must remain in STREAMING_STATE_NAME
        assertEquals(CallAudioModeStateMachine.STREAMING_STATE_NAME, sm.getCurrentStateName());
    }

    @SmallTest
    @Test
    public void testNoRingWhenDeviceIsAtEar() {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        sm.sendMessage(CallAudioModeStateMachine.NEW_HOLDING_CALL, new Builder()
                .setHasActiveOrDialingCalls(false)
                .setHasRingingCalls(false)
                .setHasHoldingCalls(true)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);
        assertEquals(CallAudioModeStateMachine.TONE_HOLD_STATE_NAME, sm.getCurrentStateName());
        when(mSystemStateHelper.isDeviceAtEar()).thenReturn(true);

        resetMocks();
        sm.sendMessage(CallAudioModeStateMachine.NEW_RINGING_CALL, new Builder()
                .setHasActiveOrDialingCalls(false)
                .setHasRingingCalls(true)
                .setHasHoldingCalls(true)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        verify(mAudioManager, never()).requestAudioFocus(any(), any());
        verify(mAudioManager, never()).setMode(anyInt());
        verify(mCallAudioManager, never()).startRinging();
        verify(mCallAudioManager).startCallWaiting(nullable(String.class));
    }

    @SmallTest
    @Test
    public void testRegainFocusWhenHfpIsConnectedSilenced() throws Throwable {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        when(mCallAudioManager.startRinging()).thenReturn(false);

        sm.sendMessage(CallAudioModeStateMachine.NEW_RINGING_CALL, new Builder()
                .setHasActiveOrDialingCalls(false)
                .setHasRingingCalls(true)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.RING_STATE_NAME, sm.getCurrentStateName());

        verify(mAudioManager, never()).requestAudioFocus(any(), any());
        verify(mAudioManager, never()).setMode(anyInt());

        verify(mCallAudioManager, never()).stopRinging();

        verify(mCallAudioManager).stopCallWaiting();

        when(mCallAudioManager.startRinging()).thenReturn(true);

        sm.sendMessage(CallAudioModeStateMachine.RINGER_MODE_CHANGE);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        verify(mCallAudioManager, times(2)).startRinging();
        verify(mAudioManager).requestAudioFocus(any(), any());
        verify(mAudioManager).setMode(AudioManager.MODE_RINGTONE);
        verify(mCallAudioManager).setCallAudioRouteFocusState(
                CallAudioRouteController.RINGING_FOCUS);
    }

    @SmallTest
    @Test
    public void testDoNotRingTwiceWhenHfpConnected() {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        when(mCallAudioManager.startRinging()).thenReturn(true);

        sm.sendMessage(CallAudioModeStateMachine.NEW_RINGING_CALL, new Builder()
                .setHasActiveOrDialingCalls(false)
                .setHasRingingCalls(true)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.RING_STATE_NAME, sm.getCurrentStateName());

        verify(mAudioManager).requestAudioFocus(any(), any());
        verify(mAudioManager).setMode(AudioManager.MODE_RINGTONE);
        verify(mCallAudioManager).setCallAudioRouteFocusState(
                CallAudioRouteController.RINGING_FOCUS);

        when(mCallAudioManager.isRingtonePlaying()).thenReturn(true);
        sm.sendMessage(CallAudioModeStateMachine.RINGER_MODE_CHANGE);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        // Make sure we don't try and start ringing again.
        verify(mCallAudioManager, times(1)).startRinging();
    }

    @SmallTest
    @Test
    public void testStartRingingAfterHfpConnectedIfNotAlreadyPlaying() {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        when(mCallAudioManager.startRinging()).thenReturn(true);

        sm.sendMessage(CallAudioModeStateMachine.NEW_RINGING_CALL, new Builder()
                .setHasActiveOrDialingCalls(false)
                .setHasRingingCalls(true)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.RING_STATE_NAME, sm.getCurrentStateName());

        verify(mAudioManager).requestAudioFocus(any(), any());
        verify(mAudioManager).setMode(AudioManager.MODE_RINGTONE);
        verify(mCallAudioManager).setCallAudioRouteFocusState(
                CallAudioRouteController.RINGING_FOCUS);

        when(mCallAudioManager.isRingtonePlaying()).thenReturn(false);
        sm.sendMessage(CallAudioModeStateMachine.RINGER_MODE_CHANGE);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        // Make sure we do try and start ringing again, since the ringtone wasn't already playing.
        verify(mCallAudioManager, times(2)).startRinging();
    }

    private void resetMocks() {
        clearInvocations(mCallAudioManager, mAudioManager);
    }

    private boolean areAudioFocusRequestsMatch(AudioFocusRequest r1, AudioFocusRequest r2) {
        if ((r1 == null) || (r2 == null)) {
            return false;
        }

        if (r1.getFocusGain() != r2.getFocusGain()) {
            return false;
        }

        return r1.getAudioAttributes().equals(r2.getAudioAttributes());
    }

    @Test
    public void testCrsFallbackToLocalRinging() throws Throwable {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        when(mCallAudioManager.startRinging()).thenReturn(true);

        sm.sendMessage(CallAudioModeStateMachine.NEW_RINGING_CALL, new Builder()
                .setHasRingingCalls(true)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.RING_STATE_NAME, sm.getCurrentStateName());
        verify(mAudioManager).requestAudioFocus(any(), any());
        verify(mCallAudioManager).setCallAudioRouteFocusState(
                CallAudioRouteController.RINGING_FOCUS);
        verify(mCallAudioManager, times(1)).startRinging();
        verify(mCallAudioManager, never()).stopRinging();

        sm.sendMessage(CallAudioModeStateMachine.CRS_FALLBACK_TO_LOCAL_RINGING, new Builder()
                .setHasRingingCalls(true)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.RING_STATE_NAME, sm.getCurrentStateName());
        verify(mCallAudioManager, times(1)).stopRinging();
        verify(mCallAudioManager, times(2)).startRinging();
    }

    @Test
    public void testCrsFallbackWithCrsInCallMode() {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        when(mCallAudioManager.startRinging()).thenReturn(true);
        when(mCallAudioManager.isCrsInCallMode()).thenReturn(true);
        when(mAudioManager.getMode()).thenReturn(AudioManager.MODE_NORMAL);
        CrsAudioController crsAudioController = mock(CrsAudioController.class);
        when(mCallAudioManager.getCrsAudioController()).thenReturn(crsAudioController);


        sm.sendMessage(CallAudioModeStateMachine.NEW_RINGING_CALL, new Builder()
                .setHasRingingCalls(true)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.RING_STATE_NAME, sm.getCurrentStateName());
        verify(mAudioManager).requestAudioFocus(any(), any());
        verify(mCallAudioManager).setCallAudioRouteFocusState(
                CallAudioRouteController.RINGING_FOCUS);
        verify(mCallAudioManager, times(1)).startRinging();

        sm.sendMessage(CallAudioModeStateMachine.CRS_FALLBACK_TO_LOCAL_RINGING, new Builder()
                .setHasRingingCalls(true)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.RING_STATE_NAME, sm.getCurrentStateName());
        verify(mCallAudioManager, times(1)).stopRinging();
        verify(mCallAudioManager, times(2)).startRinging();
    }

    @Test
    public void testRingingToActiveTransition() throws Throwable {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        when(mCallAudioManager.startRinging()).thenReturn(true);

        sm.sendMessage(CallAudioModeStateMachine.NEW_RINGING_CALL, new Builder()
                .setHasRingingCalls(true)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.RING_STATE_NAME, sm.getCurrentStateName());

        sm.sendMessage(CallAudioModeStateMachine.NEW_ACTIVE_OR_DIALING_CALL, new Builder()
                .setHasActiveOrDialingCalls(true)
                .setHasRingingCalls(false) // Ringing call was answered
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.CALL_STATE_NAME, sm.getCurrentStateName());
        verify(mCallAudioManager).stopRinging();
        verify(mAudioManager).setMode(AudioManager.MODE_IN_CALL);
    }

    @SmallTest
    @Test
    public void testTransitionToLocalVoicemailFromOtherState() {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        // Transition to OtherFocusState (TONE_HOLD)
        sm.sendMessage(CallAudioModeStateMachine.ENTER_TONE_OR_HOLD_FOCUS_FOR_TESTING, new Builder()
                .setHasHoldingCalls(true)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);
        assertEquals(CallAudioModeStateMachine.TONE_HOLD_STATE_NAME, sm.getCurrentStateName());

        resetMocks();

        // Send NEW_LOCAL_VOICEMAIL_CALL
        sm.sendMessage(CallAudioModeStateMachine.NEW_LOCAL_VOICEMAIL_CALL, new Builder()
                .setHasLocalVoicemailCalls(true)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        // Verify transition to LocalVoicemailFocusState
        assertEquals(CallAudioModeStateMachine.LOCAL_VOICEMAIL_STATE_NAME,
                sm.getCurrentStateName());
    }

    @SmallTest
    @Test
    public void testAudioFocusSkippedWhenRfEnabled() throws Throwable {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        when(mCallAudioRouteController.isCallAudioRouteRf()).thenReturn(true);

        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.INITIALIZE, new Builder()
                .setHasActiveOrDialingCalls(false)
                .setHasRingingCalls(false)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        sm.sendMessage(CallAudioModeStateMachine.NEW_ACTIVE_OR_DIALING_CALL, new Builder()
                .setHasActiveOrDialingCalls(true)
                .setHasRingingCalls(false)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        verify(mAudioManager, never()).requestAudioFocus(any(AudioFocusRequest.class));
        verify(mCallAudioManager).setAudioMode(AudioManager.MODE_IN_CALL);
    }

    @SmallTest
    @Test
    public void testAudioFocusAbandonedSkippedWhenRfEnabled() throws Throwable {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        when(mCallAudioRouteController.isCallAudioRouteRf()).thenReturn(true);

        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.INITIALIZE, new Builder()
                .setHasActiveOrDialingCalls(false)
                .setHasRingingCalls(false)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        // Transition to SimCallFocusState (which normally requests focus, but we skip it)
        sm.sendMessage(CallAudioModeStateMachine.NEW_ACTIVE_OR_DIALING_CALL, new Builder()
                .setHasActiveOrDialingCalls(true)
                .setHasRingingCalls(false)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        // Transition to UnfocusedState
        sm.sendMessage(CallAudioModeStateMachine.NO_MORE_ACTIVE_OR_DIALING_CALLS, new Builder()
                .setHasActiveOrDialingCalls(false)
                .setHasRingingCalls(false)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        // Signal audio operations complete
        sm.sendMessage(CallAudioModeStateMachine.AUDIO_OPERATIONS_COMPLETE, new Builder()
                .setHasActiveOrDialingCalls(false)
                .setHasRingingCalls(false)
                .setHasHoldingCalls(false)
                .setIsTonePlaying(false)
                .setForegroundCallIsVoip(false)
                .setSession(null)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        verify(mAudioManager, never()).abandonAudioFocusRequest(any(AudioFocusRequest.class));
    }

    @SmallTest
    @Test
    public void testExternalTetheredCallDoesNotSetModeInCall() {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        Call mockCall = mock(Call.class);
        when(mockCall.isExternalTetheredCall()).thenReturn(true);
        when(mCallAudioManager.getForegroundCall()).thenReturn(mockCall);

        sm.sendMessage(CallAudioModeStateMachine.NEW_ACTIVE_OR_DIALING_CALL, new Builder()
                .setHasActiveOrDialingCalls(true)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.CALL_STATE_NAME, sm.getCurrentStateName());
        verify(mAudioManager).requestAudioFocus(any(AudioFocusRequest.class), eq(null));
        verify(mAudioManager).setMode(eq(AudioManager.MODE_NORMAL));
    }

    @SmallTest
    @Test
    public void testExternalTetheredCallTransitionsToLocalSetsMode() {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        Call mockCall = mock(Call.class);
        when(mockCall.isTetheredCall()).thenReturn(true);
        when(mockCall.isExternalCall()).thenReturn(true);
        when(mockCall.isExternalTetheredCall()).thenReturn(true);
        when(mCallAudioManager.getForegroundCall()).thenReturn(mockCall);

        sm.sendMessage(CallAudioModeStateMachine.NEW_ACTIVE_OR_DIALING_CALL, new Builder()
                .setHasActiveOrDialingCalls(true)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.CALL_STATE_NAME, sm.getCurrentStateName());
        verify(mAudioManager).setMode(eq(AudioManager.MODE_NORMAL));

        when(mockCall.isExternalCall()).thenReturn(false);
        sm.sendMessage(CallAudioModeStateMachine.REFRESH_AUDIO_MODE);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        verify(mAudioManager).setMode(eq(AudioManager.MODE_IN_CALL));
    }

    @SmallTest
    @Test
    public void testLocalCallTransitionsToExternalTetheredResetsModeNormal() {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        Call mockCall = mock(Call.class);
        when(mockCall.isTetheredCall()).thenReturn(true);
        when(mockCall.isExternalCall()).thenReturn(false);
        when(mockCall.isExternalTetheredCall()).thenReturn(false);
        when(mCallAudioManager.getForegroundCall()).thenReturn(mockCall);

        sm.sendMessage(CallAudioModeStateMachine.NEW_ACTIVE_OR_DIALING_CALL, new Builder()
                .setHasActiveOrDialingCalls(true)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.CALL_STATE_NAME, sm.getCurrentStateName());
        verify(mAudioManager).setMode(eq(AudioManager.MODE_IN_CALL));

        when(mockCall.isExternalCall()).thenReturn(true);
        sm.sendMessage(CallAudioModeStateMachine.REFRESH_AUDIO_MODE);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        verify(mAudioManager).setMode(eq(AudioManager.MODE_NORMAL));
    }

    @SmallTest
    @Test
    public void testExternalTetheredVoipCallTransitionsToLocalSetsMode() {
        CallAudioModeStateMachine sm = new CallAudioModeStateMachine(mSystemStateHelper,
                mAudioManager, mTestThread.getLooper(), mFeatureFlags);
        sm.setCallAudioManager(mCallAudioManager);
        sm.sendMessage(CallAudioModeStateMachine.ABANDON_FOCUS_FOR_TESTING);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        resetMocks();
        Call mockCall = mock(Call.class);
        when(mockCall.isTetheredCall()).thenReturn(true);
        when(mockCall.isExternalCall()).thenReturn(true);
        when(mockCall.isExternalTetheredCall()).thenReturn(true);
        when(mockCall.getIsVoipAudioMode()).thenReturn(true);
        when(mCallAudioManager.getForegroundCall()).thenReturn(mockCall);

        sm.sendMessage(CallAudioModeStateMachine.NEW_ACTIVE_OR_DIALING_CALL, new Builder()
                .setHasActiveOrDialingCalls(true)
                .setForegroundCallIsVoip(true)
                .build());
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        assertEquals(CallAudioModeStateMachine.COMMS_STATE_NAME, sm.getCurrentStateName());
        verify(mAudioManager).setMode(eq(AudioManager.MODE_NORMAL));

        when(mockCall.isExternalCall()).thenReturn(false);
        sm.sendMessage(CallAudioModeStateMachine.REFRESH_AUDIO_MODE);
        waitForHandlerAction(sm.getHandler(), TEST_TIMEOUT);

        verify(mAudioManager).setMode(eq(AudioManager.MODE_IN_COMMUNICATION));
    }
}
