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
 * limitations under the License
 */

package com.android.server.telecom.tests;

import static com.android.server.telecom.CallAudioRouteAdapter.ACTIVE_FOCUS;
import static com.android.server.telecom.CallAudioRouteAdapter.BT_DEVICE_ADDED;
import static com.android.server.telecom.CallAudioRouteAdapter.ON_CALL_ADDED;
import static com.android.server.telecom.CallAudioRouteAdapter.ON_CALL_REMOVED;
import static com.android.server.telecom.CallAudioRouteAdapter.SWITCH_FOCUS;
import static com.android.server.telecom.CallAudioRouteAdapter.UPDATE_SYSTEM_AUDIO_ROUTE;
import static com.android.server.telecom.CallAudioRouteAdapter.USER_SWITCH_BASELINE_ROUTE;
import static com.android.server.telecom.CallAudioRouteAdapter.USER_SWITCH_BLUETOOTH;
import static com.android.server.telecom.CallAudioRouteAdapter.USER_SWITCH_SPEAKER;
import static com.android.server.telecom.CallAudioRouteAdapter.VIDEO_STATE_CHANGED;
import static com.android.server.telecom.CallAudioRouteController.INCLUDE_BLUETOOTH_IN_BASELINE;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.media.AudioDeviceAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioModeSession;
import android.os.Parcel;
import android.os.UserHandle;
import android.telecom.CallAudioState;
import android.telecom.VideoProfile;

import androidx.test.filters.SmallTest;

import com.android.dx.mockito.inline.extended.ExtendedMockito;
import com.android.server.telecom.AnomalyReporterAdapter;
import com.android.server.telecom.AsyncRingtonePlayer;
import com.android.server.telecom.AudioRoute;
import com.android.server.telecom.Call;
import com.android.server.telecom.CallAudioManager;
import com.android.server.telecom.CallAudioRouteController;
import com.android.server.telecom.CallsManager;
import com.android.server.telecom.StatusBarNotifier;
import com.android.server.telecom.TelecomSystem;
import com.android.server.telecom.WiredHeadsetManager;
import com.android.server.telecom.bluetooth.BluetoothDeviceManager;
import com.android.server.telecom.bluetooth.BluetoothRouteManager;
import com.android.server.telecom.metrics.ApiStats;
import com.android.server.telecom.metrics.AudioRouteStats;
import com.android.server.telecom.metrics.CallEndpointStats;
import com.android.server.telecom.metrics.CallSequencingStats;
import com.android.server.telecom.metrics.CallStats;
import com.android.server.telecom.metrics.ErrorStats;
import com.android.server.telecom.metrics.EventStats;
import com.android.server.telecom.metrics.TelecomMetricsController;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoSession;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@RunWith(JUnit4.class)
public class CallAudioRouteControllerRfTest extends TelecomTestCase {
    private static final long TEST_TIMEOUT = 5000;
    private static final String BT_ADDRESS_1 = "00:00:00:00:00:01";
    private static final BluetoothDevice BLUETOOTH_DEVICE_1 =
            makeBluetoothDevice(BT_ADDRESS_1);

    @Mock private AudioModeSession mAudioModeSession;
    @Mock private Call mCall;
    @Mock private Call mCall2;
    @Mock private AudioDeviceInfo mSpeakerDeviceInfo;
    @Mock private AudioDeviceInfo mEarpieceDeviceInfo;
    @Mock private WiredHeadsetManager mWiredHeadsetManager;
    @Mock private AudioManager mAudioManager;
    @Mock private CallsManager mCallsManager;
    @Mock private CallAudioManager mCallAudioManager;
    @Mock private BluetoothRouteManager mBluetoothRouteManager;
    @Mock private BluetoothDeviceManager mBluetoothDeviceManager;
    @Mock private BluetoothAdapter mBluetoothAdapter;
    @Mock private StatusBarNotifier mockStatusBarNotifier;
    @Mock private TelecomMetricsController mMockitoTelecomMetricsController;
    @Mock private ApiStats mApiStats;
    @Mock private AudioRouteStats mAudioRouteStats;
    @Mock private CallStats mCallStats;
    @Mock private ErrorStats mErrorStats;
    @Mock private EventStats mEventStats;
    @Mock private CallSequencingStats mCallSequencingStats;
    @Mock private CallEndpointStats mCallEndpointStats;
    @Mock private AsyncRingtonePlayer mRingtonePlayer;
    @Mock private AnomalyReporterAdapter mAnomalyReporterAdapter;
    @Mock private TelecomSystem.SyncRoot mLock;
    @Mock private Context mUserContext;
    @Mock private AudioManager mUserAudioManager;

    private CallAudioRouteController mController;
    private boolean mOverrideSessionPerCall = false;
    private boolean mSessionPerCallValue = false;
    private MockitoSession mMockitoSession;
    private UserHandle mCurrentUser = UserHandle.SYSTEM;

    private AudioRoute.Factory mAudioRouteFactory =
            new AudioRoute.Factory() {
                @Override
                public AudioRoute create(
                        @AudioRoute.AudioRouteType int type,
                        String bluetoothAddress,
                        AudioManager audioManager,
                        boolean isScoManagedByAudio) {
                    return new AudioRoute(type, bluetoothAddress, null, isScoManagedByAudio);
                }
            };

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();
        mMockitoSession =
                ExtendedMockito.mockitoSession()
                        .strictness(Strictness.LENIENT)
                        .mockStatic(com.android.internal.telecom.flags.Flags.class)
                        .mockStatic(android.telecom.flags.Flags.class)
                        .startMocking();

        when(mAudioManager.createAudioModeSession(any(), any(), any()))
                .thenReturn(mAudioModeSession);
        when(mMockitoTelecomMetricsController.getApiStats()).thenReturn(mApiStats);
        when(mMockitoTelecomMetricsController.getAudioRouteStats()).thenReturn(mAudioRouteStats);
        when(mMockitoTelecomMetricsController.getCallStats()).thenReturn(mCallStats);
        when(mMockitoTelecomMetricsController.getErrorStats()).thenReturn(mErrorStats);
        when(mMockitoTelecomMetricsController.getEventStats()).thenReturn(mEventStats);
        when(mMockitoTelecomMetricsController.getCallSequencingStats()).thenReturn(
                mCallSequencingStats);
        when(mMockitoTelecomMetricsController.getCallEndpointStats()).thenReturn(
                mCallEndpointStats);
        when(mAudioManager.isScoManagedByAudio()).thenReturn(true);
        when(mCallsManager.getForegroundCall()).thenReturn(mCall);
        when(mCall.getSupportedAudioRoutes()).thenReturn(CallAudioState.ROUTE_ALL);
        when(mCallsManager.getLock()).thenReturn(mLock);
        when(mCallsManager.getCurrentUserHandle()).thenReturn(mCurrentUser);
        when(mContext.createContextAsUser(mCurrentUser, 0)).thenReturn(mUserContext);
        when(mUserContext.getSystemService(AudioManager.class)).thenReturn(mUserAudioManager);
        when(mBluetoothDeviceManager.getBluetoothAdapter()).thenReturn(mBluetoothAdapter);
        when(mBluetoothRouteManager.getDeviceManager()).thenReturn(mBluetoothDeviceManager);
        when(mSpeakerDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
        when(mSpeakerDeviceInfo.isSink()).thenReturn(true);
        when(mSpeakerDeviceInfo.getAddress()).thenReturn("");
        when(mEarpieceDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE);
        when(mEarpieceDeviceInfo.isSink()).thenReturn(true);
        when(mEarpieceDeviceInfo.getAddress()).thenReturn("");
        when(mAudioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS))
                .thenReturn(new AudioDeviceInfo[] {mEarpieceDeviceInfo, mSpeakerDeviceInfo});

        mController =
                new CallAudioRouteController(
                                mContext,
                                mCallsManager,
                                mAudioRouteFactory,
                                mWiredHeadsetManager,
                                mBluetoothRouteManager,
                                mockStatusBarNotifier,
                                mFeatureFlags,
                                mMockitoTelecomMetricsController,
                                mRingtonePlayer,
                                mAnomalyReporterAdapter) {
                    @Override
                    public boolean isSessionPerCall() {
                        if (mOverrideSessionPerCall) {
                            return mSessionPerCallValue;
                        }
                        return super.isSessionPerCall();
                    }
                };
        mController.setAudioManager(mAudioManager);
        mController.setCallAudioManager(mCallAudioManager);
        when(mCallAudioManager.getForegroundCall()).thenReturn(mCall);
        when(mCallAudioManager.getPossiblyHeldForegroundCall()).thenReturn(mCall);
    }

    @Override
    @After
    public void tearDown() throws Exception {
        if (mMockitoSession != null) {
            mMockitoSession.finishMocking();
        }
        super.tearDown();
    }

    @SmallTest
    @Test
    public void testAudioModeSessionCreatedOnCallAdded_FlagEnabled() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);

        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioManager).createAudioModeSession(any(), any(), any());
        assertNotNull(mController.getAudioModeSession());
    }

    @SmallTest
    @Test
    public void testAudioModeSessionNotCreatedOnCallAdded_FlagDisabled() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(false);

        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioManager, never()).createAudioModeSession(any(), any(), any());
        assertNull(mController.getAudioModeSession());
    }

    @SmallTest
    @Test
    public void testAudioModeSessionCreatedWithInitialMode_SessionPerCall() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        mOverrideSessionPerCall = true;
        mSessionPerCallValue = true;

        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, AudioManager.MODE_RINGTONE, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        ArgumentCaptor<AudioModeSession.Request> requestCaptor =
                ArgumentCaptor.forClass(AudioModeSession.Request.class);
        verify(mAudioManager).createAudioModeSession(requestCaptor.capture(), any(), any());
        assertEquals(AudioManager.MODE_RINGTONE, requestCaptor.getValue().getInitialMode());
        assertEquals(
                List.of(AudioManager.MODE_NORMAL, AudioManager.MODE_CALL_SCREENING),
                requestCaptor.getValue().getNoFocusModes());
    }

    @SmallTest
    @Test
    public void testAudioModeSessionCreatedWithNoFocusModes_GlobalSession() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        mOverrideSessionPerCall = true;
        mSessionPerCallValue = false;

        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, AudioManager.MODE_RINGTONE, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        ArgumentCaptor<AudioModeSession.Request> requestCaptor =
                ArgumentCaptor.forClass(AudioModeSession.Request.class);
        verify(mAudioManager).createAudioModeSession(requestCaptor.capture(), any(), any());
        assertEquals(
                List.of(AudioManager.MODE_NORMAL, AudioManager.MODE_CALL_SCREENING),
                requestCaptor.getValue().getNoFocusModes());
    }

    @SmallTest
    @Test
    public void testSetRequestedRouteOnUserSwitchSpeaker() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        when(mAudioManager.getAvailableCommunicationDevices())
                .thenReturn(List.of(mSpeakerDeviceInfo));

        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        ArgumentCaptor<AudioModeSession.AudioRoute> routeCaptor =
                ArgumentCaptor.forClass(AudioModeSession.AudioRoute.class);
        verify(mAudioModeSession, atLeastOnce()).setRequestedRoute(routeCaptor.capture());

        AudioModeSession.AudioRoute capturedRoute = routeCaptor.getValue();
        assertNotNull(capturedRoute);
        assertEquals(
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, capturedRoute.getPrimaryDevice().getType());
    }

    @SmallTest
    @Test
    public void testUserSwitchBaselineRouteResetsRequestedRouteToNull() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        mController.sendMessageWithSessionInfo(
                USER_SWITCH_BASELINE_ROUTE, INCLUDE_BLUETOOTH_IN_BASELINE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioModeSession).setRequestedRoute(null);
    }

    @SmallTest
    @Test
    public void testOnRoutingResult_BaselineRouteSuccess() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        mController.sendMessageWithSessionInfo(
                USER_SWITCH_BASELINE_ROUTE, INCLUDE_BLUETOOTH_IN_BASELINE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioModeSession).setRequestedRoute(null);

        AudioModeSession.AudioRoute earpieceRoute =
                new AudioModeSession.AudioRoute.Builder(
                        new AudioDeviceAttributes(mEarpieceDeviceInfo)).build();
        mController.getAudioModeSessionCallback().onRoutingResult(
                1, earpieceRoute, AudioModeSession.ROUTING_RESULT_SUCCESSFUL);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        assertEquals(AudioRoute.TYPE_EARPIECE, mController.getCurrentRoute().getType());
    }

    @SmallTest
    @Test
    public void testVideoStateChangedUpdatesAudioModeSession() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        mController.sendMessageWithSessionInfo(
                VIDEO_STATE_CHANGED, VideoProfile.STATE_BIDIRECTIONAL, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioModeSession).setDisplayActiveUseCase(true);

        mController.sendMessageWithSessionInfo(
                VIDEO_STATE_CHANGED, VideoProfile.STATE_AUDIO_ONLY, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioModeSession).setDisplayActiveUseCase(false);
    }

    @SmallTest
    @Test
    public void testSetDisplayActiveUseCaseCalledOnlyWhenVideoStateChanged() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Initial session creation seeds displayActiveUseCase to false (since mCall videoState
        // defaults to 0). Sending VIDEO_STATE_CHANGED with STATE_AUDIO_ONLY should not trigger
        // another setDisplayActiveUseCase call.
        mController.sendMessageWithSessionInfo(
                VIDEO_STATE_CHANGED, VideoProfile.STATE_AUDIO_ONLY, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioModeSession, never()).setDisplayActiveUseCase(anyBoolean());

        // Change video state to BIDIRECTIONAL -> setDisplayActiveUseCase(true) called once.
        mController.sendMessageWithSessionInfo(
                VIDEO_STATE_CHANGED, VideoProfile.STATE_BIDIRECTIONAL, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioModeSession, times(1)).setDisplayActiveUseCase(true);

        // Sending BIDIRECTIONAL again should NOT call setDisplayActiveUseCase again.
        mController.sendMessageWithSessionInfo(
                VIDEO_STATE_CHANGED, VideoProfile.STATE_BIDIRECTIONAL, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioModeSession, times(1)).setDisplayActiveUseCase(true);
    }

    @SmallTest
    @Test
    public void testAvailableRoutesChangedUpdatesController() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        ArgumentCaptor<AudioModeSession.Callback> callbackCaptor =
                ArgumentCaptor.forClass(AudioModeSession.Callback.class);
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioManager).createAudioModeSession(any(), any(), callbackCaptor.capture());
        AudioModeSession.Callback callback = callbackCaptor.getValue();

        // Simulate available routes changed from AudioModeSession
        AudioDeviceAttributes speakerAttr =
                new AudioDeviceAttributes(
                        AudioDeviceAttributes.ROLE_OUTPUT,
                        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
                        "");
        AudioModeSession.AudioRoute speakerRoute =
                new AudioModeSession.AudioRoute.Builder(speakerAttr).build();

        callback.onAvailableRoutesChanged(List.of(speakerRoute));
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        Set<AudioRoute> availableRoutes = mController.getAvailableRoutes();
        boolean hasSpeaker = false;
        for (AudioRoute route : availableRoutes) {
            if (route.getType() == AudioRoute.TYPE_SPEAKER) {
                hasSpeaker = true;
                break;
            }
        }
        assertTrue("Speaker should be in available routes", hasSpeaker);
    }

    @SmallTest
    @Test
    public void testAvailableRoutesChangedTriggersRefreshHeadsetStatus() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        ArgumentCaptor<AudioModeSession.Callback> callbackCaptor =
                ArgumentCaptor.forClass(AudioModeSession.Callback.class);
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioManager).createAudioModeSession(any(), any(), callbackCaptor.capture());
        AudioModeSession.Callback callback = callbackCaptor.getValue();

        // Simulate available routes changed from AudioModeSession
        AudioDeviceAttributes speakerAttr =
                new AudioDeviceAttributes(
                        AudioDeviceAttributes.ROLE_OUTPUT,
                        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
                        "");
        AudioModeSession.AudioRoute speakerRoute =
                new AudioModeSession.AudioRoute.Builder(speakerAttr).build();

        callback.onAvailableRoutesChanged(List.of(speakerRoute));
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify that refreshHeadsetStatus was called exactly once
        verify(mWiredHeadsetManager).refreshHeadsetStatus();
    }

    @SmallTest
    @Test
    public void testSetAudioModeUpdatesAudioModeSession() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        mController.setAudioMode(null, AudioManager.MODE_IN_COMMUNICATION);

        verify(mAudioModeSession).setMode(AudioManager.MODE_IN_COMMUNICATION);
    }

    @Test
    @SmallTest
    public void testHandleAvailableRoutesChangedIncludesAllBluetoothRoutes() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        mController.initialize();
        mController.setActive(true);

        // Add a Bluetooth device
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        AudioRoute btRoute = mController.getBluetoothRoute(AudioRoute.TYPE_BLUETOOTH_SCO,
                BT_ADDRESS_1);
        assertNotNull(btRoute);

        // Prepare an empty list of audio mode routes (simulating a callback that misses BT)
        List<AudioModeSession.AudioRoute> audioModeRoutes = new ArrayList<>();

        // Add earpiece to the audio mode routes to ensure it's processed
        AudioDeviceAttributes earpieceAttr = new AudioDeviceAttributes(
                AudioDeviceAttributes.ROLE_OUTPUT, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, "");
        audioModeRoutes.add(new AudioModeSession.AudioRoute.Builder(earpieceAttr).build());

        // Call handleAvailableRoutesChanged via the callback
        mController.getAudioModeSessionCallback().onAvailableRoutesChanged(audioModeRoutes);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify that the Bluetooth route is still in the available routes
        assertTrue(mController.getAvailableRoutes().contains(btRoute));
    }

    @Test
    @SmallTest
    public void testRouteToUntrackedBluetoothDevice() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        ArgumentCaptor<AudioModeSession.Callback> callbackCaptor =
                ArgumentCaptor.forClass(AudioModeSession.Callback.class);
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioManager).createAudioModeSession(any(), any(), callbackCaptor.capture());
        AudioModeSession.Callback callback = callbackCaptor.getValue();

        // Add BT device 1
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        AudioRoute btRoute = mController.getBluetoothRoute(AudioRoute.TYPE_BLUETOOTH_SCO,
                BT_ADDRESS_1);
        assertNotNull(btRoute);

        // Simulate available routes changed from AudioModeSession with an empty list
        // This should make BLUETOOTH_DEVICE_1 "untracked"
        callback.onAvailableRoutesChanged(new ArrayList<>());
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Switch to the untracked Bluetooth route
        mController.sendMessageWithSessionInfo(USER_SWITCH_BLUETOOTH, 0,
                BT_ADDRESS_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify connectAudio is called
        verify(mBluetoothDeviceManager).connectAudio(eq(BLUETOOTH_DEVICE_1),
                eq(AudioRoute.TYPE_BLUETOOTH_SCO), any(Boolean.class));
        // Verify setRequestedRoute is NOT called for this device
        verify(mAudioModeSession, never()).setRequestedRoute(any());
    }

    @SmallTest
    @Test
    public void testAudioModeSessionCreatedPerCallOnCallAdded() {
        mOverrideSessionPerCall = true;
        mSessionPerCallValue = true;
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.sessionPerCall())
                .thenReturn(true);
        // Mock AudioManager to return different sessions for different calls
        AudioModeSession session2 = mock(AudioModeSession.class);
        when(mAudioManager.createAudioModeSession(any(), any(), any()))
                .thenReturn(mAudioModeSession) // First call gets mAudioModeSession
                .thenReturn(session2);          // Second call gets session2

        mController.initialize();

        // Add Call 1
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        verify(mAudioManager).createAudioModeSession(any(), any(), any());

        // Add Call 2
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall2);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Verify createAudioModeSession called twice in total
        verify(mAudioManager, times(2)).createAudioModeSession(any(), any(), any());
    }

    @SmallTest
    @Test
    public void testAudioModeSessionReleasedOnCallRemoved() {
        mOverrideSessionPerCall = true;
        mSessionPerCallValue = true;
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.sessionPerCall())
                .thenReturn(true);
        AudioModeSession session2 = mock(AudioModeSession.class);
        when(mAudioManager.createAudioModeSession(any(), any(), any()))
                .thenReturn(mAudioModeSession)
                .thenReturn(session2);

        mController.initialize();

        // Add both calls
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall2);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Remove Call 1
        mController.sendMessageWithSessionInfo(ON_CALL_REMOVED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        verify(mAudioModeSession).close();
        verify(session2, never()).close();

        // Remove Call 2
        mController.sendMessageWithSessionInfo(ON_CALL_REMOVED, 0, mCall2);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        verify(session2).close();
    }

    @SmallTest
    @Test
    public void testForegroundCallChangedPausesResumesSessions() {
        mOverrideSessionPerCall = true;
        mSessionPerCallValue = true;
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.sessionPerCall())
                .thenReturn(true);
        AudioModeSession session2 = mock(AudioModeSession.class);
        when(mAudioManager.createAudioModeSession(any(), any(), any()))
                .thenReturn(mAudioModeSession)
                .thenReturn(session2);

        mController.initialize();

        // Add both calls. mCall is foreground initially (set in setUp)
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall2);
        // Trigger UPDATE_SYSTEM_AUDIO_ROUTE to set initial foreground call
        mController.sendMessageWithSessionInfo(UPDATE_SYSTEM_AUDIO_ROUTE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Switch foreground to Call 2
        when(mCallsManager.getForegroundCall()).thenReturn(mCall2);
        when(mCallAudioManager.getForegroundCall()).thenReturn(mCall2);
        when(mCallAudioManager.getPossiblyHeldForegroundCall()).thenReturn(mCall2);
        mController.sendMessageWithSessionInfo(UPDATE_SYSTEM_AUDIO_ROUTE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify Call 1's session is paused, and Call 2's session is resumed
        verify(mAudioModeSession).setClientPaused(true);
        verify(session2).setClientPaused(false);
    }

    @SmallTest
    @Test
    public void testForegroundCallChanged_oldCallDisconnected_doesNotPauseOldSession() {
        mOverrideSessionPerCall = true;
        mSessionPerCallValue = true;
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.sessionPerCall())
                .thenReturn(true);
        AudioModeSession session2 = mock(AudioModeSession.class);
        when(mAudioManager.createAudioModeSession(any(), any(), any()))
                .thenReturn(mAudioModeSession)
                .thenReturn(session2);

        mController.initialize();

        // Add both calls. mCall is foreground initially
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall2);
        mController.sendMessageWithSessionInfo(UPDATE_SYSTEM_AUDIO_ROUTE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Mark Call 1 as disconnected and switch foreground to Call 2
        when(mCall.isDisconnected()).thenReturn(true);
        when(mCallsManager.getForegroundCall()).thenReturn(mCall2);
        when(mCallAudioManager.getForegroundCall()).thenReturn(mCall2);
        when(mCallAudioManager.getPossiblyHeldForegroundCall()).thenReturn(mCall2);
        mController.sendMessageWithSessionInfo(UPDATE_SYSTEM_AUDIO_ROUTE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify disconnected Call 1's session is not paused, and Call 2's session is resumed
        verify(mAudioModeSession, never()).setClientPaused(true);
        verify(session2).setClientPaused(false);
    }

    @SmallTest
    @Test
    public void testDeferCloseAudioModeSessionWhenToneIsPlaying() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);

        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(CallAudioRouteController.ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        when(mCallAudioManager.isDisconnectedTonePlaying(eq(mCall))).thenReturn(true);
        when(mCallAudioManager.isDisconnectedTonePlaying()).thenReturn(true);
        when(mCallsManager.hasAnyCalls()).thenReturn(false);

        // Call removed while disconnect tone is playing
        mController.sendMessageWithSessionInfo(CallAudioRouteController.ON_CALL_REMOVED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify session is NOT closed while tone is playing
        verify(mAudioModeSession, never()).close();

        // Disconnect tone finishes playing
        when(mCallAudioManager.isDisconnectedTonePlaying(eq(mCall))).thenReturn(false);
        when(mCallAudioManager.isDisconnectedTonePlaying()).thenReturn(false);
        mController.sendMessageWithSessionInfo(
                CallAudioRouteController.DISCONNECT_TONE_STOPPED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify session is closed after tone finishes playing
        verify(mAudioModeSession).close();
    }

    @SmallTest
    @Test
    public void
            testSessionPerCall_callRemovedWhileAnotherCallPlayingDisconnectTone_closesSession() {
        mOverrideSessionPerCall = true;
        mSessionPerCallValue = true;
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.sessionPerCall())
                .thenReturn(true);

        mController.initialize();
        mController.setActive(true);

        Call call1 = mCall;
        Call call2 = mock(Call.class);
        AudioModeSession session1 = mAudioModeSession;
        AudioModeSession session2 = mock(AudioModeSession.class);

        when(mAudioManager.createAudioModeSession(any(), any(), any()))
                .thenReturn(session1, session2);

        mController.sendMessageWithSessionInfo(CallAudioRouteController.ON_CALL_ADDED, 0, call1);
        mController.sendMessageWithSessionInfo(CallAudioRouteController.ON_CALL_ADDED, 0, call2);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Disconnect tone is playing for call1, but NOT for call2
        when(mCallAudioManager.isDisconnectedTonePlaying(eq(call1))).thenReturn(true);
        when(mCallAudioManager.isDisconnectedTonePlaying(eq(call2))).thenReturn(false);

        // call2 is removed while call1 is playing disconnect tone
        mController.sendMessageWithSessionInfo(CallAudioRouteController.ON_CALL_REMOVED, 0, call2);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify call2's session IS closed immediately, while call1's session is NOT closed
        verify(session2).close();
        verify(session1, never()).close();

        // call1's disconnect tone finishes playing
        when(mCallAudioManager.isDisconnectedTonePlaying(eq(call1))).thenReturn(false);
        mController.sendMessageWithSessionInfo(
                CallAudioRouteController.DISCONNECT_TONE_STOPPED, 0, call1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify call1's session is now closed
        verify(session1).close();
    }

    @SmallTest
    @Test
    public void testAudioModeSessionCreatedPerCallSetsClientAttribution() {
        mOverrideSessionPerCall = true;
        mSessionPerCallValue = true;
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.sessionPerCall())
                .thenReturn(true);

        Call.CallingPackageIdentity identity = new Call.CallingPackageIdentity();
        identity.mCallingPackageUid = 12345;
        when(mCall.getCallingPackageIdentity()).thenReturn(identity);

        mController.initialize();

        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        ArgumentCaptor<AudioModeSession.Request> requestCaptor =
                ArgumentCaptor.forClass(AudioModeSession.Request.class);
        verify(mAudioManager).createAudioModeSession(requestCaptor.capture(), any(), any());

        AudioModeSession.Request request = requestCaptor.getValue();
        assertNotNull(request.getClientAttribution());
        assertEquals(12345, request.getClientAttribution().getUid());
    }

    @SmallTest
    @Test
    public void testSetAudioRouteResult_UpdatesRingtonePlayerBtActiveState() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);

        mController.initialize();

        AudioRoute btScoRoute =
                new AudioRoute(AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1, null, true);
        AudioRoute earpieceRoute =
                new AudioRoute(AudioRoute.TYPE_EARPIECE, null, null, true);

        // When routing to Bluetooth SCO, RingtonePlayer should be notified BT active = true
        mController.setAudioRouteResult(btScoRoute);
        verify(mRingtonePlayer).updateBtActiveState(true);

        // When routing switches away from Bluetooth SCO, RingtonePlayer should be notified false
        mController.setAudioRouteResult(earpieceRoute);
        verify(mRingtonePlayer).updateBtActiveState(false);
    }

    @SmallTest
    @Test
    public void testOnRoutingResult_LogsAudioRouteStatsWhenPending() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);

        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        AudioModeSession.AudioRoute amRoute =
                new AudioModeSession.AudioRoute.Builder(
                        new AudioDeviceAttributes(mEarpieceDeviceInfo)).build();

        // Initiate a route switch so that mIsPending is true and onRouteEnter is logged
        mController.sendMessageWithSessionInfo(
                CallAudioRouteController.USER_SWITCH_EARPIECE, 0, (String) null);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        assertTrue(mController.isPending());

        // When onRoutingResult succeeds and mIsPending is true, onRouteExit(..., true) is logged
        mController.getAudioModeSessionCallback().onRoutingResult(
                1, amRoute, AudioModeSession.ROUTING_RESULT_SUCCESSFUL);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioRouteStats).onRouteExit(any(), eq(true));
    }

    @SmallTest
    @Test
    public void testOnRoutingResult_LogsAudioRouteStatsFailureWhenPending() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);

        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Initiate a route switch so that mIsPending is true
        mController.sendMessageWithSessionInfo(
                CallAudioRouteController.USER_SWITCH_EARPIECE, 0, (String) null);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        assertTrue(mController.isPending());

        // When onRoutingResult fails and mIsPending is true, onRouteExit(..., false) is logged
        mController.getAudioModeSessionCallback().onRoutingResult(
                1, null, AudioModeSession.ROUTING_RESULT_FAILED);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioRouteStats).onRouteExit(any(), eq(false));
    }

    @SmallTest
    @Test
    public void testOnRoutingResult_DoesNotLogAudioRouteStatsWhenNotPending() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(true);

        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        AudioModeSession.AudioRoute amRoute =
                new AudioModeSession.AudioRoute.Builder(
                        new AudioDeviceAttributes(mEarpieceDeviceInfo)).build();

        // When unsolicited onRoutingResult arrives without mIsPending, onRouteExit is not logged
        mController.getAudioModeSessionCallback().onRoutingResult(
                1, amRoute, AudioModeSession.ROUTING_RESULT_SUCCESSFUL);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mAudioRouteStats, never()).onRouteExit(any(), anyBoolean());
    }

    public static BluetoothDevice makeBluetoothDevice(String address) {
        Parcel p1 = Parcel.obtain();
        p1.writeString(address);
        p1.setDataPosition(0);
        BluetoothDevice device = BluetoothDevice.CREATOR.createFromParcel(p1);
        p1.recycle();
        return device;
    }
}
