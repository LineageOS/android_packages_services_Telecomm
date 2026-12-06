/*
 * Copyright (C) 2023 The Android Open Source Project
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

import static com.android.server.telecom.AudioRoute.AUDIO_ROUTE_TYPE_TO_DEVICE_INFO_TYPE;
import static com.android.server.telecom.AudioRoute.BT_AUDIO_DEVICE_INFO_TYPES;
import static com.android.server.telecom.AudioRoute.DEVICE_INFO_TYPE_TO_AUDIO_ROUTE_TYPE;
import static com.android.server.telecom.CallAudioRouteAdapter.ACTIVE_FOCUS;
import static com.android.server.telecom.CallAudioRouteAdapter.BT_ACTIVE_DEVICE_GONE;
import static com.android.server.telecom.CallAudioRouteAdapter.BT_ACTIVE_DEVICE_PRESENT;
import static com.android.server.telecom.CallAudioRouteAdapter.BT_AUDIO_CONNECTED;
import static com.android.server.telecom.CallAudioRouteAdapter.BT_AUDIO_DISCONNECTED;
import static com.android.server.telecom.CallAudioRouteAdapter.BT_DEVICE_ADDED;
import static com.android.server.telecom.CallAudioRouteAdapter.BT_DEVICE_REMOVED;
import static com.android.server.telecom.CallAudioRouteAdapter.CONNECT_DOCK;
import static com.android.server.telecom.CallAudioRouteAdapter.CONNECT_WIRED_HEADSET;
import static com.android.server.telecom.CallAudioRouteAdapter.DISCONNECT_DOCK;
import static com.android.server.telecom.CallAudioRouteAdapter.DISCONNECT_WIRED_HEADSET;
import static com.android.server.telecom.CallAudioRouteAdapter.EXIT_PENDING_ROUTE;
import static com.android.server.telecom.CallAudioRouteAdapter.MUTE_EXTERNALLY_CHANGED;
import static com.android.server.telecom.CallAudioRouteAdapter.MUTE_OFF;
import static com.android.server.telecom.CallAudioRouteAdapter.MUTE_ON;
import static com.android.server.telecom.CallAudioRouteAdapter.NO_FOCUS;
import static com.android.server.telecom.CallAudioRouteAdapter.ON_CALL_ADDED;
import static com.android.server.telecom.CallAudioRouteAdapter.ON_CALL_REMOVED;
import static com.android.server.telecom.CallAudioRouteAdapter.RINGING_FOCUS;
import static com.android.server.telecom.CallAudioRouteAdapter.SPEAKER_OFF;
import static com.android.server.telecom.CallAudioRouteAdapter.SPEAKER_ON;
import static com.android.server.telecom.CallAudioRouteAdapter.STREAMING_FORCE_DISABLED;
import static com.android.server.telecom.CallAudioRouteAdapter.STREAMING_FORCE_ENABLED;
import static com.android.server.telecom.CallAudioRouteAdapter.SWITCH_BASELINE_ROUTE;
import static com.android.server.telecom.CallAudioRouteAdapter.SWITCH_BLUETOOTH;
import static com.android.server.telecom.CallAudioRouteAdapter.SWITCH_EARPIECE;
import static com.android.server.telecom.CallAudioRouteAdapter.SWITCH_FOCUS;
import static com.android.server.telecom.CallAudioRouteAdapter.SWITCH_SPEAKER;
import static com.android.server.telecom.CallAudioRouteAdapter.TOGGLE_MUTE;
import static com.android.server.telecom.CallAudioRouteAdapter.UPDATE_SYSTEM_AUDIO_ROUTE;
import static com.android.server.telecom.CallAudioRouteAdapter.USER_SWITCH_BASELINE_ROUTE;
import static com.android.server.telecom.CallAudioRouteAdapter.USER_SWITCH_BLUETOOTH;
import static com.android.server.telecom.CallAudioRouteAdapter.USER_SWITCH_EARPIECE;
import static com.android.server.telecom.CallAudioRouteAdapter.USER_SWITCH_HEADSET;
import static com.android.server.telecom.CallAudioRouteAdapter.USER_SWITCH_SPEAKER;
import static com.android.server.telecom.CallAudioRouteController.INCLUDE_BLUETOOTH_IN_BASELINE;
import static com.android.server.telecom.tests.TelecomSystemTest.assertTrueWithTimeout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHearingAid;
import android.bluetooth.BluetoothLeAudio;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.audio.Flags;
import android.media.audiopolicy.AudioProductStrategy;
import android.os.Looper;
import android.os.Parcel;
import android.os.UserHandle;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.telecom.CallAudioState;
import android.telecom.Log;
import android.telecom.VideoProfile;
import android.util.Pair;

import androidx.test.filters.SmallTest;

import com.android.dx.mockito.inline.extended.ExtendedMockito;
import com.android.server.telecom.AnomalyReporterAdapter;
import com.android.server.telecom.AsyncRingtonePlayer;
import com.android.server.telecom.AudioRoute;
import com.android.server.telecom.Call;
import com.android.server.telecom.CallAudioManager;
import com.android.server.telecom.CallAudioRouteController;
import com.android.server.telecom.CallsManager;
import com.android.server.telecom.CrsAudioController;
import com.android.server.telecom.PendingAudioRoute;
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

import com.google.common.base.Predicate;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockitoSession;
import org.mockito.quality.Strictness;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@RunWith(Parameterized.class)
public class CallAudioRouteControllerTest extends TelecomTestCase {
    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();
    private static final String BT_ADDRESS_1 = "00:00:00:00:00:01";
    private static final BluetoothDevice BLUETOOTH_DEVICE_1 =
            makeBluetoothDevice("00:00:00:00:00:01");
    private static final String HEARING_AID_PAIR_ADDRESS = "00:00:00:00:00:02";
    private static final BluetoothDevice HEARING_AID_PAIR_DEVICE =
            makeBluetoothDevice(HEARING_AID_PAIR_ADDRESS);
    private static final Set<BluetoothDevice> BLUETOOTH_DEVICES = new HashSet<>();
    private static final int TEST_TIMEOUT = 1000;

    @Mock
    WiredHeadsetManager mWiredHeadsetManager;
    @Mock
    AudioManager mAudioManager;
    @Mock
    AudioManager mUserAudioManager;
    @Mock
    Context mUserContext;
    @Mock
    AudioDeviceInfo mEarpieceDeviceInfo;
    @Mock
    CallsManager mCallsManager;
    @Mock
    BluetoothRouteManager mBluetoothRouteManager;
    @Mock
    BluetoothDeviceManager mBluetoothDeviceManager;
    @Mock
    BluetoothAdapter mBluetoothAdapter;
    @Mock
    StatusBarNotifier mockStatusBarNotifier;
    @Mock
    AudioDeviceInfo mAudioDeviceInfo;
    @Mock
    BluetoothLeAudio mBluetoothLeAudio;
    @Mock
    BluetoothHearingAid mBluetoothHearingAid;
    @Mock
    CallAudioManager mCallAudioManager;
    @Mock
    Call mCall;
    private CallAudioRouteController mController;
    @Mock
    private TelecomSystem.SyncRoot mLock;
    @Mock
    private TelecomMetricsController mMockTelecomMetricsController;
    @Mock private ApiStats mApiStats;
    @Mock private AudioRouteStats mAudioRouteStats;
    @Mock private CallStats mCallStats;
    @Mock private ErrorStats mErrorStats;
    @Mock private EventStats mEventStats;
    @Mock private CallSequencingStats mCallSequencingStats;
    @Mock private CallEndpointStats mCallEndpointStats;
    @Mock private AsyncRingtonePlayer mRingtonePlayer;
    @Mock private AnomalyReporterAdapter mAnomalyReporterAdapter;
    private AudioRoute mEarpieceRoute;
    private AudioRoute mSpeakerRoute;
    private boolean mOverrideSpeakerToBus;
    private boolean mIsScoManagedByAudio;
    private MockitoSession mMockitoSession;
    private UserHandle mCurrentUser = UserHandle.SYSTEM;
    AudioRoute.Factory mAudioRouteFactory = new AudioRoute.Factory() {
        @Override
        public AudioRoute create(@AudioRoute.AudioRouteType int type, String bluetoothAddress,
                AudioManager audioManager, boolean isScoManagedByAudio) {
            if (mOverrideSpeakerToBus && type == AudioRoute.TYPE_SPEAKER) {
                type = AudioRoute.TYPE_BUS;
            }
            return new AudioRoute(type, bluetoothAddress, mAudioDeviceInfo, isScoManagedByAudio);
        }
    };

    @Parameterized.Parameters
    public static Collection<Object[]> data() {
        return Arrays.asList(new Object[][] {
            { true },
            { false }
        });
    }

    public CallAudioRouteControllerTest(boolean isScoManagedByAudio) {
        mIsScoManagedByAudio = isScoManagedByAudio;
    }

    @Before
    public void setUp() throws Exception {
        super.setUp();
        mMockitoSession = ExtendedMockito.mockitoSession()
                .strictness(Strictness.LENIENT)
                .mockStatic(com.android.internal.telecom.flags.Flags.class)
                .startMocking();
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioRouteRf())
                .thenReturn(false);
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.multiAshaRoutingFix())
                .thenReturn(true);

        when(mWiredHeadsetManager.isPluggedIn()).thenReturn(false);
        when(mEarpieceDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE);
        when(mAudioManager.getDevices(eq(AudioManager.GET_DEVICES_OUTPUTS))).thenReturn(
                new AudioDeviceInfo[]{
                        mEarpieceDeviceInfo
                });
        when(mAudioManager.getPreferredDeviceForStrategy(nullable(AudioProductStrategy.class)))
                .thenReturn(null);
        when(mAudioManager.getAvailableCommunicationDevices())
                .thenReturn(List.of(mAudioDeviceInfo));
        when(mAudioManager.getCommunicationDevice()).thenReturn(mAudioDeviceInfo);
        when(mAudioManager.setCommunicationDevice(any(AudioDeviceInfo.class)))
                .thenReturn(true);
        when(mContext.getAttributionTag()).thenReturn("");

        doReturn(mCurrentUser).when(mCallsManager).getCurrentUserHandle();
        doReturn(mLock).when(mCallsManager).getLock();
        doReturn(mCall).when(mCallsManager).getForegroundCall();
        when(mContext.createContextAsUser(mCurrentUser, 0)).thenReturn(mUserContext);
        when(mUserContext.getSystemService(AudioManager.class)).thenReturn(mUserAudioManager);
        when(mBluetoothRouteManager.getDeviceManager()).thenReturn(mBluetoothDeviceManager);
        when(mBluetoothDeviceManager.connectAudio(any(BluetoothDevice.class), anyInt(),
                anyBoolean()))
                .thenReturn(true);
        when(mBluetoothDeviceManager.getBluetoothAdapter()).thenReturn(mBluetoothAdapter);
        when(mBluetoothAdapter.getActiveDevices(anyInt())).thenReturn(List.of(BLUETOOTH_DEVICE_1));
        when(mBluetoothDeviceManager.getBluetoothHearingAid()).thenReturn(mBluetoothHearingAid);
        when(mBluetoothHearingAid.getHiSyncId(eq(BLUETOOTH_DEVICE_1))).thenReturn(12345L);
        when(mBluetoothHearingAid.getHiSyncId(eq(HEARING_AID_PAIR_DEVICE))).thenReturn(12345L);
        when(mBluetoothDeviceManager.getLeAudioService()).thenReturn(mBluetoothLeAudio);
        when(mBluetoothLeAudio.getGroupId(any(BluetoothDevice.class))).thenReturn(1);
        when(mBluetoothLeAudio.getConnectedGroupLeadDevice(anyInt()))
                .thenReturn(BLUETOOTH_DEVICE_1);
        when(mAudioDeviceInfo.getAddress()).thenReturn(BT_ADDRESS_1);
        when(mMockTelecomMetricsController.getApiStats()).thenReturn(mApiStats);
        when(mMockTelecomMetricsController.getAudioRouteStats()).thenReturn(mAudioRouteStats);
        when(mMockTelecomMetricsController.getCallStats()).thenReturn(mCallStats);
        when(mMockTelecomMetricsController.getErrorStats()).thenReturn(mErrorStats);
        when(mMockTelecomMetricsController.getEventStats()).thenReturn(mEventStats);
        when(mMockTelecomMetricsController.getCallSequencingStats()).thenReturn(
                mCallSequencingStats);
        when(mMockTelecomMetricsController.getCallEndpointStats()).thenReturn(
                mCallEndpointStats);
        mController = new CallAudioRouteController.Factory().create(mContext, mCallsManager,
                mAudioRouteFactory, mWiredHeadsetManager,mBluetoothRouteManager,
                mockStatusBarNotifier, mFeatureFlags,
                mMockTelecomMetricsController, mRingtonePlayer, mAnomalyReporterAdapter);
        mController.setIsScoManagedByAudio(mIsScoManagedByAudio);
        mController.setAudioRouteFactory(mAudioRouteFactory);
        mController.setAudioManager(mAudioManager);
        mEarpieceRoute = new AudioRoute(AudioRoute.TYPE_EARPIECE, null, null,
                mIsScoManagedByAudio);
        mSpeakerRoute = new AudioRoute(AudioRoute.TYPE_SPEAKER, null, null,
                mIsScoManagedByAudio);
        mOverrideSpeakerToBus = false;
        doReturn(mCall).when(mCallAudioManager).getForegroundCall();
        doReturn(mCall).when(mCallAudioManager).getPossiblyHeldForegroundCall();
        doReturn(VideoProfile.STATE_AUDIO_ONLY).when(mCall).getVideoState();
        doReturn(CallAudioState.ROUTE_ALL).when(mCall).getSupportedAudioRoutes();
        doReturn(new HashSet<>()).when(mCallsManager).getTrackedCalls();
        mController.setCallAudioManager(mCallAudioManager);
        BLUETOOTH_DEVICES.add(BLUETOOTH_DEVICE_1);
    }

    @After
    public void tearDown() throws Exception {
        BluetoothRouteManager.setWatchForTesting(null);
        Looper looper = mController.getAdapterHandler().getLooper();
        if (looper != Looper.getMainLooper()) {
            mController.getAdapterHandler().getLooper().quit();
            mController.getAdapterHandler().getLooper().getThread().join();
        }
        BLUETOOTH_DEVICES.clear();
        if (mMockitoSession != null) {
            mMockitoSession.finishMocking();
        }
        super.tearDown();
    }

    @SmallTest
    @Test
    public void testInitializeWithEarpiece() {
        mController.initialize();
        assertEquals(mEarpieceRoute, mController.getCurrentRoute());
        assertEquals(2, mController.getAvailableRoutes().size());
        assertTrue(mController.getAvailableRoutes().contains(mSpeakerRoute));
    }

    @SmallTest
    @Test
    public void testInitializeWithoutEarpiece() {
        when(mAudioManager.getDevices(eq(AudioManager.GET_DEVICES_OUTPUTS))).thenReturn(
                new AudioDeviceInfo[]{});

        mController.initialize();
        assertEquals(mSpeakerRoute, mController.getCurrentRoute());
    }

    @SmallTest
    @Test
    public void testInitializeWithWiredHeadset() {
        AudioRoute wiredHeadsetRoute = new AudioRoute(AudioRoute.TYPE_WIRED, null, null,
                mIsScoManagedByAudio);
        when(mWiredHeadsetManager.isPluggedIn()).thenReturn(true);
        mController.initialize();
        assertEquals(wiredHeadsetRoute, mController.getCurrentRoute());
        assertEquals(2, mController.getAvailableRoutes().size());
        assertTrue(mController.getAvailableRoutes().contains(mSpeakerRoute));
    }

    @SmallTest
    @Test
    public void testEarpieceCreatedWhenWiredHeadsetDisconnected() {
        // Initialize the controller with the wired headset.
        AudioRoute wiredHeadsetRoute = new AudioRoute(AudioRoute.TYPE_WIRED, null, null,
                mIsScoManagedByAudio);
        when(mWiredHeadsetManager.isPluggedIn()).thenReturn(true);
        mController.initialize();
        assertEquals(wiredHeadsetRoute, mController.getCurrentRoute());
        // Verify that the earpiece route isn't created.
        assertFalse(mController.getAvailableRoutes().contains(mEarpieceRoute));
        // When we disconnect the wired headset, we should create the earpiece route if it hasn't
        // already been created.
        mController.sendMessageWithSessionInfo(DISCONNECT_WIRED_HEADSET);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        // Verify that the earpiece route is created.
        assertTrue(mController.getAvailableRoutes().contains(mEarpieceRoute));
    }

    @SmallTest
    @Test
    public void testAudioRouteForPreferredDeviceStrategy() {
        mController.initialize();
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, RINGING_FOCUS, 0);
        waitForRouteActiveStateAndVerify(true);
        // Verify preferred device strategy still needs to be used since audio routing hasn't gone
        // active
        assertTrue(mController.getUsePreferredDeviceStrategy());

        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertTrue(mController.isActive());
        // Verify that we should no longer are using the preferred device strategy once we process
        // active focus switch.
        assertFalse(mController.getUsePreferredDeviceStrategy());
    }

    @SmallTest
    @Test
    public void testAudioRouteCommunicationDeviceSyncWithPreferredDeviceStrategy() {
        mController.initialize();
        // Set up tests so that the current communication device is different from the preferred
        // device for strategy.
        AudioDeviceInfo infoCommunicationDevice = mock(AudioDeviceInfo.class);
        when(infoCommunicationDevice.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
        mController.setCurrentCommunicationDevice(infoCommunicationDevice);
        // Setup mocks to test the preferred device strategy.
        setUpPreferredDeviceMocks();

        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, RINGING_FOCUS, 0);
        waitForRouteActiveStateAndVerify(true);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Verify that routing remains unchanged once active focus is processed (we still check
        // for preferred device strategy). Do note that we still end up using the reported
        // communication device instead as it's not synced with the preferred device).
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // For sanity, verify that routing falls back on earpiece if we attempt to recalculate
        // audio routing.
        mController.sendMessageWithSessionInfo(USER_SWITCH_BASELINE_ROUTE,
                CallAudioRouteController.INCLUDE_BLUETOOTH_IN_BASELINE);
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testNormalCallRouteToEarpiece() {
        mController.initialize();
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        // Verify that pending audio destination route is set to speaker. This will trigger pending
        // message to wait for SPEAKER_ON message once communication device is set before routing.
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        PendingAudioRoute pendingRoute = mController.getPendingAudioRoute();
        assertEquals(AudioRoute.TYPE_EARPIECE, pendingRoute.getDestRoute().getType());

        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testActiveFocusAudioRouting() {
        mController.initialize();
        // Connect wired headset
        mController.sendMessageWithSessionInfo(CONNECT_WIRED_HEADSET);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_WIRED_HEADSET,
                CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Explicitly switch to speaker
        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        // Expect that active focus received from a new active call will force route to baseline
        // (in this case, this should be the wired headset).
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_WIRED_HEADSET,
                CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Switch back to speaker and send active focus for end tone to confirm that audio routing
        // doesn't fall back onto the baseline.
        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 1);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testVideoCallHoldRouteToEarpiece() {
        mController.initialize();
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        // Verify that pending audio destination route is not defaulted to speaker when a video call
        // is not the foreground call.
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        PendingAudioRoute pendingRoute = mController.getPendingAudioRoute();
        assertEquals(AudioRoute.TYPE_EARPIECE, pendingRoute.getDestRoute().getType());
    }

    @SmallTest
    @Test
    public void testVideoCallRouteToSpeaker() {
        doReturn(VideoProfile.STATE_BIDIRECTIONAL).when(mCall).getVideoState();
        doReturn(true).when(mCall).isActiveFocus();
        mController.initialize();
        mController.sendMessageWithSessionInfo(UPDATE_SYSTEM_AUDIO_ROUTE);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        // Verify that pending audio destination route is set to speaker. This will trigger pending
        // message to wait for SPEAKER_ON message once communication device is set before routing.
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        PendingAudioRoute pendingRoute = mController.getPendingAudioRoute();
        assertEquals(AudioRoute.TYPE_SPEAKER, pendingRoute.getDestRoute().getType());

        // Mock SPEAKER_ON message received by controller.
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Verify that audio is routed to wired headset if it's present.
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_WIRED_HEADSET,
                CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        mController.sendMessageWithSessionInfo(CONNECT_WIRED_HEADSET);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testActiveDeactivateBluetoothDevice() {
        mController.initialize();
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);

        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_GONE,
                AudioRoute.TYPE_BLUETOOTH_SCO);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testUpdateActiveBluetoothDevice_duplicateRequestIgnored() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.btActiveDeviceCacheFix())
                .thenReturn(true);
        BluetoothDevice scoDevice2 = makeBluetoothDevice("00:00:00:00:00:03");
        BLUETOOTH_DEVICES.add(scoDevice2);
        try {
            mController.initialize();
            mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED,
                    AudioRoute.TYPE_BLUETOOTH_SCO, scoDevice2);
            mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED,
                    AudioRoute.TYPE_BLUETOOTH_SCO, BLUETOOTH_DEVICE_1);

            // Now update active device to BLUETOOTH_DEVICE_1
            mController.updateActiveBluetoothDevice(
                    new Pair<>(AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1));

            // Set current active route to BLUETOOTH_DEVICE_1
            mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                    AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1);
            mController.sendMessageWithSessionInfo(BT_AUDIO_CONNECTED, 0, BLUETOOTH_DEVICE_1);
            CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                    CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                            | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
            verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                    any(CallAudioState.class), eq(expectedState));

            // When BT_ACTIVE_DEVICE_GONE is received without explicit address, it excludes the
            // previously active BT device address (BLUETOOTH_DEVICE_1). Since duplicate updates
            // were ignored, BLUETOOTH_DEVICE_1 is excluded and controller routes to scoDevice2.
            expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                    CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                            | CallAudioState.ROUTE_SPEAKER, scoDevice2, BLUETOOTH_DEVICES);
            // Now make scoDevice2 active (update the cache accordingly) so that
            // BLUETOOTH_DEVICE_1 is stored as the previously active device now
            mController.updateActiveBluetoothDevice(
                    new Pair<>(AudioRoute.TYPE_BLUETOOTH_SCO, scoDevice2.getAddress()));
            // Set it again to verify that duplicate requests don't overwrite the cache
            mController.updateActiveBluetoothDevice(
                    new Pair<>(AudioRoute.TYPE_BLUETOOTH_SCO, scoDevice2.getAddress()));
            mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_GONE,
                    AudioRoute.TYPE_BLUETOOTH_SCO);
            mController.sendMessageWithSessionInfo(BT_AUDIO_DISCONNECTED, 0, BLUETOOTH_DEVICE_1);
            // Verify that audio falls back to scoDevice2 still
            verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                    any(CallAudioState.class), eq(expectedState));
        } finally {
            BLUETOOTH_DEVICES.remove(scoDevice2);
        }
    }

    @SmallTest
    @Test
    public void testBtActiveDeviceGone_withExplicitDeviceAddressExcludesDevice() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.btActiveDeviceCacheFix())
                .thenReturn(true);
        BluetoothDevice scoDevice2 = makeBluetoothDevice("00:00:00:00:00:03");
        BLUETOOTH_DEVICES.add(scoDevice2);
        try {
            mController.initialize();
            mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED,
                    AudioRoute.TYPE_BLUETOOTH_SCO, scoDevice2);
            mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED,
                    AudioRoute.TYPE_BLUETOOTH_SCO, BLUETOOTH_DEVICE_1);

            // Connect to BLUETOOTH_DEVICE_1
            mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                    AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1);
            mController.sendMessageWithSessionInfo(BT_AUDIO_CONNECTED, 0, BLUETOOTH_DEVICE_1);
            CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                    CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                            | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
            verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                    any(CallAudioState.class), eq(expectedState));

            // Now send BT_ACTIVE_DEVICE_GONE with explicit address BT_ADDRESS_1
            expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                    CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                            | CallAudioState.ROUTE_SPEAKER, scoDevice2, BLUETOOTH_DEVICES);
            mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_GONE,
                    AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1);
            mController.sendMessageWithSessionInfo(BT_AUDIO_DISCONNECTED, 0, BLUETOOTH_DEVICE_1);
            verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                    any(CallAudioState.class), eq(expectedState));
        } finally {
            BLUETOOTH_DEVICES.remove(scoDevice2);
        }
    }

    @SmallTest
    @Test
    public void testSwitchFocusForBluetoothDeviceSupportInbandRinging() {
        when(mBluetoothRouteManager.isInbandRingEnabled(eq(AudioRoute.TYPE_BLUETOOTH_SCO),
                eq(BLUETOOTH_DEVICE_1))).thenReturn(true);

        mController.initialize();
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);

        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        assertFalse(mController.isActive());

        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, RINGING_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        verify(mBluetoothDeviceManager, timeout(TEST_TIMEOUT)).connectAudio(BLUETOOTH_DEVICE_1,
                AudioRoute.TYPE_BLUETOOTH_SCO, mIsScoManagedByAudio);
        waitForRouteActiveStateAndVerify(true);

        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertTrue(mController.isActive());

        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, NO_FOCUS, 0);
        mController.sendMessageWithSessionInfo(BT_AUDIO_DISCONNECTED, 0, BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Ensure we tell the CallAudioManager that audio operations are done so that we can ensure
        // audio focus is relinquished.
        verify(mCallAudioManager, timeout(TEST_TIMEOUT)).notifyAudioOperationsComplete();

        // Ensure the BT device is disconnected.
        if (!mIsScoManagedByAudio) {
            verify(mBluetoothDeviceManager, timeout(TEST_TIMEOUT).atLeastOnce()).disconnectSco();
        }
        waitForRouteActiveStateAndVerify(false);
    }

    @SmallTest
    @Test
    public void testConnectAndDisconnectWiredHeadset() {
        mController.initialize();
        mController.sendMessageWithSessionInfo(CONNECT_WIRED_HEADSET);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_WIRED_HEADSET,
                CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(DISCONNECT_WIRED_HEADSET);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testDefaultSpeakerOnWiredHeadsetDisconnect() {
        mController.initialize();
        mController.setActive(true);
        verifyMaybeDefaultSpeakerOnDisconnectWiredHeadset(
                CallAudioState.ROUTE_SPEAKER /* expectedAudioType */,
                false /* includeUserSwitch */);
    }

    @SmallTest
    @Test
    public void testIgnoreDefaultSpeakerOnWiredHeadsetDisconnect() {
        // Note here that the routing isn't active to represent that we're not in a call. If a wired
        // headset is disconnected and the last route was speaker, we shouldn't switch back to
        // speaker when we're not in a call.
        mController.initialize();
        verifyMaybeDefaultSpeakerOnDisconnectWiredHeadset(
                CallAudioState.ROUTE_EARPIECE /* expectedAudioType */,
                false /* includeUserSwitch */);
    }

    @SmallTest
    @Test
    public void testIgnoreDefaultSpeakerOnWiredHeadsetDisconnect_UserSwitchesOutOfSpeaker() {
        mController.initialize();
        mController.setActive(true);
        // Verify that when we turn speaker on/off when a wired headset is plugged in and after the
        // headset is disconnected that we don't default audio routing back to speaker.
        verifyMaybeDefaultSpeakerOnDisconnectWiredHeadset(
                CallAudioState.ROUTE_EARPIECE /* expectedAudioType */,
                true /* includeUserSwitch */);
    }

    @SmallTest
    @Test
    public void testConnectAndDisconnectDock() {
        verifyConnectDisconnectDock(true /* connectDock */);
    }

    @SmallTest
    @Test
    public void testDisconnectDockWhenTranslatedToSpeakerType() {
        // Route to speaker instead and then try disconnecting dock to emulate speaker representing
        // dock type
        verifyConnectDisconnectDock(false /* connectDock */);
    }

    @SmallTest
    @Test
    public void testSpeakerToggle() {
        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(USER_SWITCH_EARPIECE);
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testStuckSpeakerOffClearedOnSpeakerSwitch() {
        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(USER_SWITCH_EARPIECE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        PendingAudioRoute pendingRoute = mController.getPendingAudioRoute();
        boolean hasSpeakerOff = false;
        for (Pair<Integer, String> msg : pendingRoute.getPendingMessages()) {
            if (msg.first == SPEAKER_OFF) {
                hasSpeakerOff = true;
                break;
            }
        }
        assertTrue(hasSpeakerOff);

        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        hasSpeakerOff = false;
        for (Pair<Integer, String> msg : pendingRoute.getPendingMessages()) {
            if (msg.first == SPEAKER_OFF) {
                hasSpeakerOff = true;
                break;
            }
        }
        assertFalse(hasSpeakerOff);
    }

    @SmallTest
    @Test
    public void testSpeakerToggleWhenDockConnected() {
        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(CONNECT_DOCK);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testSwitchEarpiece() {
        mController.initialize();
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(USER_SWITCH_EARPIECE);
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testSwitchBluetooth() {
        doAnswer(invocation -> {
            setCommunicationDeviceToScoAndConnect(BLUETOOTH_DEVICE_1);
            return true;
        }).when(mAudioManager).setCommunicationDevice(nullable(AudioDeviceInfo.class));

        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(USER_SWITCH_BLUETOOTH, 0,
                BLUETOOTH_DEVICE_1.getAddress());
        setCommunicationDeviceToScoAndConnect(BLUETOOTH_DEVICE_1);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testSwitchSpeakerAndHeadset() {
        mController.initialize();
        mController.sendMessageWithSessionInfo(CONNECT_WIRED_HEADSET);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_WIRED_HEADSET,
                CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(USER_SWITCH_HEADSET);
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_WIRED_HEADSET,
                CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testEnableAndDisableStreaming() {
        mController.initialize();
        mController.sendMessageWithSessionInfo(STREAMING_FORCE_ENABLED);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_STREAMING,
                CallAudioState.ROUTE_STREAMING, null, new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(CONNECT_WIRED_HEADSET);
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(STREAMING_FORCE_DISABLED);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_WIRED_HEADSET,
                CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testStreamRingMuteChange() {
        mController.initialize();

        // Make sure we register a receiver for the STREAM_MUTE_CHANGED_ACTION so we can see if the
        // ring stream unmutes.
        ArgumentCaptor<BroadcastReceiver> brCaptor = ArgumentCaptor.forClass(
                BroadcastReceiver.class);
        ArgumentCaptor<IntentFilter> filterCaptor = ArgumentCaptor.forClass(IntentFilter.class);
        verify(mContext, times(2)).registerReceiver(brCaptor.capture(), filterCaptor.capture());
        boolean foundValid = false;
        for (int ix = 0; ix < brCaptor.getAllValues().size(); ix++) {
            BroadcastReceiver receiver = brCaptor.getAllValues().get(ix);
            IntentFilter filter = filterCaptor.getAllValues().get(ix);
            if (!filter.hasAction(AudioManager.STREAM_MUTE_CHANGED_ACTION)) {
                continue;
            }

            // Fake out a call to the broadcast receiver and make sure we call into audio manager
            // to trigger re-evaluation of ringing.
            Intent intent = new Intent(AudioManager.STREAM_MUTE_CHANGED_ACTION);
            intent.putExtra(AudioManager.EXTRA_STREAM_VOLUME_MUTED, false);
            intent.putExtra(AudioManager.EXTRA_VOLUME_STREAM_TYPE, AudioManager.STREAM_RING);
            receiver.onReceive(mContext, intent);
            verify(mCallAudioManager).onRingerModeChange();
            foundValid = true;
        }
        assertTrue(foundValid);
    }

    @SmallTest
    @Test
    public void testToggleMute() {
        when(mAudioManager.isMicrophoneMute()).thenReturn(false);
        mController.initialize();
        mController.setActive(true);

        mController.sendMessageWithSessionInfo(MUTE_ON);
        CallAudioState expectedState = new CallAudioState(true, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mUserAudioManager, timeout(TEST_TIMEOUT)).setMicrophoneMute(eq(true));
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        when(mAudioManager.isMicrophoneMute()).thenReturn(true);
        mController.sendMessageWithSessionInfo(MUTE_OFF);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mUserAudioManager, timeout(TEST_TIMEOUT)).setMicrophoneMute(eq(false));
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Send TOGGLE_MUTE
        when(mAudioManager.isMicrophoneMute()).thenReturn(false);
        mController.sendMessageWithSessionInfo(TOGGLE_MUTE);
        expectedState = new CallAudioState(true, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mUserAudioManager, timeout(TEST_TIMEOUT)).setMicrophoneMute(eq(true));
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testMuteRequestsWhenRoutingInactive() {
        mController.initialize();
        mController.setActive(false);

        // 1. MUTE_EXTERNALLY_CHANGED when inactive: should NOT invoke
        // AudioManager#setMicrophoneMute
        // Controller mIsMute is true. Mock system to be TRUE
        when(mAudioManager.isMicrophoneMute()).thenReturn(true);
        mController.sendMessageWithSessionInfo(MUTE_EXTERNALLY_CHANGED);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Verify setMicrophoneMute was NEVER called because routing is inactive and it's external.
        verify(mUserAudioManager, never()).setMicrophoneMute(anyBoolean());
        // Verify state is updated anyway
        assertTrue(mController.getCurrentCallAudioState().isMuted());

        // 2. MUTE_OFF when inactive: SHOULD invoke AudioManager#setMicrophoneMute(false)
        // Controller mIsMute is true. Mock system to be TRUE
        when(mAudioManager.isMicrophoneMute()).thenReturn(true);
        mController.sendMessageWithSessionInfo(MUTE_OFF);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        verify(mUserAudioManager, timeout(TEST_TIMEOUT)).setMicrophoneMute(false);
        assertFalse(mController.getCurrentCallAudioState().isMuted());

        // 3. MUTE_ON when inactive: SHOULD invoke AudioManager#setMicrophoneMute(true)
        // Controller mIsMute is false. Mock system to be FALSE
        when(mAudioManager.isMicrophoneMute()).thenReturn(false);
        mController.sendMessageWithSessionInfo(MUTE_ON);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        verify(mUserAudioManager, timeout(TEST_TIMEOUT)).setMicrophoneMute(true);
        assertTrue(mController.getCurrentCallAudioState().isMuted());

        // 4. TOGGLE_MUTE when inactive: SHOULD invoke AudioManager#setMicrophoneMute(false)
        // Controller mIsMute is true. Mock system to be TRUE
        when(mAudioManager.isMicrophoneMute()).thenReturn(true);
        mController.sendMessageWithSessionInfo(TOGGLE_MUTE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        verify(mUserAudioManager, timeout(TEST_TIMEOUT).times(2)).setMicrophoneMute(false);
        assertFalse(mController.getCurrentCallAudioState().isMuted());
    }

    @SmallTest
    @Test
    public void testMuteOffAfterCallEnds() {
        when(mAudioManager.isMicrophoneMute()).thenReturn(false);
        mController.initialize();
        mController.setActive(true);

        mController.sendMessageWithSessionInfo(MUTE_ON);
        CallAudioState expectedState = new CallAudioState(true, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mUserAudioManager, timeout(TEST_TIMEOUT)).setMicrophoneMute(eq(true));
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Switch to NO_FOCUS to indicate call termination and verify mute is reset.
        when(mAudioManager.isMicrophoneMute()).thenReturn(true);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, NO_FOCUS, 0);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mUserAudioManager, timeout(TEST_TIMEOUT)).setMicrophoneMute(eq(false));
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        // Ensure we tell the CallAudioManager that audio operations are done so that we can ensure
        // audio focus is relinquished.
        verify(mCallAudioManager, timeout(TEST_TIMEOUT)).notifyAudioOperationsComplete();
    }

    @SmallTest
    @Test
    public void testMutePreservedAfterCallEndsIfExternalCallActive() {
        PackageManager pm = mock(PackageManager.class);
        when(pm.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        when(mContext.getPackageManager()).thenReturn(pm);
        when(mAudioManager.isMicrophoneMute()).thenReturn(false);
        mController.initialize();
        mController.setActive(true);

        mController.sendMessageWithSessionInfo(MUTE_ON);
        verify(mUserAudioManager, timeout(TEST_TIMEOUT)).setMicrophoneMute(eq(true));
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Mock that there is an external call active.
        doReturn(true).when(mCallsManager).hasExternalCalls();

        // Switch to NO_FOCUS. Mute should NOT be reset.
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, NO_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify setMicrophoneMute(false) was NEVER called.
        verify(mUserAudioManager, never()).setMicrophoneMute(eq(false));
    }

    @SmallTest
    @Test
    public void testMuteResetWhenLastExternalCallRemoved() {
        PackageManager pm = mock(PackageManager.class);
        when(pm.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        when(mContext.getPackageManager()).thenReturn(pm);
        when(mAudioManager.isMicrophoneMute()).thenReturn(false);
        mController.initialize();
        mController.setActive(true);

        mController.sendMessageWithSessionInfo(MUTE_ON);
        verify(mUserAudioManager, timeout(TEST_TIMEOUT)).setMicrophoneMute(eq(true));
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // 2. External call ends. Both hasAnyCalls and hasExternalCalls must be false.
        doReturn(false).when(mCallsManager).hasAnyCalls();
        doReturn(false).when(mCallsManager).hasExternalCalls();
        mController.setActive(false);
        // Also stub isMicrophoneMute to return true so handleMuteChanged sees a change.
        when(mAudioManager.isMicrophoneMute()).thenReturn(true);
        mController.sendMessageWithSessionInfo(ON_CALL_REMOVED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify mute is finally reset.
        verify(mUserAudioManager, timeout(TEST_TIMEOUT)).setMicrophoneMute(eq(false));
    }

    @SmallTest
    @Test
    public void testMuteNotResetWhenOneOfMultipleExternalCallsRemoved() {
        PackageManager pm = mock(PackageManager.class);
        when(pm.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        when(mContext.getPackageManager()).thenReturn(pm);
        when(mAudioManager.isMicrophoneMute()).thenReturn(false);
        mController.initialize();
        mController.setActive(true);

        mController.sendMessageWithSessionInfo(MUTE_ON);
        verify(mUserAudioManager, timeout(TEST_TIMEOUT)).setMicrophoneMute(eq(true));
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Local call ends, multiple external calls remain.
        doReturn(true).when(mCallsManager).hasExternalCalls();
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, NO_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // One external call ends, but another one still remains.
        mController.sendMessageWithSessionInfo(ON_CALL_REMOVED, 0, mCall);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify mute is still NOT reset.
        verify(mUserAudioManager, never()).setMicrophoneMute(eq(false));
    }

    @SmallTest
    @Test
    public void testIgnoreAutoRouteToWatch() {
        BluetoothRouteManager.setWatchForTesting(Boolean.TRUE);
        mController.initialize();
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Connect wired headset.
        mController.sendMessageWithSessionInfo(CONNECT_WIRED_HEADSET);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_WIRED_HEADSET,
                CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER
                        | CallAudioState.ROUTE_BLUETOOTH, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Disconnect wired headset and ensure Telecom routes to earpiece instead of the BT route.
        mController.sendMessageWithSessionInfo(DISCONNECT_WIRED_HEADSET);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER
                        | CallAudioState.ROUTE_BLUETOOTH, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testConnectDisconnectScoDuringCall() {
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
        verifyDisconnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
    }


    @SmallTest
    @Test
    public void testConnectAndDisconnectLeDeviceDuringCall() {
        when(mBluetoothLeAudio.getConnectedGroupLeadDevice(anyInt()))
                .thenReturn(BLUETOOTH_DEVICE_1);
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_LE);
        verifyDisconnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_LE);
    }


    @SmallTest
    @Test
    public void testConnectAndDisconnectHearingAidDuringCall() {
        // This will add the HA as a pair of MACs
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_HA);
        verifyDisconnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_HA);
    }

    @SmallTest
    @Test
    public void testConnectHearindAidPair_RemoveFirstConnected() {
        // This will add the HA as a pair of MACs
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_HA);
        mController.sendMessageWithSessionInfo(BT_DEVICE_REMOVED, AudioRoute.TYPE_BLUETOOTH_HA,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        AudioRoute hearingAidRoute = mController.getBluetoothRoute(AudioRoute.TYPE_BLUETOOTH_HA,
                BT_ADDRESS_1);
        // We should not find a route under the first device's MAC.
        assertNull(hearingAidRoute);
        hearingAidRoute = mController.getBluetoothRoute(AudioRoute.TYPE_BLUETOOTH_HA,
                HEARING_AID_PAIR_ADDRESS);
        // The second MAC should now be the primary BT address and the BT HA pair address field
        // should be null.
        assertEquals(HEARING_AID_PAIR_ADDRESS, hearingAidRoute.getBluetoothAddress());
        assertNull(hearingAidRoute.getBluetoothHaPairDevice());
    }

    @SmallTest
    @Test
    public void testConnectHearingAidPair_RemoveSecondConnected() {
        // This will add the HA as a pair of MACs
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_HA);
        mController.sendMessageWithSessionInfo(BT_DEVICE_REMOVED, AudioRoute.TYPE_BLUETOOTH_HA,
                HEARING_AID_PAIR_DEVICE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        AudioRoute hearingAidRoute = mController.getBluetoothRoute(AudioRoute.TYPE_BLUETOOTH_HA,
                HEARING_AID_PAIR_ADDRESS);
        assertNull(hearingAidRoute);
        hearingAidRoute = mController.getBluetoothRoute(AudioRoute.TYPE_BLUETOOTH_HA,
                BT_ADDRESS_1);
        // The bluetooth HA pair address should be null now but the primary MAC address unchanged.
        assertEquals(BT_ADDRESS_1, hearingAidRoute.getBluetoothAddress());
        assertNull(hearingAidRoute.getBluetoothHaPairDevice());
    }

    @SmallTest
    @Test
    public void testSwitchBetweenLeAndScoDevices() {
        when(mBluetoothLeAudio.getConnectedGroupLeadDevice(anyInt()))
                .thenReturn(BLUETOOTH_DEVICE_1);
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_LE);
        BluetoothDevice scoDevice = makeBluetoothDevice("00:00:00:00:00:03");
        BLUETOOTH_DEVICES.add(scoDevice);

        // Add SCO device.
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                scoDevice);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Switch to SCO and verify active device is updated.
        mController.sendMessageWithSessionInfo(USER_SWITCH_BLUETOOTH, 0, scoDevice.getAddress());
        setCommunicationDeviceToScoAndConnect(scoDevice);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, scoDevice, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Disconnect SCO and verify audio routed back to LE audio.
        BLUETOOTH_DEVICES.remove(scoDevice);
        mController.sendMessageWithSessionInfo(BT_DEVICE_REMOVED, AudioRoute.TYPE_BLUETOOTH_SCO,
                scoDevice);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testFallbackWhenBluetoothConnectionFails() {
        when(mBluetoothDeviceManager.connectAudio(any(BluetoothDevice.class), anyInt(),
                anyBoolean()))
                .thenReturn(false);

        AudioDeviceInfo mockAudioDeviceInfo = mock(AudioDeviceInfo.class);
        when(mAudioManager.getCommunicationDevice()).thenReturn(mockAudioDeviceInfo);
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_LE);
        BluetoothDevice scoDevice = makeBluetoothDevice("00:00:00:00:00:03");
        BLUETOOTH_DEVICES.add(scoDevice);

        // Add SCO device.
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                scoDevice);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Switch to SCO but reject connection and make sure audio is routed back to LE device.
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, scoDevice.getAddress());
        verify(mBluetoothDeviceManager, timeout(TEST_TIMEOUT))
                .connectAudio(scoDevice, AudioRoute.TYPE_BLUETOOTH_SCO, mIsScoManagedByAudio);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Cleanup supported devices for next test
        BLUETOOTH_DEVICES.remove(scoDevice);
    }

    @SmallTest
    @Test
    public void testIgnoreLeRouteWhenServiceUnavailable() {
        when(mBluetoothLeAudio.getConnectedGroupLeadDevice(anyInt()))
                .thenReturn(BLUETOOTH_DEVICE_1);
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_LE);

        when(mBluetoothDeviceManager.getLeAudioService()).thenReturn(null);
        // Switch baseline to verify that we don't route back to LE audio this time.
        mController.sendMessageWithSessionInfo(SWITCH_BASELINE_ROUTE, 0, (String) null);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testRouteFromBtSwitchInRingingSelected() {
        BluetoothRouteManager.setWatchForTesting(Boolean.TRUE);
        when(mBluetoothRouteManager.isInbandRingEnabled(eq(AudioRoute.TYPE_BLUETOOTH_SCO),
                eq(BLUETOOTH_DEVICE_1))).thenReturn(false);

        mController.initialize();
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, RINGING_FOCUS, 0);
        assertFalse(mController.isActive());

        // BT device should be cached. Verify routing into BT device once focus becomes active.
        mController.sendMessageWithSessionInfo(USER_SWITCH_BLUETOOTH, 0,
                BLUETOOTH_DEVICE_1.getAddress());
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        setCommunicationDeviceToScoAndConnect(BLUETOOTH_DEVICE_1);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testUpdateRouteForForeground() {
        mController.initialize();
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);

        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Ensure that supported routes is updated along with the current route to reflect the
        // foreground call's supported audio routes.
        doReturn(CallAudioState.ROUTE_SPEAKER).when(mCall).getSupportedAudioRoutes();
        mController.sendMessageWithSessionInfo(
                CallAudioRouteController.UPDATE_SYSTEM_AUDIO_ROUTE);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        assertEquals(3, mController.getAvailableRoutes().size());
        assertEquals(1, mController.getCallSupportedRoutes().size());
    }

    @SmallTest
    @Test
    public void testRouteToBusForAuto() {
        when(mAudioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS))
                .thenReturn(new AudioDeviceInfo[0]);
        mOverrideSpeakerToBus = true;
        mController.initialize();

        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        PendingAudioRoute pendingRoute = mController.getPendingAudioRoute();
        assertEquals(AudioRoute.TYPE_BUS, pendingRoute.getDestRoute().getType());

        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_SPEAKER, null, new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Ensure that turning speaker phone on doesn't get triggered when speaker isn't available.
        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        verify(mockStatusBarNotifier, times(0)).notifySpeakerphone(anyBoolean());

    }

    @SmallTest
    @Test
    public void testMimicVoiceDialWithBt() {
        mController.initialize();
        mController.setActive(true);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(UPDATE_SYSTEM_AUDIO_ROUTE);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        // Mimic behavior of controller processing BT_AUDIO_DISCONNECTED
        mController.sendMessageWithSessionInfo(SWITCH_BASELINE_ROUTE,
                INCLUDE_BLUETOOTH_IN_BASELINE, BLUETOOTH_DEVICE_1.getAddress());
        // Process BT_AUDIO_CONNECTED from connecting to BT device in active focus request.
        mController.setScoAudioConnectedDevice(BLUETOOTH_DEVICE_1);
        setCommunicationDeviceToScoAndConnect(BLUETOOTH_DEVICE_1);
        // Verify SCO not disconnected and route stays on connected BT device.
        verify(mBluetoothDeviceManager, timeout(TEST_TIMEOUT).times(0)).disconnectSco();
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testTransactionalCallBtConnectingAndSwitchCallEndpoint() {
        mController.initialize();
        mController.setActive(true);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1);
        // Omit sending BT_AUDIO_CONNECTED to mimic scenario where BT is still connecting and user
        // switches to speaker.
        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        mController.sendMessageWithSessionInfo(BT_AUDIO_DISCONNECTED, 0,
                BLUETOOTH_DEVICE_1);

        // Verify SCO disconnected
        if (!mIsScoManagedByAudio) {
            verify(mBluetoothDeviceManager, timeout(TEST_TIMEOUT)).disconnectSco();
        }
        // Verify audio properly routes into speaker.
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @Test
    @SmallTest
    public void testHandleBtAudioInactive_UnknownDevice_NoNpe() {
        // This test verifies that calling handleBtAudioInactive with a BluetoothDevice
        // that is not a known audio route does not cause a NullPointerException.
        // This can happen if a SCO disconnected signal is received for a device
        // that Telecom is not tracking. The fix is in isCurrentCommunicationDevice.
        mController.initialize();
        mController.setActive(true);

        // Add a known device and switch to it to enter a pending state.
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        mController.sendMessageWithSessionInfo(USER_SWITCH_BLUETOOTH, 0,
                BLUETOOTH_DEVICE_1.getAddress());
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertTrue(mController.isPending());

        // Create a Bluetooth device that is NOT a known route in the controller.
        final BluetoothDevice unknownDevice = makeBluetoothDevice("AA:BB:CC:DD:EE:FF");
        assertNull(
                mController.getBluetoothRoute(AudioRoute.TYPE_BLUETOOTH_SCO, "AA:BB:CC:DD:EE:FF"));

        // Set a current communication device to ensure the path is taken.
        AudioDeviceInfo mockBtDeviceInfo = mock(AudioDeviceInfo.class);
        when(mockBtDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(mockBtDeviceInfo.getAddress()).thenReturn(BT_ADDRESS_1);
        mController.setCurrentCommunicationDevice(mockBtDeviceInfo);

        // Send the BT_AUDIO_DISCONNECTED message for the unknown device.
        // The test passes if no NullPointerException is thrown.
        mController.sendMessageWithSessionInfo(BT_AUDIO_DISCONNECTED, 0, unknownDevice);

        // Wait for the handler to process the message.
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // No specific verification is needed other than the absence of a crash.
        // We can verify that the pending state was not exited prematurely.
        assertTrue(mController.isPending());
    }

    @Test
    @SmallTest
    public void testBluetoothRouteToActiveDevice() {
        // Connect first BT device.
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
        // Connect another BT device.
        String scoDeviceAddress = "00:00:00:00:00:03";
        BluetoothDevice scoDevice = makeBluetoothDevice(scoDeviceAddress);
        BLUETOOTH_DEVICES.add(scoDevice);
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                scoDevice);
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, scoDeviceAddress);
        mController.sendMessageWithSessionInfo(BT_AUDIO_DISCONNECTED, 0,
                BLUETOOTH_DEVICE_1);
        setCommunicationDeviceToScoAndConnect(scoDevice);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, scoDevice, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Mimic behavior when inactive headset is used to answer the call (i.e. tap headset). In
        // this case, the inactive BT device will become the active device (reported to us from BT
        // stack to controller via BT_ACTIVE_DEVICE_PRESENT).
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, BLUETOOTH_DEVICE_1.getAddress());
        mController.sendMessageWithSessionInfo(BT_AUDIO_DISCONNECTED, 0,
                scoDevice);
        setCommunicationDeviceToScoAndConnect(BLUETOOTH_DEVICE_1);
        // Verify audio routed to BLUETOOTH_DEVICE_1
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Now switch call to active focus so that base route can be recalculated.
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        // Verify that audio is still routed into BLUETOOTH_DEVICE_1 and not the 2nd BT device. Add
        // atLeastOnce verification because the expected route would've been hit when we first
        // initially added the scoDevice and is getting captured here along with the invocation
        // from switching to active focus.
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Clean up BLUETOOTH_DEVICES for subsequent tests.
        BLUETOOTH_DEVICES.remove(scoDevice);
    }

    @Test
    @SmallTest
    public void verifyRouteReinitializedAfterCallEnd() {
        mController.initialize();
        mController.setActive(true);

        // Switch to speaker
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Verify that call audio route is reinitialized to default (in this case, earpiece) when
        // call audio focus is lost.
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, NO_FOCUS, 0);
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @Test
    @SmallTest
    public void testUserSwitchBaselineRouteVideoCall() {
        mController.initialize();
        mController.setActive(true);
        // Set capabilities for video call.
        doReturn(VideoProfile.STATE_BIDIRECTIONAL).when(mCall).getVideoState();

        // Turn on speaker
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // USER_SWITCH_BASELINE_ROUTE (explicit user request). Verify that explicit user request
        // to switch to baseline route (earpiece) is honored.
        mController.sendMessageWithSessionInfo(USER_SWITCH_BASELINE_ROUTE,
                CallAudioRouteController.INCLUDE_BLUETOOTH_IN_BASELINE);
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // SWITCH_BASELINE_ROUTE. Verify that audio is routed to speaker for non-user requests.
        mController.sendMessageWithSessionInfo(SWITCH_BASELINE_ROUTE,
                CallAudioRouteController.INCLUDE_BLUETOOTH_IN_BASELINE);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @Test
    @SmallTest
    public void testRouteToWatchWhenCallAnsweredOnWatch_MultipleBtDevices() {
        // Connect first BT device.
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
        // Connect another BT device.
        String scoDeviceAddress = "00:00:00:00:00:03";
        BluetoothDevice watchDevice = makeBluetoothDevice(scoDeviceAddress);
        BluetoothRouteManager.setWatchForTesting(Boolean.TRUE);
        BLUETOOTH_DEVICES.add(watchDevice);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                watchDevice);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER
                        | CallAudioState.ROUTE_BLUETOOTH, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Signal that watch is now the active device. This is done in BluetoothStateReceiver and
        // then BT_ACTIVE_DEVICE_PRESENT will be sent to the controller to be processed.
        mController.updateActiveBluetoothDevice(
                new Pair<>(AudioRoute.TYPE_BLUETOOTH_SCO, watchDevice.getAddress()));
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, scoDeviceAddress);
        // Emulate scenario with call answered on watch. Ensure at this point that audio was routed
        // into watch
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        mController.sendMessageWithSessionInfo(BT_AUDIO_DISCONNECTED,
                0, BLUETOOTH_DEVICE_1);
        setCommunicationDeviceToScoAndConnect(watchDevice);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER
                        | CallAudioState.ROUTE_BLUETOOTH, watchDevice, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Hardcode signal from BT stack signaling to Telecom that watch is now the active device.
        // This should just be a no-op since audio was already routed when processing active focus.
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, scoDeviceAddress);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Mimic behavior of controller processing BT_AUDIO_DISCONNECTED for BLUETOOTH_DEVICE_1 and
        // verify that audio remains routed to the watch and not routed to earpiece (this should
        // be taking into account what the BT active device is as reported to us by the BT stack).
        mController.sendMessageWithSessionInfo(SWITCH_BASELINE_ROUTE,
                INCLUDE_BLUETOOTH_IN_BASELINE, BLUETOOTH_DEVICE_1.getAddress());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        BLUETOOTH_DEVICES.remove(watchDevice);
    }

    @Test
    @SmallTest
    public void testAbandonCallAudioFocusAfterCallEnd() {
        // Make sure in-band ringing is disabled so that route never becomes active
        when(mBluetoothRouteManager.isInbandRingEnabled(eq(AudioRoute.TYPE_BLUETOOTH_SCO),
                eq(BLUETOOTH_DEVICE_1))).thenReturn(false);

        mController.initialize();
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);

        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        assertFalse(mController.isActive());

        // Verify route never went active due to in-band ringing being disabled.
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, RINGING_FOCUS, 0);
        assertFalse(mController.isActive());

        // Emulate scenario of rejecting an incoming call so that call focus is lost and verify
        // that we abandon the call audio focus that was gained from when the call went to
        // ringing state.
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, NO_FOCUS, 0);
        // Ensure we tell the CallAudioManager that audio operations are done so that we can ensure
        // audio focus is relinquished.
        verify(mCallAudioManager, timeout(TEST_TIMEOUT)).notifyAudioOperationsComplete();
    }

    @Test
    @SmallTest
    public void testCleanupHappensBeforeFocusRelinquishOnCallEnd() {
        // This test verifies that when a call ends (NO_FOCUS), audio cleanup operations
        // (like clearing the communication device) happen BEFORE audio focus is relinquished
        // (notifyAudioOperationsComplete). This is important to prevent race conditions where
        // another app could grab audio focus before Telecom has fully cleaned up its audio routing.

        // 1. Setup: Start with an active call on a BT device.
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertTrue(mController.isActive());
        assertEquals(AudioRoute.TYPE_BLUETOOTH_SCO, mController.getCurrentRoute().getType());

        // 2. Action: Simulate the end of the call.
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, NO_FOCUS, 0);
        // Also need to simulate the BT disconnect completing to finish the routing change.
        mController.sendMessageWithSessionInfo(BT_AUDIO_DISCONNECTED, 0, BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // 3. Verification: Use InOrder to check the sequence of calls.
        InOrder inOrder = inOrder(mAudioManager, mCallAudioManager);

        // The routeTo() call for NO_FOCUS will trigger clearing the communication device.
        inOrder.verify(mAudioManager, timeout(TEST_TIMEOUT)).clearCommunicationDevice();
        // Then, notifyAudioOperationsComplete should be called.
        inOrder.verify(mCallAudioManager, timeout(TEST_TIMEOUT)).notifyAudioOperationsComplete();
    }

    @Test
    @SmallTest
    public void testActiveDevicePresentRoutesOnCurrentActive() {
        // Connect first BT device.
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
        // Connect another BT device.
        String scoDeviceAddress = "00:00:00:00:00:03";
        BluetoothDevice scoDevice2 = makeBluetoothDevice(scoDeviceAddress);
        BLUETOOTH_DEVICES.add(scoDevice2);

        // Signal second BT device added in controller and verify routing to that device upon
        // receiving active focus.
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                scoDevice2);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER
                        | CallAudioState.ROUTE_BLUETOOTH, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Update the currently tracked active device to be BLUETOOTH_DEVICE_1.
        mController.updateActiveBluetoothDevice(
                new Pair<>(AudioRoute.TYPE_BLUETOOTH_SCO, BLUETOOTH_DEVICE_1.getAddress()));
        // Verify that sending BT_ACTIVE_DEVICE_PRESENT when BLUETOOTH_DEVICE_1 isn't the currently
        // tracked active device, that we ignore routing.
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, scoDevice2.getAddress());
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Now update the active device so that it's scoDevice2 and verify that
        // BT_ACTIVE_DEVICE_PRESENT is properly processed and that we route into the device.
        mController.updateActiveBluetoothDevice(
                new Pair<>(AudioRoute.TYPE_BLUETOOTH_SCO, scoDevice2.getAddress()));
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, scoDevice2.getAddress());
        mController.sendMessageWithSessionInfo(BT_AUDIO_DISCONNECTED, 0,
                BLUETOOTH_DEVICE_1);
        setCommunicationDeviceToScoAndConnect(scoDevice2);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, scoDevice2, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @Test
    @SmallTest
    public void testRouteToInactiveWhenInbandRingingDisabledDuringRinging() {
        when(mBluetoothRouteManager.isInbandRingEnabled(eq(AudioRoute.TYPE_BLUETOOTH_SCO),
                eq(BLUETOOTH_DEVICE_1))).thenReturn(true);
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, RINGING_FOCUS, 0);
        assertTrue(mController.isActive());

        // Connect another HFP device while call is still ringing
        BluetoothDevice scoDevice = makeBluetoothDevice("00:00:00:00:00:03");
        BLUETOOTH_DEVICES.add(scoDevice);

        // Add SCO device.
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                scoDevice);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        when(mBluetoothRouteManager.isInbandRingEnabled(eq(AudioRoute.TYPE_BLUETOOTH_SCO),
                any(BluetoothDevice.class))).thenReturn(false);
        // Emulate second device becoming active and first device getting disconnected as in-band
        // ringing is disabled.
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, scoDevice.getAddress());
        mController.sendMessageWithSessionInfo(BT_AUDIO_DISCONNECTED, 0,
                BLUETOOTH_DEVICE_1);
        mController.setCurrentCommunicationDevice(null);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, scoDevice, BLUETOOTH_DEVICES);
        // Verify routing goes to the new HFP device but that the routing is now inactive.
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        assertFalse(mController.isActive());
    }

    @Test
    @SmallTest
    public void testSkipConnectBluetoothWhenScoAudioAlreadyConnected() {
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
        // Connect another HFP device while call is still ringing
        BluetoothDevice scoDevice = makeBluetoothDevice("00:00:00:00:00:03");
        BLUETOOTH_DEVICES.add(scoDevice);

        // Add SCO device.
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                scoDevice);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Emulate scenario where BT stack signals SCO audio connected for the second HFP device
        // before Telecom finishes processing the route change to this device. We should ensure
        // that we don't accidentally disconnect SCO in this case (thinking that we're disconnecting
        // the first HFP device).
        mController.setScoAudioConnectedDevice(scoDevice);
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, scoDevice.getAddress());
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, scoDevice, BLUETOOTH_DEVICES);
        // Verify routing goes to the new HFP device and we never disconnect SCO when clearing the
        // original pending route.
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        verify(mBluetoothDeviceManager, timeout(TEST_TIMEOUT).times(0)).disconnectSco();
    }

    @Test
    @SmallTest
    public void testClearPendingMessages() {
        mController.initialize();

        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertTrue(mController.isActive());
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Mock testing for pending audio route. This will initialize the pending audio route with
        // initialized orig + dest routes.
        BluetoothDevice scoDevice = makeBluetoothDevice("00:00:00:00:00:03");
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                scoDevice);
        BLUETOOTH_DEVICES.add(scoDevice);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Add pending BT_AUDIO_DISCONNECTED msg and verify it's removed when we get
        // BT_AUDIO_CONNECTED.
        mController.getPendingAudioRoute().addMessage(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1);
        mController.getPendingAudioRoute().addMessage(SPEAKER_OFF, null);
        setCommunicationDeviceToScoAndConnect(BLUETOOTH_DEVICE_1);
        mController.overrideIsPending(true);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Verify the speaker off message was cleared as well and the status bar notifier was
        // invoked.
        assertTrueWithTimeout(new Predicate<Void>() {
            @Override
            public boolean apply(Void v) {
                Set<Pair<Integer, String>> pendingMessages = mController.getPendingAudioRoute()
                        .getPendingMessages();
                return !pendingMessages.contains(new Pair<>(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1))
                        && !pendingMessages.contains(new Pair<>(SPEAKER_OFF, null));
            }
        });
        verify(mockStatusBarNotifier, timeout(TEST_TIMEOUT)).notifySpeakerphone(anyBoolean());

        // Add pending BT_AUDIO_CONNECTED msg and verify it's removed when we get
        // BT_AUDIO_DISCONNECTED.
        mController.getPendingAudioRoute().addMessage(BT_AUDIO_CONNECTED, BT_ADDRESS_1);
        mController.setCurrentCommunicationDevice(null);
        mController.sendMessageWithSessionInfo(BT_AUDIO_DISCONNECTED, 0, BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertFalse(mController.getPendingAudioRoute().getPendingMessages().contains(
                new Pair<>(BT_AUDIO_CONNECTED, BT_ADDRESS_1)));

        // Verify the same for SPEAKER_ON that SPEAKER_OFF and BT_AUDIO_DISCONNECTED messages are
        // cleared
        mController.getPendingAudioRoute().addMessage(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1);
        mController.getPendingAudioRoute().addMessage(BT_AUDIO_DISCONNECTED,
                scoDevice.getAddress());
        mController.getPendingAudioRoute().addMessage(SPEAKER_OFF, null);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Verify the speaker off message was cleared as well and the status bar notifier was
        // invoked.
        assertTrueWithTimeout(new Predicate<Void>() {
            @Override
            public boolean apply(Void v) {
                Set<Pair<Integer, String>> pendingMessages = mController.getPendingAudioRoute()
                        .getPendingMessages();
                return !pendingMessages.contains(new Pair<>(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1))
                        && !pendingMessages.contains(new Pair<>(BT_AUDIO_DISCONNECTED,
                        scoDevice.getAddress())) && !pendingMessages.contains(
                                new Pair<>(SPEAKER_OFF, null));
            }
        });

        // Verify that for SPEAKER_OFF, we clear the SPEAKER_ON pending message
        mController.getPendingAudioRoute().addMessage(SPEAKER_ON, null);
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertTrueWithTimeout(new Predicate<Void>() {
            @Override
            public boolean apply(Void v) {
                Set<Pair<Integer, String>> pendingMessages = mController.getPendingAudioRoute()
                        .getPendingMessages();
                return !pendingMessages.contains(new Pair<>(SPEAKER_ON, null));
            }
        });
        BLUETOOTH_DEVICES.remove(scoDevice);
    }

    @Test
    @SmallTest
    public void testAddAudioRoutesDynamic() {
        AudioRoute.Factory audioRouteFactory = new AudioRoute.Factory() {
            @Override
            public AudioRoute create(@AudioRoute.AudioRouteType int type, String bluetoothAddress,
                    AudioManager audioManager, boolean isScoManagedByAudio) {
                if (mOverrideSpeakerToBus && type == AudioRoute.TYPE_SPEAKER) {
                    type = AudioRoute.TYPE_BUS;
                }
                // Purposely return null to mimic audio routes not being created upon
                // initialization.
                return null;
            }
        };
        mController.setAudioRouteFactory(audioRouteFactory);
        mController.initialize();
        // Verify that the earpiece/speaker routes aren't created upon initialization of the
        // controller.
        assertNull(mController.getAudioRouteForTesting(AudioRoute.TYPE_SPEAKER));
        assertNull(mController.getAudioRouteForTesting(AudioRoute.TYPE_EARPIECE));

        // Set up the AudioDeviceCallback to signal to the controller of the newly added devices
        // (earpiece + speaker).
        CallAudioRouteController.AudioRoutesCallback callback = mController
                .getAudioRoutesCallback();
        AudioDeviceInfo earpieceDeviceInfo = mock(AudioDeviceInfo.class);
        when(earpieceDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE);
        when(earpieceDeviceInfo.isSink()).thenReturn(true);
        AudioDeviceInfo speakerDeviceInfo = mock(AudioDeviceInfo.class);
        when(speakerDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
        when(speakerDeviceInfo.isSink()).thenReturn(true);

        // Reset the audio route factory so that the route creation can be successful now.
        mController.setAudioRouteFactory(mAudioRouteFactory);
        callback.onAudioDevicesAdded(new AudioDeviceInfo[] {earpieceDeviceInfo, speakerDeviceInfo});
        // Verify that the earpiece/speaker routes are created this time around.
        assertNotNull(mController.getAudioRouteForTesting(AudioRoute.TYPE_SPEAKER));
        assertNotNull(mController.getAudioRouteForTesting(AudioRoute.TYPE_EARPIECE));
    }

    @Test
    @SmallTest
    public void testAddAnomalyReportOnExternalAudioRouteUpdate() {
        mController.initialize();
        mController.setActive(true);
        // Verify we generate an anomaly report if the route is not pending SPEAKER_ON
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        verify(mAnomalyReporterAdapter, timeout(TEST_TIMEOUT)).reportAnomaly(any(), any());
        // Verify we generate an anomaly report if the route is not pending SPEAKER_OFF
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        verify(mAnomalyReporterAdapter, timeout(TEST_TIMEOUT).atLeastOnce())
                .reportAnomaly(any(), any());
    }

    @Test
    @SmallTest
    public void testVideoCallWithExternalSpeakerChange() {
        // This test verifies that we do not enter an infinite loop due to an external speaker
        // change generated from another app (i.e. WhatsApp, Zoom) for a video call.
        mController.initialize();
        // Set up video call
        Call mockCall = mock(Call.class);
        doReturn(true).when(mockCall).isActiveFocus();
        doReturn(1).when(mockCall).getVideoState();
        doReturn(CallAudioState.ROUTE_ALL).when(mockCall).getSupportedAudioRoutes();
        doReturn(mockCall).when(mCallAudioManager).getForegroundCall();
        doReturn(mockCall).when(mCallAudioManager).getPossiblyHeldForegroundCall();

        // Verify audio routing defaulted to speaker
        mController.sendMessageWithSessionInfo(UPDATE_SYSTEM_AUDIO_ROUTE);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER,
                null, new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Externally send SPEAKER_OFF that isn't generated by user switch
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Verify routing stays on speaker and that we don't enter an infinite loop of sending
        // SPEAKER_OFF messages
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        // Verify an anomaly report was generated to ensure the code path was triggered
        verify(mAnomalyReporterAdapter, timeout(TEST_TIMEOUT)).reportAnomaly(any(), any());
    }

    @Test
    @SmallTest
    public void testSwitchBetweenBtScoDevices_DoesNotDisconnectAudio() {
        Log.i("tomsLog", "test start");
        // 1. Setup: 2 BT devices
        // -- bt device 1 setup
        final String btAddress1 = "00:00:00:00:00:01";
        final BluetoothDevice bluetoothDevice1 = makeBluetoothDevice(btAddress1);
        final AudioDeviceInfo bluetoothDeviceInfo1 = mock(AudioDeviceInfo.class);
        when(bluetoothDeviceInfo1.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(bluetoothDeviceInfo1.getAddress()).thenReturn(btAddress1);
        // -- bt device 2 setup
        final String btAddress2 = "00:00:00:00:00:02";
        final BluetoothDevice bluetoothDevice2 = makeBluetoothDevice(btAddress2);
        final AudioDeviceInfo bluetoothDeviceInfo2 = mock(AudioDeviceInfo.class);
        when(bluetoothDeviceInfo2.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(bluetoothDeviceInfo2.getAddress()).thenReturn(btAddress2);

        // We need to use the real AudioRoute constructor to test the fix logic within it.
        mController.setAudioRouteFactory(new AudioRoute.Factory());

        // Mock AudioManager to return both devices
        when(mAudioManager.getAvailableCommunicationDevices()).thenReturn(
                List.of(bluetoothDeviceInfo1, bluetoothDeviceInfo2));

        // 2. Initial State: Initialize the controller, set it to an active call state,
        // and make it aware of both BT devices.
        mController.initialize();
        mController.setActive(true); // Simulate an active call for routing logic to engage.

        // Add both bluetooth devices using the correct SCO type.
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                bluetoothDevice1);
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                bluetoothDevice2);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Switch to the first BT device to establish a baseline state.
        mController.sendMessageWithSessionInfo(USER_SWITCH_BLUETOOTH, 0, btAddress1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // 3. Action: Trigger a user-initiated switch to the second BT device.
        mController.sendMessageWithSessionInfo(USER_SWITCH_BLUETOOTH, 0, btAddress2);
        mController.setLastScoDisconnectedDevice(bluetoothDevice1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // 4. Verification:
        // Verify that the generic disconnectSco() is NEVER called during the switch.
        // This confirms the fix in AudioRoute.java is working as intended.
        verify(mBluetoothDeviceManager, never()).disconnectSco();

        // Verify that we connect audio to the NEW device
        verify(mBluetoothDeviceManager, timeout(TEST_TIMEOUT))
                .connectAudio(eq(bluetoothDevice2), eq(AudioRoute.TYPE_BLUETOOTH_SCO),
                        anyBoolean());
    }

    @Test
    @SmallTest
    public void testClearCommunicationDeviceAtEndOfCallOnScoDisconnected() {
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
        // Emulate behavior of BT stack signaling SCO audio disconnected
        mController.getPendingAudioRoute().setCommunicationDeviceType(AudioRoute.TYPE_INVALID);
        AudioDeviceInfo mockBtDeviceInfo = mock(AudioDeviceInfo.class);
        when(mockBtDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(mockBtDeviceInfo.getAddress()).thenReturn(BT_ADDRESS_1);
        mController.setCurrentCommunicationDevice(mockBtDeviceInfo);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, NO_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Verify that we still clear the communication device at the end of the call.
        verify(mAudioManager).clearCommunicationDevice();
    }

    @Test
    @SmallTest
    public void testClearCommunicationDeviceAtEndOfCall_WhenScoAlreadyDisconnected() {
        // This test verifies that when a call on a BT device ends, and the BT device
        // had already disconnected on its own, we still clear the communication device.
        // This is the scenario the fix in routeTo addresses, where shouldAvoidBtDisconnect
        // is overridden to false when moving to an inactive route.

        // 1. Setup: Start with an active call on a BT device.
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
        // Ensure the route is active.
        mController.setActive(true);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertTrue(mController.isActive());

        // 2. Simulate BT device disconnecting on its own before the call ends.
        // This is the key condition for the test.
        mController.setLastScoDisconnectedDevice(BLUETOOTH_DEVICE_1);

        // 3. Simulate the end of the call.
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, NO_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // 4. Verification: Ensure clearCommunicationDevice() is called.
        // Without the fix, shouldAvoidBtDisconnect would be true, and this would be skipped.
        verify(mAudioManager, timeout(TEST_TIMEOUT)).clearCommunicationDevice();
        assertFalse(mController.isActive());
    }

    @Test
    @SmallTest
    public void testSkipClearAndSetCommunicationDevice() {
        // Setup call as video call to allow baseline routing to speaker
        doReturn(true).when(mCall).isActiveFocus();
        doReturn(VideoProfile.STATE_TX_ENABLED).when(mCall).getVideoState();
        // Start routing on BT
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
        // Verify that we never cleared or set the communication device
        if (mIsScoManagedByAudio) {
            verify(mAudioManager).setCommunicationDevice(any(AudioDeviceInfo.class));
        }

        // Set speaker as the communication device
        AudioDeviceInfo mockSpeakerDeviceInfo = mock(AudioDeviceInfo.class);
        when(mockSpeakerDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
        mController.setCurrentCommunicationDevice(mockSpeakerDeviceInfo);
        // Simulate SCO disconnect from BluetoothStateReceiver
        mController.getPendingAudioRoute().setCommunicationDeviceType(AudioRoute.TYPE_INVALID);
        mController.sendMessageWithSessionInfo(SWITCH_BASELINE_ROUTE,
                INCLUDE_BLUETOOTH_IN_BASELINE, BT_ADDRESS_1);

        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER
                        | CallAudioState.ROUTE_BLUETOOTH, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        // Verify that there isn't any pending SPEAKER_ON msg
        assertTrue(mController.getPendingAudioRoute().getPendingMessages().isEmpty());
        // Verify that we never set the communication device; if SCO management is enabled, then
        // we will have set the communication device for SCO in the previous test steps
        verify(mAudioManager, times(mIsScoManagedByAudio ? 1 : 0)).setCommunicationDevice(
                any(AudioDeviceInfo.class));

        // Emulate audio fwk signaling SCO device is the communication device
        AudioDeviceInfo mockBtDeviceInfo = mock(AudioDeviceInfo.class);
        when(mockBtDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(mockBtDeviceInfo.getAddress()).thenReturn(BT_ADDRESS_1);
        mController.setCurrentCommunicationDevice(mockBtDeviceInfo);
        mController.setCurrentCommunicationDevice(mockBtDeviceInfo);
        mController.sendMessageWithSessionInfo(SWITCH_BLUETOOTH, 0, BT_ADDRESS_1);
        // Verify same steps as we did with speaker above
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER
                        | CallAudioState.ROUTE_BLUETOOTH, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
        // Verify that there isn't any pending BT_AUDIO_CONNECTED msg
        assertTrue(mController.getPendingAudioRoute().getPendingMessages().isEmpty());
        // Verify that we never set the communication device; if SCO management is enabled, then
        // we will have set the communication device for SCO in the previous test steps
        verify(mAudioManager, times(mIsScoManagedByAudio ? 1 : 0)).setCommunicationDevice(
                any(AudioDeviceInfo.class));
    }

    @SmallTest
    @Test
    public void preserveAudioRoutingOnRingingFocusSwitch() {
        verifyRouteUnchangedAfterFocusSwitch(RINGING_FOCUS, false /* setPreferredDevice */);
    }

    @SmallTest
    @Test
    public void preserveAudioRoutingOnActiveFocusSwitch() {
        verifyRouteUnchangedAfterFocusSwitch(ACTIVE_FOCUS, false /* setPreferredDevice */);
    }

    @SmallTest
    @Test
    public void preservePreferredDeviceRoutingOnRingingFocusSwitch() {
        verifyRouteUnchangedAfterFocusSwitch(RINGING_FOCUS, true /* setPreferredDevice */);
    }

    @SmallTest
    @Test
    public void preservePreferredDeviceRoutingOnActiveFocusSwitch() {
        verifyRouteUnchangedAfterFocusSwitch(ACTIVE_FOCUS, true /* setPreferredDevice */);
    }

    @Test
    @SmallTest
    public void testRouteToEarpieceOnNewCallDuringVideoCall() {
        // Setup: Initialize controller and simulate an active video call.
        doReturn(VideoProfile.STATE_BIDIRECTIONAL).when(mCall).getVideoState();
        doReturn(true).when(mCall).isActiveFocus();
        mController.initialize();
        mController.sendMessageWithSessionInfo(
                CallAudioRouteController.UPDATE_SYSTEM_AUDIO_ROUTE);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);

        // Verify initial state: Audio is routed to speaker for the video call.
        CallAudioState speakerState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(speakerState));

        // Simulate new call: A new audio-only call becomes the foreground call.
        Call newAudioCall = mock(Call.class);
        doReturn(VideoProfile.STATE_AUDIO_ONLY).when(newAudioCall).getVideoState();
        doReturn(CallAudioState.ROUTE_ALL).when(newAudioCall).getSupportedAudioRoutes();
        doReturn(newAudioCall).when(mCallAudioManager).getForegroundCall();
        doReturn(newAudioCall).when(mCallAudioManager).getPossiblyHeldForegroundCall();

        // Trigger route recalculation for the new foreground call.
        mController.sendMessageWithSessionInfo(
                CallAudioRouteController.UPDATE_SYSTEM_AUDIO_ROUTE);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        // Ensure that the route was pending by verifying that we never created an anomaly report.
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        verify(mAnomalyReporterAdapter, never()).reportAnomaly(any(UUID.class), anyString());

        // Verify final state: Audio is re-routed to earpiece for the new audio call.
        CallAudioState earpieceState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(earpieceState));
    }

    @SmallTest
    @Test
    public void testPreserveInactiveBtOnCommunicationDeviceUpdate() {
        // Setup bluetooth device connection in inactive routing state.
        mController.initialize();
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Mimic scenario when communication device is updated when the route is still inactive.
        AudioDeviceInfo mockHfpAudioDevice = mock(AudioDeviceInfo.class);
        when(mockHfpAudioDevice.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(mockHfpAudioDevice.getAddress()).thenReturn(BT_ADDRESS_1);
        AudioDeviceInfo mockEarpieceAudioDevice = mock(AudioDeviceInfo.class);
        when(mockHfpAudioDevice.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE);
        mController.setCurrentCommunicationDevice(mockEarpieceAudioDevice);
        mController.handleCommunicationDeviceChanged(AudioRoute.TYPE_EARPIECE,
                mockEarpieceAudioDevice, mockHfpAudioDevice);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Verify we never rerouted.
        assertEquals(AudioRoute.TYPE_BLUETOOTH_SCO, mController.getCurrentRoute().getType());
    }

    @SmallTest
    @Test
    public void testRerouteActiveBtOnCommunicationDeviceUpdate() {
        // Setup active BT device scenario when routing is active.
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
        // Mimic scenario when communication device is updated when the route is active.
        AudioDeviceInfo mockHfpAudioDevice = mock(AudioDeviceInfo.class);
        when(mockHfpAudioDevice.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(mockHfpAudioDevice.getAddress()).thenReturn(BT_ADDRESS_1);
        AudioDeviceInfo mockEarpieceAudioDevice = mock(AudioDeviceInfo.class);
        when(mockHfpAudioDevice.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE);
        mController.setCurrentCommunicationDevice(mockEarpieceAudioDevice);
        mController.handleCommunicationDeviceChanged(AudioRoute.TYPE_EARPIECE,
                mockEarpieceAudioDevice, mockHfpAudioDevice);
        // Verify we rerouted back to earpiece after SCO disconnected.
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @Test
    @SmallTest
    public void testClearPendingScoDisconnectWhenRouteDoesNotExist() {
        AudioDeviceInfo mockBtDevice = mock(AudioDeviceInfo.class);
        when(mockBtDevice.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(mockBtDevice.getAddress()).thenReturn(BT_ADDRESS_1);

        // Initialize controller and add a BT device
        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Route to BLUETOOTH_DEVICE_1
        mController.setCurrentCommunicationDevice(mockBtDevice);
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1);
        mController.sendMessageWithSessionInfo(BT_AUDIO_CONNECTED, 0, BLUETOOTH_DEVICE_1);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Add a pending message to clear; also note that this test setup never created the BT
        // route. We're simulating a situation where the route is removed (BT_DEVICE_REMOVED) before
        // the communication device is updated from SCO -> another device.
        mController.getPendingAudioRoute().addMessage(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1);
        assertTrue(mController.getPendingAudioRoute().getPendingMessages()
                .contains(new Pair<>(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1)));

        // First, make the device inactive.
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_GONE,
                AudioRoute.TYPE_BLUETOOTH_SCO);
        // Now remove the device from tracking.
        mController.sendMessageWithSessionInfo(BT_DEVICE_REMOVED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Verify that the current route is still the BT device
        assertEquals(AudioRoute.TYPE_BLUETOOTH_SCO,
                mController.getCurrentRoute().getType());

        // Call handleCommunicationDeviceChanged: SCO -> earpiece
        mController.handleCommunicationDeviceChanged(AudioRoute.TYPE_EARPIECE,
                mEarpieceDeviceInfo, mockBtDevice);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Verify the message is cleared despite the route being removed from tracking, and verify
        // audio routed to earpiece.
        assertFalse(mController.getPendingAudioRoute().getPendingMessages()
                .contains(new Pair<>(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1)));
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER,
                null, new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @Test
    @SmallTest
    public void testCommunicationDeviceChangedWhileInactiveWithOngoingCall() {
        // Mock hasOngoingCalls to return true
        doReturn(true).when(mCallsManager).hasOngoingCalls();

        AudioDeviceInfo mockBtDevice = mock(AudioDeviceInfo.class);
        when(mockBtDevice.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(mockBtDevice.getAddress()).thenReturn(BT_ADDRESS_1);

        // Mock hasOngoingCalls to return true
        doReturn(true).when(mCallsManager).hasOngoingCalls();

        // Initialize controller and add a BT device
        mController.initialize();
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Route to BLUETOOTH_DEVICE_1, but keep it inactive
        mController.setCurrentCommunicationDevice(mockBtDevice);
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Add a pending message to clear
        mController.getPendingAudioRoute().addMessage(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1);
        assertTrue(mController.getPendingAudioRoute().getPendingMessages()
                .contains(new Pair<>(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1)));

        // Mock hasOngoingCalls to return true
        doReturn(true).when(mCallsManager).hasOngoingCalls();

        // Remove the device from tracking.
        mController.sendMessageWithSessionInfo(BT_DEVICE_REMOVED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Call handleCommunicationDeviceChanged: SCO -> earpiece
        mController.handleCommunicationDeviceChanged(AudioRoute.TYPE_EARPIECE,
                mEarpieceDeviceInfo, mockBtDevice);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify the message is cleared because we didn't skip (due to ongoing call)
        assertFalse(mController.getPendingAudioRoute().getPendingMessages()
                .contains(new Pair<>(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1)));
    }

    @Test
    @SmallTest
    public void testCommunicationDeviceChangedWhileInactiveWithNoOngoingCallButPendingRoute() {
        // Mock hasOngoingCalls to return false
        doReturn(false).when(mCallsManager).hasOngoingCalls();
        AudioDeviceInfo mockBtDevice = mock(AudioDeviceInfo.class);
        when(mockBtDevice.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(mockBtDevice.getAddress()).thenReturn(BT_ADDRESS_1);

        // Initialize controller and add a BT device
        mController.initialize();
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Route to BLUETOOTH_DEVICE_1, but keep it inactive
        mController.setCurrentCommunicationDevice(mockBtDevice);
        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT,
                AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Add a pending message to clear
        mController.getPendingAudioRoute().addMessage(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1);
        assertTrue(mController.getPendingAudioRoute().getPendingMessages()
                .contains(new Pair<>(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1)));

        // Remove the device from tracking.
        mController.sendMessageWithSessionInfo(BT_DEVICE_REMOVED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Call handleCommunicationDeviceChanged: SCO -> earpiece
        mController.handleCommunicationDeviceChanged(AudioRoute.TYPE_EARPIECE,
                mEarpieceDeviceInfo, mockBtDevice);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify the message is cleared because we didn't skip (due to pending route transition)
        assertFalse(mController.getPendingAudioRoute().getPendingMessages()
                .contains(new Pair<>(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1)));
    }

    @Test
    @SmallTest
    public void testSwitchToBtOnCommunicationDeviceUpdate() {
        // This test verifies that when the audio framework reports a communication device change
        // to a Bluetooth device, the controller correctly queues a SWITCH_BLUETOOTH message
        // and updates the audio state. This covers the change from a direct call to a message.

        // 1. Setup: Initialize, set to active call state, and add a BT device.
        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // 2. Setup Mocks: Create mock AudioDeviceInfo for the initial (earpiece) and new (BT)
        // communication devices.
        AudioDeviceInfo mockEarpieceDevice = mock(AudioDeviceInfo.class);
        when(mockEarpieceDevice.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE);

        AudioDeviceInfo mockBtDevice = mock(AudioDeviceInfo.class);
        when(mockBtDevice.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(mockBtDevice.getAddress()).thenReturn(BT_ADDRESS_1);

        // 3. Initial State: The current route is earpiece.
        mController.setCurrentCommunicationDevice(mockEarpieceDevice);
        assertEquals(AudioRoute.TYPE_EARPIECE, mController.getCurrentRoute().getType());

        // 4. Action: Trigger the communication device change to the BT device.
        mController.handleCommunicationDeviceChanged(AudioRoute.TYPE_BLUETOOTH_SCO,
                mockBtDevice, mockEarpieceDevice);

        // 5. Verification: The controller should process the SWITCH_BLUETOOTH and
        // BT_AUDIO_CONNECTED messages, resulting in a route change to the BT device.
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @Test
    @SmallTest
    public void testSetCommunicationDeviceOnActiveFocus_SpeakerWhenDeviceAlreadySet() {
        // This test verifies that when moving to active routing (i.e. at the start of a call),
        // AudioManager#setCommunicationDevice is always called, even if the audio framework
        // already reports that device as the current one. This is necessary because the previous
        // audio focus owner may have cleared the communication device.
        // It also verifies that no SPEAKER_ON message is pended in this scenario,
        // since the route is already correct.

        // Make the call a video call so it defaults to speaker.
        doReturn(VideoProfile.STATE_BIDIRECTIONAL).when(mCall).getVideoState();
        doReturn(true).when(mCall).isActiveFocus();
        AudioDeviceInfo mockSpeakerDeviceInfo = mock(AudioDeviceInfo.class);
        when(mockSpeakerDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);

        mController.initialize();
        // Set the speaker as the current communication device before the call starts.
        mController.setCurrentCommunicationDevice(mockSpeakerDeviceInfo);
        mController.setActive(false);

        // Start the call by switching to active focus.
        mController.sendMessageWithSessionInfo(UPDATE_SYSTEM_AUDIO_ROUTE);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Verify setCommunicationDevice is still called because we are moving to active routing.
        verify(mAudioManager, timeout(TEST_TIMEOUT))
                .setCommunicationDevice(any(AudioDeviceInfo.class));
        // Verify that no SPEAKER_ON message is pending.
        PendingAudioRoute pendingRoute = mController.getPendingAudioRoute();
        assertTrue(pendingRoute.getPendingMessages().isEmpty());
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER,
                null, new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @Test
    @SmallTest
    public void testSetCommunicationDeviceOnActiveFocus_BtWhenDeviceAlreadySet() {
        // This test verifies that when moving to active routing (i.e. at the start of a call),
        // AudioManager#setCommunicationDevice is always called for a BT device, even if the audio
        // framework already reports that device as the current one.
        // It also verifies that no BT_AUDIO_CONNECTED message is pended in this case.

        AudioDeviceInfo mockBtDeviceInfo = mock(AudioDeviceInfo.class);
        when(mockBtDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(mockBtDeviceInfo.getAddress()).thenReturn(BT_ADDRESS_1);
        mController.initialize();
        // Set the BT device as the current communication device before the call starts.
        mController.setCurrentCommunicationDevice(mockBtDeviceInfo);
        mController.setActive(false);

        // Add the BT device.
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        mController.updateActiveBluetoothDevice(
                new Pair<>(AudioRoute.TYPE_BLUETOOTH_SCO, BT_ADDRESS_1));
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Start the call by switching to active focus.
        mController.sendMessageWithSessionInfo(UPDATE_SYSTEM_AUDIO_ROUTE);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Verify setCommunicationDevice is still called because we are moving to active routing.
        if (mIsScoManagedByAudio) {
            verify(mAudioManager, timeout(TEST_TIMEOUT))
                    .setCommunicationDevice(any(AudioDeviceInfo.class));
        } else {
            verify(mBluetoothDeviceManager, timeout(TEST_TIMEOUT))
                    .connectAudio(BLUETOOTH_DEVICE_1, AudioRoute.TYPE_BLUETOOTH_SCO,
                            mIsScoManagedByAudio);
        }
        // Verify that no BT_AUDIO_CONNECTED message is pending.
        PendingAudioRoute pendingRoute = mController.getPendingAudioRoute();
        assertTrue(pendingRoute.getPendingMessages().isEmpty());
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @Test
    @SmallTest
    public void testMaybeClearPendingMessage_handlesNullInSet() {
        // This test ensures that maybeClearPendingMessage does not throw a NullPointerException
        // if the pending messages set unexpectedly contains a null value.

        // 1. Setup: Initialize, set active, and add a BT device.
        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // 2. Action: Switch to a non-BT route to trigger the correct path in
        // maybeClearPendingMessage. This sets the pending route to Speaker.
        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertTrue(mController.isPending());

        // 3. Manually add a null to the pending messages set to simulate the error condition.
        // Also add a valid message that the method will attempt to clear.
        PendingAudioRoute pendingRoute = mController.getPendingAudioRoute();
        // The cast is a hack to modify the internal set for this test.
        ((Set<Pair<Integer, String>>) pendingRoute.getPendingMessages()).add(null);
        pendingRoute.addMessage(BT_AUDIO_CONNECTED, BLUETOOTH_DEVICE_1.getAddress());

        // 4. Trigger another route change, which will call maybeClearPendingMessage again
        // with the modified pending message set.
        mController.sendMessageWithSessionInfo(USER_SWITCH_EARPIECE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // 5. Verification: The test passes if no NullPointerException is thrown.
        // We can also verify that the valid message was cleared and the null was handled.
        Set<Pair<Integer, String>> remainingMessages = pendingRoute.getPendingMessages();
        assertFalse(remainingMessages.contains(
                new Pair<>(BT_AUDIO_CONNECTED, BLUETOOTH_DEVICE_1.getAddress())));
        // The null should have been ignored and might still be there, which is fine.
    }

    @SmallTest
    @Test
    public void testBluetoothDeviceRemoveNoRerouteWithPendingRouteChange() {
        // Setup active BT device scenario when routing is active.
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);
        // Mimic a scenario where the user requests to switch to speaker but we're still pending
        // the audio fwk communication device signal.
        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        // Then signal a disconnect for the BT device while the route is still pending.
        mController.sendMessageWithSessionInfo(BT_DEVICE_REMOVED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        // Verify that we never rerouted and the pending audio route is still the speaker
        assertEquals(AudioRoute.TYPE_SPEAKER, mController.getCurrentOrPendingRoute().getType());
    }

    @Test
    @SmallTest
    public void testClearPendingBtConnectedMessageOnSwitchToNonBt() {
        // This test verifies that if a route change to a BT device is pending (i.e., waiting for
        // BT_AUDIO_CONNECTED), and a new route change to a non-BT device (like speaker) is
        // requested, the original pending BT_AUDIO_CONNECTED message is correctly cleared.

        // 1. Setup: Initialize, set active, and add a BT device.
        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // 2. Action: Initiate a switch to the BT device. This will create a pending route
        // waiting for BT_AUDIO_CONNECTED.
        mController.sendMessageWithSessionInfo(USER_SWITCH_BLUETOOTH, 0, BT_ADDRESS_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // 3. Verification: Check that the controller is in a pending state, waiting for the BT
        // connection.
        assertTrue(mController.isPending());
        PendingAudioRoute pendingRoute = mController.getPendingAudioRoute();
        assertTrue("Controller should be pending BT_AUDIO_CONNECTED",
                pendingRoute.getPendingMessages().contains(
                        new Pair<>(BT_AUDIO_CONNECTED, BT_ADDRESS_1)));
        assertEquals(AudioRoute.TYPE_BLUETOOTH_SCO, pendingRoute.getDestRoute().getType());

        // Add another pending message to verify iteration works correctly.
        String anotherAddress = "00:00:00:00:00:02";
        pendingRoute.addMessage(BT_AUDIO_CONNECTED, anotherAddress);
        assertTrue("Controller should also be pending BT_AUDIO_CONNECTED for second device",
                pendingRoute.getPendingMessages().contains(
                        new Pair<>(BT_AUDIO_CONNECTED, anotherAddress)));

        // 4. Action: Before the BT connection completes, initiate a switch to the speaker.
        // This triggers the maybeClearPendingMessage() logic that was fixed.
        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // 5. Verification: The destination route should now be speaker, and the old pending
        // BT_AUDIO_CONNECTED message should be gone. The new pending message should be SPEAKER_ON.
        assertEquals("Destination route should be updated to SPEAKER",
                AudioRoute.TYPE_SPEAKER, pendingRoute.getDestRoute().getType());
        assertFalse("Pending BT_AUDIO_CONNECTED message should be cleared",
                pendingRoute.getPendingMessages().contains(
                        new Pair<>(BT_AUDIO_CONNECTED, BT_ADDRESS_1)));
        assertFalse("Pending BT_AUDIO_CONNECTED message for second device should be cleared",
                pendingRoute.getPendingMessages().contains(
                        new Pair<>(BT_AUDIO_CONNECTED, anotherAddress)));
        assertTrue("Controller should now be pending SPEAKER_ON",
                pendingRoute.getPendingMessages().contains(new Pair<>(SPEAKER_ON, null)));
    }

    @Test
    @SmallTest
    @EnableFlags(Flags.FLAG_BLE_HEARING_AID_DEVICE)
    public void testBleHearingAidSupport_Included() {
        // Reinitialize the controller to ensure changes take place due to the enabling of the flag
        mController = new CallAudioRouteController.Factory().create(mContext, mCallsManager,
                mAudioRouteFactory, mWiredHeadsetManager,mBluetoothRouteManager,
                mockStatusBarNotifier, mFeatureFlags,
                mMockTelecomMetricsController, mRingtonePlayer, mAnomalyReporterAdapter);
        assertTrue(BT_AUDIO_DEVICE_INFO_TYPES.contains(AudioDeviceInfo.TYPE_BLE_HEARING_AID));
        assertNotNull(DEVICE_INFO_TYPE_TO_AUDIO_ROUTE_TYPE
                .get(AudioDeviceInfo.TYPE_BLE_HEARING_AID));
        List<Integer> bluetoothLeDeviceInfoTypes = AUDIO_ROUTE_TYPE_TO_DEVICE_INFO_TYPE
                .get(AudioRoute.TYPE_BLUETOOTH_LE);
        assertTrue(bluetoothLeDeviceInfoTypes.contains(AudioDeviceInfo.TYPE_BLE_HEARING_AID));
    }

    @Test
    @SmallTest
    @DisableFlags(Flags.FLAG_BLE_HEARING_AID_DEVICE)
    public void testBleHearingAidSupport_NotIncluded() {
        // Reinitialize the controller to ensure changes take place due to the disabling of the flag
        mController = new CallAudioRouteController.Factory().create(mContext, mCallsManager,
                mAudioRouteFactory, mWiredHeadsetManager, mBluetoothRouteManager,
                mockStatusBarNotifier, mFeatureFlags,
                mMockTelecomMetricsController, mRingtonePlayer, mAnomalyReporterAdapter);
        assertFalse(BT_AUDIO_DEVICE_INFO_TYPES.contains(AudioDeviceInfo.TYPE_BLE_HEARING_AID));
        assertNull(DEVICE_INFO_TYPE_TO_AUDIO_ROUTE_TYPE.get(AudioDeviceInfo.TYPE_BLE_HEARING_AID));
        List<Integer> bluetoothLeDeviceInfoTypes = AUDIO_ROUTE_TYPE_TO_DEVICE_INFO_TYPE
                .get(AudioRoute.TYPE_BLUETOOTH_LE);
        assertFalse(bluetoothLeDeviceInfoTypes.contains(AudioDeviceInfo.TYPE_BLE_HEARING_AID));
    }

    @Test
    @SmallTest
    public void testHearingAidPair_AddMainDeviceTwice() {
        // Connect the first HA device (creates route)
        mController.initialize();
        mController.setActive(true);
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Connect the second HA device (tracks as pair)
        when(mBluetoothAdapter.getActiveDevices(android.bluetooth.BluetoothProfile.HEARING_AID))
                .thenReturn(List.of(BLUETOOTH_DEVICE_1, HEARING_AID_PAIR_DEVICE));
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                HEARING_AID_PAIR_DEVICE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        AudioRoute hearingAidRoute = mController.getBluetoothRoute(
                AudioRoute.TYPE_BLUETOOTH_HA, BT_ADDRESS_1);
        assertEquals(HEARING_AID_PAIR_ADDRESS, hearingAidRoute.getBluetoothHaPairDevice()
                .getAddress());

        // Connect the first HA device AGAIN (simulating the bug)
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify that the pair device is STILL the second device and NOT the first one.
        assertEquals(HEARING_AID_PAIR_ADDRESS, hearingAidRoute.getBluetoothHaPairDevice()
                .getAddress());
    }

    private void verifyRouteUnchangedAfterFocusSwitch(int focusType, boolean setPreferredDevice) {
        mController.initialize();
        // Switch to speaker before switching to ringing focus
        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        int routeToVerify = CallAudioState.ROUTE_SPEAKER;
        if (setPreferredDevice) {
            // Set the preferred device to earpiece.
            mController.setPreferredDeviceRoute(mEarpieceRoute);
            routeToVerify = CallAudioState.ROUTE_EARPIECE;
        }
        // Verify that route isn't changed
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, focusType, 0);
        CallAudioState expectedState = new CallAudioState(false, routeToVerify,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    private void verifyConnectBluetoothDevice(int audioType) {
        mController.initialize();
        mController.setActive(true);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, audioType, BLUETOOTH_DEVICE_1);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, null, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(BT_ACTIVE_DEVICE_PRESENT, audioType, BT_ADDRESS_1);

        if (audioType == AudioRoute.TYPE_BLUETOOTH_SCO && !mIsScoManagedByAudio) {
            verify(mBluetoothDeviceManager, timeout(TEST_TIMEOUT))
                    .connectAudio(BLUETOOTH_DEVICE_1, AudioRoute.TYPE_BLUETOOTH_SCO,
                            mIsScoManagedByAudio);
        } else {
            verify(mAudioManager, timeout(TEST_TIMEOUT))
                    .setCommunicationDevice(nullable(AudioDeviceInfo.class));
        }

        setCommunicationDeviceToScoAndConnect(BLUETOOTH_DEVICE_1);

        expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Test hearing aid pair and ensure second device isn't added as a route
        if (audioType == AudioRoute.TYPE_BLUETOOTH_HA) {
            BluetoothDevice hearingAidDevice2 = makeBluetoothDevice(HEARING_AID_PAIR_ADDRESS);
            mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, audioType, hearingAidDevice2);
            waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
            AudioRoute hearingAidRoute = mController.getBluetoothRoute(
                    AudioRoute.TYPE_BLUETOOTH_HA, HEARING_AID_PAIR_ADDRESS);
            // A new route will not be added. Instead, the existing route will be updated to
            // track the new hearing aid pair. Verify the details from the existing route.
            assertEquals(BT_ADDRESS_1, hearingAidRoute.getBluetoothAddress());
            assertEquals(HEARING_AID_PAIR_ADDRESS, hearingAidRoute.getBluetoothHaPairDevice()
                    .getAddress());
        }
    }

    private void setCommunicationDeviceToScoAndConnect(BluetoothDevice device) {
        AudioDeviceInfo btDeviceInfo = mock(AudioDeviceInfo.class);
        when(btDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BLUETOOTH_SCO);
        when(btDeviceInfo.getAddress()).thenReturn(device.getAddress());
        mController.setCurrentCommunicationDevice(btDeviceInfo);
        mController.sendMessageWithSessionInfo(BT_AUDIO_CONNECTED, 0, device);
    }

    private void verifyDisconnectBluetoothDevice(int audioType) {
        mController.sendMessageWithSessionInfo(BT_DEVICE_REMOVED, audioType, BLUETOOTH_DEVICE_1);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        // Ensure both hearing aid pairs are removed
        if (audioType == AudioRoute.TYPE_BLUETOOTH_HA) {
            BluetoothDevice hearingAidDevice2 = makeBluetoothDevice(HEARING_AID_PAIR_ADDRESS);
            mController.sendMessageWithSessionInfo(BT_DEVICE_REMOVED, audioType, hearingAidDevice2);
        }
        if (audioType == AudioRoute.TYPE_BLUETOOTH_SCO && !mIsScoManagedByAudio) {
            verify(mBluetoothDeviceManager, timeout(TEST_TIMEOUT)).disconnectSco();
        } else {
            verify(mAudioManager, timeout(TEST_TIMEOUT).times(2))
                    .setCommunicationDevice(any(AudioDeviceInfo.class));
            // Don't use a timeout here because that will cause the test to pause for a long
            // period of time to verify; the previous verify has a timeout on it, so it will
            // have already waited for any AudioManager invocations to take place.  Any
            // potential clear would have happened by now.
            verify(mAudioManager, never()).clearCommunicationDevice();
        }
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    private void verifyMaybeDefaultSpeakerOnDisconnectWiredHeadset(int expectedAudioType, boolean includeUserSwitch) {
        // Ensure audio is routed to speaker initially
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Then simulate wired headset being connected after speaker was initially the audio route
        mController.sendMessageWithSessionInfo(CONNECT_WIRED_HEADSET);
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_WIRED_HEADSET,
                CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        // Emulate scenario with user turning on/off speaker. This is to verify that when the user
        // switches off speaker that we don't auto route back to speaker when the wired headset
        // disconnects.
        if (includeUserSwitch) {
            // Verify speaker turned on from USER_SWITCH_SPEAKER
            mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
            mController.sendMessageWithSessionInfo(SPEAKER_ON);
            waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
            expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                    CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                    new HashSet<>());
            verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                    any(CallAudioState.class), eq(expectedState));

            // Verify speaker turned off from turning off speaker
            mController.sendMessageWithSessionInfo(USER_SWITCH_BASELINE_ROUTE,
                    INCLUDE_BLUETOOTH_IN_BASELINE);
            mController.sendMessageWithSessionInfo(SPEAKER_OFF);
            waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
            expectedState = new CallAudioState(false, CallAudioState.ROUTE_WIRED_HEADSET,
                    CallAudioState.ROUTE_WIRED_HEADSET | CallAudioState.ROUTE_SPEAKER, null,
                    new HashSet<>());
            verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                    any(CallAudioState.class), eq(expectedState));
        }

        // Verify that we route back into speaker once the wired headset disconnects
        mController.sendMessageWithSessionInfo(DISCONNECT_WIRED_HEADSET);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        expectedState = new CallAudioState(false, expectedAudioType,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    private void waitForRouteActiveStateAndVerify(boolean expectActive) {
        try {
            if (expectActive) {
                mController.getAudioActiveCompleteLatch().await(TEST_TIMEOUT * 2,
                        TimeUnit.MILLISECONDS);
            } else {
                mController.getAudioOperationsCompleteLatch().await(TEST_TIMEOUT * 2,
                        TimeUnit.MILLISECONDS);
            }
        } catch (Exception e) {
            // Catch timeout exception and allow failure below.
        } finally {
            assertEquals(mController.isActive(), expectActive);
        }
    }

    private void setUpPreferredDeviceMocks() {
        AudioProductStrategy s = mock(AudioProductStrategy.class);
        when(s.supportsAudioAttributes(any(AudioAttributes.class))).thenReturn(true);
        AudioDeviceAttributes deviceAttr = mock(AudioDeviceAttributes.class);
        when(mAudioManager.getPreferredDeviceForStrategy(any(AudioProductStrategy.class)))
                .thenReturn(deviceAttr);
        when(deviceAttr.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE);
    }

    private void verifyConnectDisconnectDock(boolean connectDock) {
        mController.initialize();
        mController.setActive(true);
        if (connectDock) {
            mController.sendMessageWithSessionInfo(CONNECT_DOCK);
        } else {
            mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
            mController.sendMessageWithSessionInfo(SPEAKER_ON);
        }
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        mController.sendMessageWithSessionInfo(DISCONNECT_DOCK);
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        expectedState = new CallAudioState(false, CallAudioState.ROUTE_EARPIECE,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT).atLeastOnce()).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    public static BluetoothDevice makeBluetoothDevice(String address) {
        Parcel p1 = Parcel.obtain();
        p1.writeString(address);
        p1.setDataPosition(0);
        BluetoothDevice device = BluetoothDevice.CREATOR.createFromParcel(p1);
        p1.recycle();
        return device;
    }

    @Test
    public void testCrsCall_IgnoresWiredHeadsetConnection() {
        turnOffShouldControlCrsWithParameters();
        mController.initialize();
        mController.sendMessageWithSessionInfo(CONNECT_WIRED_HEADSET);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        verify(mCallsManager, never()).onCallAudioStateChanged(any(), any());
    }

    @Test
    public void testCrsCall_IgnoresBluetoothConnection() {
        turnOffShouldControlCrsWithParameters();
        mController.initialize();
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        verify(mCallsManager, never()).onCallAudioStateChanged(any(), any());
    }

    @Test
    public void testCrsCall_IgnoresUserSwitchToBluetooth() {
        turnOffShouldControlCrsWithParameters();
        mController.initialize();
        // Add the device so that the switch would otherwise work
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        mController.sendMessageWithSessionInfo(USER_SWITCH_BLUETOOTH, 0,
                BLUETOOTH_DEVICE_1.getAddress());
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mCallsManager, never()).onCallAudioStateChanged(any(), any());
    }

    @SmallTest
    @Test
    public void testVideoCallRoutesToSpeakerOnActiveFocus() {
        doReturn(true).when(mCall).isActiveFocus();
        doReturn(VideoProfile.STATE_BIDIRECTIONAL).when(mCall).getVideoState();
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);

        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        assertEquals(AudioRoute.TYPE_SPEAKER, mController.getCurrentOrPendingRoute().getType());
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_SPEAKER,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_SPEAKER, null,
                new HashSet<>());
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));
    }

    @SmallTest
    @Test
    public void testAudioCallDoesNotRouteToSpeakerOnActiveFocus() {
        doReturn(true).when(mCall).isActiveFocus();
        doReturn(VideoProfile.STATE_AUDIO_ONLY).when(mCall).getVideoState();
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);

        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        assertEquals(AudioRoute.TYPE_EARPIECE, mController.getCurrentOrPendingRoute().getType());
    }

    @SmallTest
    @Test
    public void testVideoCallDoesNotRouteToSpeakerIfAlreadyProcessedActiveFocus() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags
                .vtActiveFocusAudioRoute()).thenReturn(false);
        doReturn(true).when(mCall).isActiveFocus();
        doReturn(VideoProfile.STATE_BIDIRECTIONAL).when(mCall).getVideoState();
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);

        // First active focus switch - should route to speaker
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertEquals(AudioRoute.TYPE_SPEAKER, mController.getCurrentOrPendingRoute().getType());

        // Switch back to earpiece manually
        mController.sendMessageWithSessionInfo(USER_SWITCH_EARPIECE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertEquals(AudioRoute.TYPE_EARPIECE, mController.getCurrentOrPendingRoute().getType());

        // Second active focus switch - should NOT route to speaker
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertEquals(AudioRoute.TYPE_EARPIECE, mController.getCurrentOrPendingRoute().getType());
    }

    @SmallTest
    @Test
    public void testVideoCallDoesRouteToSpeakerIfAlreadyProcessedActiveFocus() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags
                .vtActiveFocusAudioRoute()).thenReturn(true);
        doReturn(true).when(mCall).isActiveFocus();
        doReturn(VideoProfile.STATE_BIDIRECTIONAL).when(mCall).getVideoState();
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);

        // First active focus switch - should route to speaker
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertEquals(AudioRoute.TYPE_SPEAKER, mController.getCurrentOrPendingRoute().getType());

        // Switch back to earpiece manually
        mController.sendMessageWithSessionInfo(SWITCH_EARPIECE);
        mController.sendMessageWithSessionInfo(SPEAKER_OFF);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertEquals(AudioRoute.TYPE_EARPIECE, mController.getCurrentOrPendingRoute().getType());

        // Second active focus switch - should NOT route to speaker
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertEquals(AudioRoute.TYPE_SPEAKER, mController.getCurrentOrPendingRoute().getType());
    }

    @SmallTest
    @Test
    public void testVideoCallDoesNotRouteToSpeakerIfUserRequested() {
        doReturn(true).when(mCall).isActiveFocus();
        doReturn(VideoProfile.STATE_BIDIRECTIONAL).when(mCall).getVideoState();
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);

        // User requests earpiece BEFORE active focus
        mController.sendMessageWithSessionInfo(USER_SWITCH_EARPIECE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Should remain on earpiece
        assertEquals(AudioRoute.TYPE_EARPIECE, mController.getCurrentOrPendingRoute().getType());
    }

    @SmallTest
    @Test
    public void testVideoCallPreservesUserEarpieceRouteOnSystemUpdate() {
        doReturn(true).when(mCall).isActiveFocus();
        doReturn(VideoProfile.STATE_BIDIRECTIONAL).when(mCall).getVideoState();
        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);

        // User requests earpiece
        mController.sendMessageWithSessionInfo(USER_SWITCH_EARPIECE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertEquals(AudioRoute.TYPE_EARPIECE, mController.getCurrentOrPendingRoute().getType());

        // System triggers audio route update (e.g., when a second call is disconnected)
        mController.sendMessageWithSessionInfo(UPDATE_SYSTEM_AUDIO_ROUTE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Should preserve user-selected earpiece route
        assertEquals(AudioRoute.TYPE_EARPIECE, mController.getCurrentOrPendingRoute().getType());
    }

    @SmallTest
    @Test
    public void testRealityCheckSnapsToActualRoute() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioActualRoute())
                .thenReturn(true);
        mController.initialize();
        mController.setActive(true);
        // Initially on Earpiece
        assertEquals(mEarpieceRoute, mController.getCurrentRoute());

        // Switch to Speaker
        mController.sendMessageWithSessionInfo(SWITCH_SPEAKER);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        AudioDeviceInfo mockSpeakerDeviceInfo = mock(AudioDeviceInfo.class);
        when(mockSpeakerDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
        mController.setCurrentCommunicationDevice(mockSpeakerDeviceInfo);

        // Exit pending route to Speaker
        mController.getPendingAudioRoute().clearPendingMessages();
        mController.sendMessageWithSessionInfo(EXIT_PENDING_ROUTE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertEquals(mSpeakerRoute, mController.getCurrentRoute());

        // Now reality is Earpiece (e.g. external change or race)
        mController.setCurrentCommunicationDevice(mEarpieceDeviceInfo);

        // Trigger reality check via handleCommunicationDeviceChanged when not pending
        mController.handleCommunicationDeviceChanged(AudioRoute.TYPE_EARPIECE, mEarpieceDeviceInfo,
                null);

        // Verify it snapped back to Earpiece
        assertEquals(mEarpieceRoute, mController.getCurrentRoute());
        // Verify notification sent for Earpiece
        ArgumentCaptor<CallAudioState> stateCaptor = ArgumentCaptor.forClass(CallAudioState.class);
        verify(mCallsManager, atLeastOnce()).onCallAudioStateChanged(any(), stateCaptor.capture());
        assertEquals(CallAudioState.ROUTE_EARPIECE, stateCaptor.getValue().getRoute());
    }

    @SmallTest
    @Test
    public void testExitPendingRouteIgnoredWhenMessagesNotEmpty() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags
                .exitPendingRouteRace()).thenReturn(true);
        mController.initialize();
        mController.setActive(false);

        // Add BT device
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Queue UPDATE_SYSTEM_AUDIO_ROUTE and SWITCH_FOCUS
        mController.sendMessageWithSessionInfo(UPDATE_SYSTEM_AUDIO_ROUTE);
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);

        // Wait for handler to process all messages in queue
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // We should still be pending because we haven't sent BT_AUDIO_CONNECTED yet.
        assertTrue(mController.isPending());
        assertFalse(mController.getPendingAudioRoute().getPendingMessages().isEmpty());
        assertTrue(mController.getPendingAudioRoute().getPendingMessages().stream()
                .anyMatch(p -> p.first == BT_AUDIO_CONNECTED));

        // Now connect BT audio and verify we exit pending route
        setCommunicationDeviceToScoAndConnect(BLUETOOTH_DEVICE_1);
        CallAudioState expectedState = new CallAudioState(false, CallAudioState.ROUTE_BLUETOOTH,
                CallAudioState.ROUTE_EARPIECE | CallAudioState.ROUTE_BLUETOOTH
                        | CallAudioState.ROUTE_SPEAKER, BLUETOOTH_DEVICE_1, BLUETOOTH_DEVICES);
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), eq(expectedState));

        assertFalse(mController.isPending());
    }

    @SmallTest
    @Test
    public void testRealityCheckIgnoresNullCommunicationDevice() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioActualRoute())
                .thenReturn(true);
        mController.initialize();
        mController.setActive(true);
        // Initially on Earpiece
        assertEquals(mEarpieceRoute, mController.getCurrentRoute());

        // Switch to Speaker
        mController.sendMessageWithSessionInfo(SWITCH_SPEAKER);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        AudioDeviceInfo mockSpeakerDeviceInfo = mock(AudioDeviceInfo.class);
        when(mockSpeakerDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
        mController.setCurrentCommunicationDevice(mockSpeakerDeviceInfo);

        // Exit pending route to Speaker
        mController.getPendingAudioRoute().clearPendingMessages();
        mController.sendMessageWithSessionInfo(EXIT_PENDING_ROUTE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertEquals(mSpeakerRoute, mController.getCurrentRoute());

        // Now mock current communication device as null
        mController.setCurrentCommunicationDevice(null);

        // Trigger reality check via handleCommunicationDeviceChanged when not pending
        mController.handleCommunicationDeviceChanged(AudioRoute.TYPE_EARPIECE, null, null);

        // Verify it remains on Speaker and doesn't snap to DUMMY_ROUTE / TYPE_INVALID
        assertEquals(mSpeakerRoute, mController.getCurrentRoute());
    }

    @SmallTest
    @Test
    public void testRealityCheckIgnoresInvalidCommunicationDeviceType() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.callAudioActualRoute())
                .thenReturn(true);
        mController.initialize();
        mController.setActive(true);
        // Initially on Earpiece
        assertEquals(mEarpieceRoute, mController.getCurrentRoute());

        // Switch to Speaker
        mController.sendMessageWithSessionInfo(SWITCH_SPEAKER);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        AudioDeviceInfo mockSpeakerDeviceInfo = mock(AudioDeviceInfo.class);
        when(mockSpeakerDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
        mController.setCurrentCommunicationDevice(mockSpeakerDeviceInfo);

        // Exit pending route to Speaker
        mController.getPendingAudioRoute().clearPendingMessages();
        mController.sendMessageWithSessionInfo(EXIT_PENDING_ROUTE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertEquals(mSpeakerRoute, mController.getCurrentRoute());

        // Now mock current communication device with an invalid type
        AudioDeviceInfo mockInvalidDeviceInfo = mock(AudioDeviceInfo.class);
        when(mockInvalidDeviceInfo.getType()).thenReturn(AudioDeviceInfo.TYPE_UNKNOWN);
        mController.setCurrentCommunicationDevice(mockInvalidDeviceInfo);

        // Trigger reality check via handleCommunicationDeviceChanged when not pending
        mController.handleCommunicationDeviceChanged(AudioRoute.TYPE_INVALID,
                mockInvalidDeviceInfo, null);

        // Verify it remains on Speaker and doesn't snap to DUMMY_ROUTE / TYPE_INVALID
        assertEquals(mSpeakerRoute, mController.getCurrentRoute());
    }

    @Test
    @SmallTest
    public void testMultiAshaRoutingFix_FlagEnabled() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.multiAshaRoutingFix())
                .thenReturn(true);
        mController.initialize();
        mController.setActive(true);

        // 1. Add first HA pair (BLUETOOTH_DEVICE_1 and HEARING_AID_PAIR_DEVICE)
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                HEARING_AID_PAIR_DEVICE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        AudioRoute route1 = mController.getBluetoothRoute(
                AudioRoute.TYPE_BLUETOOTH_HA, BT_ADDRESS_1);
        assertNotNull(route1);
        assertEquals(HEARING_AID_PAIR_ADDRESS, route1.getBluetoothHaPairDevice().getAddress());

        // 2. Add second HA pair (different hiSyncId)
        BluetoothDevice hearingAidDevice3 = makeBluetoothDevice("00:00:00:00:00:03");
        BluetoothDevice hearingAidDevice4 = makeBluetoothDevice("00:00:00:00:00:04");
        when(mBluetoothHearingAid.getHiSyncId(eq(hearingAidDevice3))).thenReturn(67890L);
        when(mBluetoothHearingAid.getHiSyncId(eq(hearingAidDevice4))).thenReturn(67890L);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                hearingAidDevice3);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                hearingAidDevice4);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify that the first route is intact
        AudioRoute route1After = mController.getBluetoothRoute(
                AudioRoute.TYPE_BLUETOOTH_HA, BT_ADDRESS_1);
        assertNotNull(route1After);
        assertEquals(HEARING_AID_PAIR_ADDRESS, route1After.getBluetoothHaPairDevice().getAddress());

        // Verify that a separate second route is created for the second pair
        AudioRoute route2 = mController.getBluetoothRoute(
                AudioRoute.TYPE_BLUETOOTH_HA, "00:00:00:00:00:03");
        assertNotNull(route2);
        assertEquals("00:00:00:00:00:04", route2.getBluetoothHaPairDevice().getAddress());

        // Check they are distinct
        assertTrue(route1 != route2);
    }

    @Test
    @SmallTest
    public void testMultiAshaRoutingFix_HearingAidServiceNull_CreatesSeparateRoutes() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.multiAshaRoutingFix())
                .thenReturn(true);
        when(mBluetoothDeviceManager.getBluetoothHearingAid()).thenReturn(null);

        mController.initialize();
        mController.setActive(true);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                HEARING_AID_PAIR_DEVICE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Since service is null, it should not group them, so two separate routes should be created.
        AudioRoute route1 = mController.getBluetoothRoute(
                AudioRoute.TYPE_BLUETOOTH_HA, BT_ADDRESS_1);
        assertNotNull(route1);
        assertNull(route1.getBluetoothHaPairDevice());

        AudioRoute route2 = mController.getBluetoothRoute(
                AudioRoute.TYPE_BLUETOOTH_HA, HEARING_AID_PAIR_ADDRESS);
        assertNotNull(route2);
        assertNull(route2.getBluetoothHaPairDevice());
    }

    @Test
    @SmallTest
    public void testMultiAshaRoutingFix_InvalidHiSyncId_CreatesSeparateRoutes() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.multiAshaRoutingFix())
                .thenReturn(true);
        when(mBluetoothHearingAid.getHiSyncId(any(BluetoothDevice.class)))
                .thenReturn(BluetoothHearingAid.HI_SYNC_ID_INVALID);

        mController.initialize();
        mController.setActive(true);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                HEARING_AID_PAIR_DEVICE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Since sync ID is invalid, it should not group them, so two separate routes should be created.
        AudioRoute route1 = mController.getBluetoothRoute(
                AudioRoute.TYPE_BLUETOOTH_HA, BT_ADDRESS_1);
        assertNotNull(route1);
        assertNull(route1.getBluetoothHaPairDevice());

        AudioRoute route2 = mController.getBluetoothRoute(
                AudioRoute.TYPE_BLUETOOTH_HA, HEARING_AID_PAIR_ADDRESS);
        assertNotNull(route2);
        assertNull(route2.getBluetoothHaPairDevice());
    }

    @Test
    @SmallTest
    public void testMultiAshaRoutingFix_FlagDisabled_GroupsDevices() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.multiAshaRoutingFix())
                .thenReturn(false);

        mController.initialize();
        mController.setActive(true);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_HA,
                HEARING_AID_PAIR_DEVICE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // With the flag disabled, the old logic should still group them based on active devices.
        AudioRoute route1 = mController.getBluetoothRoute(
                AudioRoute.TYPE_BLUETOOTH_HA, BT_ADDRESS_1);
        assertNotNull(route1);
        assertEquals(HEARING_AID_PAIR_ADDRESS, route1.getBluetoothHaPairDevice().getAddress());
    }

    @Test
    @SmallTest
    public void testOverridePendingBtRoute_clearsDisconnectMessageForNonConnectedDevice() {
        mController.initialize();
        mController.sendMessageWithSessionInfo(SWITCH_FOCUS, ACTIVE_FOCUS, 0);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);
        assertTrue(mController.isActive());

        BluetoothDevice scoDevice2 = makeBluetoothDevice("00:00:00:00:00:03");
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                scoDevice2);
        BLUETOOTH_DEVICES.add(scoDevice2);

        // Start routing to BLUETOOTH_DEVICE_1
        mController.sendMessageWithSessionInfo(USER_SWITCH_BLUETOOTH, 0, BT_ADDRESS_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify we are pending for BLUETOOTH_DEVICE_1
        assertTrue(mController.isPending());
        assertEquals(BLUETOOTH_DEVICE_1.getAddress(),
                mController.getPendingAudioRoute().getDestRoute().getBluetoothAddress());

        // Override pending route to scoDevice2
        mController.sendMessageWithSessionInfo(USER_SWITCH_BLUETOOTH, 0, scoDevice2.getAddress());
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify we are now pending for scoDevice2
        assertTrue(mController.isPending());
        assertEquals(scoDevice2.getAddress(),
                mController.getPendingAudioRoute().getDestRoute().getBluetoothAddress());

        // Verify that BT_AUDIO_DISCONNECTED for BLUETOOTH_DEVICE_1 is NOT in pending messages
        // (because it was never connected, so we shouldn't wait for it)
        Set<Pair<Integer, String>> pendingMessages = mController.getPendingAudioRoute()
                .getPendingMessages();
        assertFalse(pendingMessages.contains(new Pair<>(BT_AUDIO_DISCONNECTED, BT_ADDRESS_1)));

        // Clean up
        BLUETOOTH_DEVICES.remove(scoDevice2);
    }

    private void turnOffShouldControlCrsWithParameters() {
        CrsAudioController mockCrsAudioController = mock(CrsAudioController.class);
        doReturn(mockCrsAudioController).when(mCallAudioManager).getCrsAudioController();
        doReturn(false).when(mockCrsAudioController).shouldControlCrsWithParameters();
        doReturn(true).when(mCallAudioManager).isCrsInCallMode();
    }

    @Test
    @SmallTest
    public void testPreventMultiHfpDisconnect_RouteRemoved_FlagEnabled() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.preventMultiHfpDisconnect())
                .thenReturn(true);

        // Connect first BT SCO device.
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);

        // Connect second BT SCO device.
        String scoDeviceAddress2 = "00:00:00:00:00:03";
        BluetoothDevice scoDevice2 = makeBluetoothDevice(scoDeviceAddress2);
        BLUETOOTH_DEVICES.add(scoDevice2);
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                scoDevice2);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Remove origin BT SCO device (BLUETOOTH_DEVICE_1) from mBluetoothRoutes
        mController.sendMessageWithSessionInfo(BT_DEVICE_REMOVED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify that BluetoothHeadset#disconnectAudio is not called for origin device because it
        // was already removed
        if (!mIsScoManagedByAudio) {
            verify(mBluetoothDeviceManager, never()).disconnectSco();
        }
        BLUETOOTH_DEVICES.remove(scoDevice2);
    }

    @Test
    @SmallTest
    public void testPreventMultiHfpDisconnect_RouteRemoved_FlagDisabled() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags.preventMultiHfpDisconnect())
                .thenReturn(false);

        // Connect first BT SCO device.
        verifyConnectBluetoothDevice(AudioRoute.TYPE_BLUETOOTH_SCO);

        // Connect second BT SCO device.
        String scoDeviceAddress2 = "00:00:00:00:00:03";
        BluetoothDevice scoDevice2 = makeBluetoothDevice(scoDeviceAddress2);
        BLUETOOTH_DEVICES.add(scoDevice2);
        mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED, AudioRoute.TYPE_BLUETOOTH_SCO,
                scoDevice2);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Remove origin BT SCO device (BLUETOOTH_DEVICE_1) from mBluetoothRoutes
        mController.sendMessageWithSessionInfo(BT_DEVICE_REMOVED, AudioRoute.TYPE_BLUETOOTH_SCO,
                BLUETOOTH_DEVICE_1);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify that BluetoothHeadset#disconnectAudio is called for origin device when flag is
        // disabled
        if (!mIsScoManagedByAudio) {
            verify(mBluetoothDeviceManager).disconnectSco();
        }
        BLUETOOTH_DEVICES.remove(scoDevice2);
    }

    @SmallTest
    @Test
    public void testRouteChangeToSameRouteIgnored() {
        mController.initialize();
        mController.setActive(true);
        // Switch to speaker
        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify onCallAudioStateChanged was called
        verify(mCallsManager, timeout(TEST_TIMEOUT)).onCallAudioStateChanged(
                any(CallAudioState.class), any(CallAudioState.class));
        // Verify it changed to speaker
        assertEquals(CallAudioState.ROUTE_SPEAKER, mController.getCurrentCallAudioState()
                .getRoute());

        // Switch to speaker again
        mController.sendMessageWithSessionInfo(USER_SWITCH_SPEAKER);
        mController.sendMessageWithSessionInfo(SPEAKER_ON);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Verify it is still speaker
        assertEquals(CallAudioState.ROUTE_SPEAKER, mController.getCurrentCallAudioState()
                .getRoute());
        // Verify onCallAudioStateChanged was NOT called again
        verify(mCallsManager, timeout(TEST_TIMEOUT).times(1)).onCallAudioStateChanged(
                any(CallAudioState.class), any(CallAudioState.class));
    }

    @SmallTest
    @Test
    public void testRestoreCallAudioRouteOnForegroundCallChanged() {
        if (!mIsScoManagedByAudio) {
            return;
        }
        Call call2 = mock(Call.class);
        when(mCallsManager.getForegroundCall()).thenReturn(mCall);
        when(mCallAudioManager.getPossiblyHeldForegroundCall()).thenReturn(mCall);

        mController.initialize();
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, mCall);
        mController.sendMessageWithSessionInfo(ON_CALL_ADDED, 0, call2);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        // Switch foreground call to call2
        when(mCallsManager.getForegroundCall()).thenReturn(call2);
        when(mCallAudioManager.getPossiblyHeldForegroundCall()).thenReturn(call2);
        mController.sendMessageWithSessionInfo(UPDATE_SYSTEM_AUDIO_ROUTE);
        waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

        verify(mCallsManager, atLeastOnce()).onCallAudioStateChanged(any(), any());
    }

    @SmallTest
    @Test
    public void testArbitraryBluetoothDevice_queriesBluetoothAdapterWhenActiveDeviceNull() {
        ExtendedMockito.when(com.android.internal.telecom.flags.Flags
                .queryBtAdapterForActiveDevice()).thenReturn(true);
        BluetoothDevice scoDevice2 = makeBluetoothDevice("00:00:00:00:00:03");
        BLUETOOTH_DEVICES.add(scoDevice2);
        try {
            mController.initialize();
            mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED,
                    AudioRoute.TYPE_BLUETOOTH_SCO, BLUETOOTH_DEVICE_1);
            mController.sendMessageWithSessionInfo(BT_DEVICE_ADDED,
                    AudioRoute.TYPE_BLUETOOTH_SCO, scoDevice2);

            when(mBluetoothAdapter.getActiveDevices(BluetoothProfile.HEADSET))
                    .thenReturn(List.of(BLUETOOTH_DEVICE_1));
            when(mBluetoothAdapter.getActiveDevices(BluetoothProfile.LE_AUDIO))
                    .thenReturn(List.of());
            when(mBluetoothAdapter.getActiveDevices(BluetoothProfile.HEARING_AID))
                    .thenReturn(List.of());

            mController.sendMessageWithSessionInfo(USER_SWITCH_BLUETOOTH, 0, (String) null);
            waitForHandlerAction(mController.getAdapterHandler(), TEST_TIMEOUT);

            assertEquals(BLUETOOTH_DEVICE_1.getAddress(),
                    mController.getCurrentOrPendingRoute().getBluetoothAddress());
        } finally {
            BLUETOOTH_DEVICES.remove(scoDevice2);
        }
    }
}
