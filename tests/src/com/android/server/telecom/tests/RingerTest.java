/*
 * Copyright (C) 2017 The Android Open Source Project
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

import static android.os.VibrationEffect.EFFECT_CLICK;
import static android.provider.Settings.Global.ZEN_MODE_IMPORTANT_INTERRUPTIONS;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.Resources;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.media.VolumeShaper;
import android.media.audio.Flags;
import android.net.Uri;
import android.os.Bundle;
import android.os.TestLooperManager;
import android.os.UserHandle;
import android.os.UserManager;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorInfo;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.platform.test.flag.junit.SetFlagsRule;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.util.Pair;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.filters.SmallTest;

import com.android.server.telecom.AnomalyReporterAdapter;
import com.android.server.telecom.AsyncRingtonePlayer;
import com.android.server.telecom.Call;
import com.android.server.telecom.CallConnectedIndicatorSettings;
import com.android.server.telecom.CallState;
import com.android.server.telecom.CrsAudioController;
import com.android.server.telecom.InCallController;
import com.android.server.telecom.InCallTonePlayer;
import com.android.server.telecom.Ringer;
import com.android.server.telecom.RingtoneFactory;
import com.android.server.telecom.SystemSettingsUtil;
import com.android.server.telecom.flags.FeatureFlags;
import com.android.server.telecom.flags.FeatureFlagsImpl;

import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;
import org.mockito.Mock;
import org.mockito.Spy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

@RunWith(JUnit4.class)
public class RingerTest extends TelecomTestCase {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    private static final Uri FAKE_RINGTONE_URI = Uri.parse("content://media/fake/audio/1729");

    private static final Uri FAKE_VIBRATION_URI = Uri.parse("file://media/fake/vibration/1729");

    private static final String VIBRATION_PARAM = "vibration_uri";
    // Returned when the a URI-based VibrationEffect is attempted, to avoid depending on actual
    // device configuration for ringtone URIs. The actual Uri can be verified via the
    // VibrationEffectProxy mock invocation.
    private static final VibrationEffect URI_VIBRATION_EFFECT =
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK);

    private static final int MOCK_VIBRATION_DURATION_ID = 10001;
    private static final int MOCK_RINGER_DURATION_ID = 10002;
    private static final int MOCK_STARTING_VOLUME_ID = 10003;
    private static final int MOCK_ENDING_VOLUME_ID = 10004;
    private static final float EPSILON = 1e-6f;

    @Mock InCallTonePlayer.Factory mockPlayerFactory;
    @Mock SystemSettingsUtil mockSystemSettingsUtil;
    @Mock RingtoneFactory mockRingtoneFactory;
    @Mock Ringer.VibratorAdapter mockVibrator;
    @Mock Vibrator mockDefaultVibrator;
    @Mock VibratorInfo mockVibratorInfo;
    @Mock InCallController mockInCallController;
    @Mock NotificationManager mockNotificationManager;
    @Mock Ringer.AccessibilityManagerAdapter mockAccessibilityManagerAdapter;
    @Mock private FeatureFlags mFeatureFlags;
    @Mock private AnomalyReporterAdapter mAnomalyReporterAdapter;
    @Mock private CallConnectedIndicatorSettings mCallConnectedIndicatorSettings;
    @Mock private CrsAudioController mCrsAudioController;

    @Spy Ringer.VibrationEffectProxy spyVibrationEffectProxy;

    @Mock InCallTonePlayer mockTonePlayer;
    @Mock Call mockCall1;
    @Mock Call mockCall2;
    @Mock
    Resources mMockResources;

    private static final PhoneAccountHandle PA_HANDLE =
            new PhoneAccountHandle(new ComponentName("pa_pkg", "pa_cls"),
                    "pa_id");

    TestLooperManager mLooperManager;
    boolean mIsHapticPlaybackSupported = true;  // Note: initializeRinger() after changes.
    AsyncRingtonePlayer asyncRingtonePlayer;
    Ringer mRingerUnderTest;
    AudioManager mockAudioManager;
    CompletableFuture<Void> mRingCompletionFuture = new CompletableFuture<>();

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();
        mContext = spy(mComponentContextFixture.getTestDouble().getApplicationContext());
        when(mFeatureFlags.telecomResolveHiddenDependencies()).thenReturn(true);
        // Use the ACTUAL device setting for this flag at run time -- we ideally shouldn't be
        // mocking flag values like we are as it means they're pretty much always false.  In this
        // case the success/failure of the test should be tied to whether the flag is on or off
        // for this device configuration.
        asyncRingtonePlayer = new AsyncRingtonePlayer(new FeatureFlagsImpl());
        when(mockPlayerFactory.createPlayer(any(Call.class), anyInt())).thenReturn(mockTonePlayer);
        mockAudioManager = mock(AudioManager.class);
        when(mContext.getSystemService(AudioManager.class)).thenReturn(mockAudioManager);
        when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_NORMAL);
        when(mockVibrator.getVibrator()).thenReturn(mockDefaultVibrator);
        when(mockDefaultVibrator.getInfo()).thenReturn(mockVibratorInfo);
        when(mockSystemSettingsUtil.isHapticPlaybackSupported(any(Context.class)))
                .thenAnswer((invocation) -> mIsHapticPlaybackSupported);
        mockNotificationManager =mContext.getSystemService(NotificationManager.class);
        when(mockTonePlayer.startTone()).thenReturn(true);
        when(mockNotificationManager.matchesCallFilter(any(Uri.class))).thenReturn(true);
        when(mockCall1.getState()).thenReturn(CallState.RINGING);
        when(mockCall2.getState()).thenReturn(CallState.RINGING);
        when(mockCall1.getAssociatedUser()).thenReturn(PA_HANDLE.getUserHandle());
        when(mockCall2.getAssociatedUser()).thenReturn(PA_HANDLE.getUserHandle());
        when(mockCall1.getTargetPhoneAccount()).thenReturn(PA_HANDLE);
        when(mockCall2.getTargetPhoneAccount()).thenReturn(PA_HANDLE);
        when(mCallConnectedIndicatorSettings.isCallConnectedVibrationEnabled()).thenReturn(false);
        when(mContext.getResources()).thenReturn(mMockResources);

        Resources fixtureResources = mComponentContextFixture.getTestDouble().getResources();
        doReturn(MOCK_VIBRATION_DURATION_ID).when(fixtureResources).getIdentifier(
                eq("ramping_ringtone_vibration_duration"), eq("integer"), anyString());
        doReturn(MOCK_RINGER_DURATION_ID).when(fixtureResources).getIdentifier(
                eq("ramping_ringtone_ringer_duration"), eq("integer"), anyString());
        doReturn(MOCK_STARTING_VOLUME_ID).when(fixtureResources).getIdentifier(
                eq("ramping_ringtone_starting_volume"), eq("dimen"), anyString());
        doReturn(MOCK_ENDING_VOLUME_ID).when(fixtureResources).getIdentifier(
                eq("ramping_ringtone_ending_volume"), eq("dimen"), anyString());

        doReturn(5000).when(fixtureResources).getInteger(MOCK_VIBRATION_DURATION_ID);
        doReturn(10000).when(fixtureResources).getInteger(MOCK_RINGER_DURATION_ID);
        doReturn(0.0f).when(fixtureResources).getFloat(MOCK_STARTING_VOLUME_ID);
        doReturn(1.0f).when(fixtureResources).getFloat(MOCK_ENDING_VOLUME_ID);

        // Set BT active state in tests to ensure that we do not end up blocking tests for 1 sec
        // waiting for BT to connect in unit tests by default.
        asyncRingtonePlayer.updateBtActiveState(true);

        createRingerUnderTest();
    }

    /**
     * (Re-)Creates the Ringer for the test. This needs to be called if changing final properties,
     * like mIsHapticPlaybackSupported.
     */
    private void createRingerUnderTest() {
        mRingerUnderTest = new Ringer(mockPlayerFactory, mContext, mockSystemSettingsUtil,
                asyncRingtonePlayer, mockRingtoneFactory, mockVibrator, spyVibrationEffectProxy,
                mockInCallController, mockNotificationManager, mockAccessibilityManagerAdapter,
                mFeatureFlags, mAnomalyReporterAdapter,
                mCallConnectedIndicatorSettings,
                Runnable::run, mCrsAudioController);
        // This future is used to wait for AsyncRingtonePlayer to finish its part.
        mRingerUnderTest.setBlockOnRingingFuture(mRingCompletionFuture);
    }

    @Override
    @After
    public void tearDown() throws Exception {
        if (mRingerUnderTest != null) {
            mRingerUnderTest.shutdownExecutor();
        }
        super.tearDown();
    }



    @SmallTest
    @Test
    public void testNoActionWithExternalRinger() throws Exception {
        Bundle externalRingerExtra = new Bundle();
        externalRingerExtra.putBoolean(TelecomManager.EXTRA_CALL_HAS_IN_BAND_RINGTONE, true);
        when(mockCall1.getIntentExtras()).thenReturn(externalRingerExtra);
        when(mockCall2.getIntentExtras()).thenReturn(externalRingerExtra);
        // Start call waiting to make sure that it doesn't stop when we start ringing
        mRingerUnderTest.startCallWaiting(mockCall1);
        assertFalse(startRingingAndWaitForAsync(mockCall2, false));

        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockTonePlayer, never()).stopTone();
        verify(mockVibrator, never())
                .vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testNoActionWhenDialerRings() throws Exception {
        // Start call waiting to make sure that it doesn't stop when we start ringing
        mRingerUnderTest.startCallWaiting(mockCall1);
        when(mockInCallController.doesConnectedDialerSupportRinging(
                any(UserHandle.class))).thenReturn(true);
        ensureRingerIsNotAudible();
        assertFalse(startRingingAndWaitForAsync(mockCall2, false));

        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockTonePlayer, never()).stopTone();
        verify(mockVibrator, never())
                .vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testAudioFocusStillAcquiredWhenDialerRings() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }

        // Start call waiting to make sure that it doesn't stop when we start ringing
        mRingerUnderTest.startCallWaiting(mockCall1);
        when(mockInCallController.doesConnectedDialerSupportRinging(
                any(UserHandle.class))).thenReturn(true);
        ensureRingerIsAudible();
        assertTrue(startRingingAndWaitForAsync(mockCall2, false));
        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockTonePlayer, never()).stopTone();
        verify(mockVibrator, never())
                .vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    @RequiresFlagsDisabled(com.android.internal.telecom.flags.Flags.FLAG_VOIP_DND_FOCUS)
    public void testNoActionWhenCallIsSelfManagedOld() throws Exception {
        // Start call waiting to make sure that it doesn't stop when we start ringing
        mRingerUnderTest.startCallWaiting(mockCall1);
        when(mockCall2.isSelfManaged()).thenReturn(true);
        // We do want to acquire audio focus when self-managed
        assertTrue(startRingingAndWaitForAsync(mockCall2, true));

        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockTonePlayer, never()).stopTone();
        verify(mockVibrator, never())
                .vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    @RequiresFlagsEnabled(com.android.internal.telecom.flags.Flags.FLAG_VOIP_DND_FOCUS)
    public void testNoActionWhenCallIsSelfManaged() throws Exception {
        // Start call waiting to make sure that it doesn't stop when we start ringing
        mRingerUnderTest.startCallWaiting(mockCall1);
        when(mockCall2.isSelfManaged()).thenReturn(true);
        // We do NOT want to acquire audio focus when self-managed
        assertFalse(startRingingAndWaitForAsync(mockCall2, true));

        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockTonePlayer, never()).stopTone();
        verify(mockVibrator, never())
                .vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testCallWaitingButNoRingForSpecificContacts() throws Exception {
        when(mockNotificationManager.matchesCallFilter(any(Uri.class))).thenReturn(false);
        // Start call waiting to make sure that it does stop when we start ringing
        mRingerUnderTest.startCallWaiting(mockCall1);
        verify(mockTonePlayer).startTone();

        assertFalse(startRingingAndWaitForAsync(mockCall2, false));

        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockTonePlayer).stopTone();
        verify(mockVibrator, never())
                .vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testNoVibrateDueToAudioCoupledHaptics() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        Ringtone mockRingtone = ensureRingtoneMocked();

        mRingerUnderTest.startCallWaiting(mockCall1);
        ensureRingerIsAudible();
        enableVibrationWhenRinging();
        // Pretend we're using audio coupled haptics.
        setIsUsingHaptics(mockRingtone, true);
        assertTrue(startRingingAndWaitForAsync(mockCall1, false));
        verify(mockRingtoneFactory, atLeastOnce())
            .getRingtone(any(Call.class), nullable(VolumeShaper.Configuration.class), anyBoolean());
        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockTonePlayer).stopTone();
        verify(mockRingtone).play();
        verify(mockVibrator, never()).vibrate(any(VibrationEffect.class),
                any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testAudibleRingWhenNotificationSoundShouldPlay() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        Ringtone mockRingtone = ensureRingtoneMocked();

        mRingerUnderTest.startCallWaiting(mockCall1);
        // AudioAttributes aa = new AudioAttributes.Builder()
        //         .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
        //         .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        // Set AudioManager#shouldNotificationSoundPlay to true:
        // when(mockAudioManager.shouldNotificationSoundPlay(aa)).thenReturn(true);
        enableVibrationWhenRinging();

        // This will set AudioManager#getStreamVolume to 0. This test ensures that
        // whether a ringtone is audible is controlled by AudioManager#shouldNotificationSoundPlay
        // instead:
        when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_NORMAL);
        when(mockAudioManager.getStreamVolume(AudioManager.STREAM_RING)).thenReturn(0);

        // Ensure an audible ringtone is played:
        assertTrue(startRingingAndWaitForAsync(mockCall2, false));
        verify(mockTonePlayer).stopTone();
        verify(mockRingtoneFactory, atLeastOnce()).getRingtone(any(Call.class),
                nullable(VolumeShaper.Configuration.class), anyBoolean());
        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockRingtone).play();

        // Ensure a vibration plays:
        verify(mockVibrator).vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testNoAudibleRingWhenNotificationSoundShouldNotPlay() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        Ringtone mockRingtone = ensureRingtoneMocked();

        mRingerUnderTest.startCallWaiting(mockCall1);
        // AudioAttributes aa = new AudioAttributes.Builder()
        //        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
        //        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        // Set AudioManager#shouldNotificationSoundPlay to false:
        // when(mockAudioManager.shouldNotificationSoundPlay(aa)).thenReturn(false);
        enableVibrationWhenRinging();

        // This will set AudioManager#getStreamVolume to 100. This test ensures that
        // whether a ringtone is audible is controlled by AudioManager#shouldNotificationSoundPlay
        // instead:
        when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_NORMAL);
        when(mockAudioManager.getStreamVolume(AudioManager.STREAM_RING)).thenReturn(100);

        // Ensure no audible ringtone is played:
        assertFalse(startRingingAndWaitForAsync(mockCall2, false));
        verify(mockTonePlayer).stopTone();

        // Ensure a vibration plays:
        verify(mockVibrator).vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testVibrateButNoRingForNullRingtone() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        when(mockRingtoneFactory.getRingtone(
                 any(Call.class), nullable(VolumeShaper.Configuration.class), anyBoolean()))
            .thenReturn(null);

        mRingerUnderTest.startCallWaiting(mockCall1);
        when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_NORMAL);
        enableVibrationWhenRinging();
        // Need audio to be considered playable
        ensureRingerIsAudible();
        // The ringtone isn't known to be null until the async portion after the call completes,
        // so startRinging still returns true here as there should nominally be a ringtone.
        // Notably, vibration still happens in this scenario.
        assertTrue(startRingingAndWaitForAsync(mockCall2, false));
        verify(mockTonePlayer).stopTone();

        // Just the one call to mockRingtoneFactory, which returned null.
        verify(mockRingtoneFactory).getRingtone(
                any(Call.class), nullable(VolumeShaper.Configuration.class), anyBoolean());
        verifyNoMoreInteractions(mockRingtoneFactory);

        // Play default vibration when future completes with no audio coupled haptics
        verify(mockVibrator).vibrate(eq(mRingerUnderTest.mDefaultVibrationEffect),
                any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testVibrateButNoRingForSilentRingtone() throws Exception {
        Ringtone mockRingtone = ensureRingtoneMocked();

        mRingerUnderTest.startCallWaiting(mockCall1);
        when(mockRingtoneFactory.getRingtone(any(Call.class), eq(null), anyBoolean()))
            .thenReturn(new Pair(FAKE_RINGTONE_URI, mockRingtone));
        when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_VIBRATE);
        // when(mockAudioManager.shouldNotificationSoundPlay(any(AudioAttributes.class)))
        //         .thenReturn(false);
        enableVibrationWhenRinging();
        assertFalse(startRingingAndWaitForAsync(mockCall2, false));
        verify(mockTonePlayer).stopTone();

        // Play default vibration when future completes with no audio coupled haptics
        verify(mockVibrator).vibrate(eq(mRingerUnderTest.mDefaultVibrationEffect),
                any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testVibrateButNoRingForSilentRingtoneWithoutAudioHapticSupport() throws Exception {
        mIsHapticPlaybackSupported = false;
        createRingerUnderTest();  // Needed after changing haptic playback support.
        mRingerUnderTest.startCallWaiting(mockCall1);
        when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_VIBRATE);
        // when(mockAudioManager.shouldNotificationSoundPlay(any(AudioAttributes.class)))
        //         .thenReturn(false);
        enableVibrationWhenRinging();
        assertFalse(startRingingAndWaitForAsync(mockCall2, false));
        verify(mockTonePlayer).stopTone();
        verifyNoMoreInteractions(mockRingtoneFactory);

        // Play default vibration when future completes with no audio coupled haptics
        verify(mockVibrator).vibrate(eq(mRingerUnderTest.mDefaultVibrationEffect),
                any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    @Ignore("b/469781444")
    public void testCustomVibrationForRingtone() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        mRingerUnderTest.startCallWaiting(mockCall1);
        Ringtone mockRingtone = ensureRingtoneMocked();
        when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_NORMAL);
        when(mockRingtone.getUri()).thenReturn(FAKE_RINGTONE_URI);
        enableVibrationWhenRinging();
        // Need audio to be considered playable
        ensureRingerIsAudible();
        assertTrue(startRingingAndWaitForAsync(mockCall2, false));
        verify(mockTonePlayer).stopTone();
        verify(mockRingtoneFactory, atLeastOnce())
            .getRingtone(any(Call.class), isNull(), anyBoolean());
        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockRingtone).play();
        verify(mockVibrator).vibrate(eq(URI_VIBRATION_EFFECT), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testRingAndNoVibrate() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        Ringtone mockRingtone = ensureRingtoneMocked();

        mRingerUnderTest.startCallWaiting(mockCall1);
        ensureRingerIsAudible();
        enableVibrationOnlyWhenNotRinging();
        assertTrue(startRingingAndWaitForAsync(mockCall2, false));
        verify(mockRingtoneFactory, atLeastOnce())
            .getRingtone(any(Call.class), nullable(VolumeShaper.Configuration.class), anyBoolean());
        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockTonePlayer).stopTone();
        verify(mockRingtone).play();
        verify(mockVibrator, never())
                .vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testRingWithRampingRinger() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        Ringtone mockRingtone = ensureRingtoneMocked();

        mRingerUnderTest.startCallWaiting(mockCall1);
        ensureRingerIsAudible();
        enableRampingRinger();
        enableVibrationWhenRinging();
        assertTrue(startRingingAndWaitForAsync(mockCall2, false));
        verify(mockRingtoneFactory, atLeastOnce())
            .getRingtone(any(Call.class), nullable(VolumeShaper.Configuration.class), anyBoolean());
        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockTonePlayer).stopTone();
        verify(mockRingtone).play();
    }

    @SmallTest
    @Test
    public void testSilentRingWithHfpStillAcquiresFocus() throws Exception {
        mRingerUnderTest.startCallWaiting(mockCall1);
        when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_NORMAL);
        // when(mockAudioManager.shouldNotificationSoundPlay(any(AudioAttributes.class)))
        //         .thenReturn(false);
        enableVibrationOnlyWhenNotRinging();
        assertTrue(startRingingAndWaitForAsync(mockCall2, true));
        verify(mockTonePlayer).stopTone();
        // Ringer not audible, so never tries to create a ringtone.
        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockVibrator, never())
                .vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testRingAndVibrateForAllowedCallInDndMode() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        mRingerUnderTest.startCallWaiting(mockCall1);
        Ringtone mockRingtone = ensureRingtoneMocked();
        when(mockNotificationManager.getZenMode()).thenReturn(ZEN_MODE_IMPORTANT_INTERRUPTIONS);
        when(mockNotificationManager.getCurrentInterruptionFilter()).thenReturn(
                NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_SILENT);
        // when(mockAudioManager.shouldNotificationSoundPlay(any(AudioAttributes.class)))
        //         .thenReturn(true);
        enableVibrationWhenRinging();
        assertTrue(startRingingAndWaitForAsync(mockCall2, true));
        verify(mockRingtoneFactory, atLeastOnce())
            .getRingtone(any(Call.class), isNull(), anyBoolean());
        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockTonePlayer).stopTone();
        verify(mockRingtone).play();
    }

    @SmallTest
    @Test
    public void testDelayRingerForBtHfpDevices() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        delayRingerForBtHfpDevicesExecutor();
    }

    private void delayRingerForBtHfpDevicesExecutor() throws Exception {
        asyncRingtonePlayer.updateBtActiveState(false);
        Ringtone mockRingtone = ensureRingtoneMocked();

        ensureRingerIsAudible();
        assertTrue(mRingerUnderTest.startRinging(mockCall1, true /* isHfpDeviceConnected */));
        assertTrue(mRingerUnderTest.isRinging());

        // For Executor, the PlayRunnable is submitted and runs up to the latch await on its own.
        // At this point, ringtone play should be delayed
        verify(mockRingtone, never()).play(); // Verify play() has NOT been called yet

        // Now, simulate BT HFP audio becoming active
        asyncRingtonePlayer.updateBtActiveState(true);
        // For Executor, the latch is released, and PlayRunnable proceeds on its own.

        // Wait for the asynchronous play operation to complete its BiConsumer callback
        try {
            mRingCompletionFuture.get(1, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError("mRingCompletionFuture did not complete after BT" +
                    " active state update in Executor path.", e);
        }

        // Verifications after play should have started
        verify(mockRingtoneFactory, atLeastOnce())
                .getRingtone(any(Call.class), nullable(VolumeShaper.Configuration.class),
                        anyBoolean());
        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockRingtone).play();

        // Now stop ringing
        mRingerUnderTest.stopRinging();

        // For Executor, the StopRunnable is posted.
        // Wait for the stop() call on the mockRingtone with a timeout.
        verify(mockRingtone, timeout(500).times(1)).stop();

        assertFalse(mRingerUnderTest.isRinging()); // Ringer state should be updated
    }

    @SmallTest
    @Test
    public void testUnblockRingerForStopCommand() throws Exception {
        unblockRingerForStopCommandExecutor();
    }

    private void unblockRingerForStopCommandExecutor() {
        asyncRingtonePlayer.updateBtActiveState(false); // Make play wait on latch
        Ringtone mockRingtone = ensureRingtoneMocked();

        ensureRingerIsAudible();
        assertTrue(mRingerUnderTest.startRinging(mockCall1, true /* isHfpDeviceConnected */));

        mRingerUnderTest.stopRinging();
        try {
            // Wait for the play pathway in AsyncRingtonePlayer to acknowledge the stop
            // by invoking its consumer, which in turn completes this future.
            mRingCompletionFuture.get(1, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError("mRingCompletionFuture did not complete after" +
                    " stopRinging. Indicates play operation was not properly unblocked and" +
                    " terminated", e);
        }

        // Verifications:
        // 1. The ringtone should never have started playing because it was stopped while waiting.
        verify(mockRingtone, never()).play();

        // 2. The Ringer itself should no longer be in a ringing state.
        assertFalse(mRingerUnderTest.isRinging());
    }

    /**
     * test shouldRingForContact will suppress the incoming call if matchesCallFilter returns
     * false (meaning DND is ON and the caller cannot bypass the settings)
     */
    @Test
    public void testShouldRingForContact_CallSuppressed() {
        // WHEN
        when(mockCall1.wasDndCheckComputedForCall()).thenReturn(false);
        when(mockCall1.getHandle()).thenReturn(Uri.parse(""));
        when(mContext.getSystemService(NotificationManager.class)).thenReturn(
                mockNotificationManager);
        // suppress the call
        when(mockNotificationManager.matchesCallFilter(any(Uri.class))).thenReturn(false);

        // run the method under test
        assertFalse(mRingerUnderTest.shouldRingForContact(mockCall1));

        // THEN
        // verify we never set the call object and matchesCallFilter is called
        verify(mockCall1, never()).setCallIsSuppressedByDoNotDisturb(true);
        verify(mockNotificationManager, times(1))
                .matchesCallFilter(any(Uri.class));
    }


    /**
     * test shouldRingForContact will alert the user of an incoming call if matchesCallFilter
     * returns true (meaning DND is NOT suppressing the caller)
     */
    @Test
    public void testShouldRingForContact_CallShouldRing() {
        // WHEN
        when(mockCall1.wasDndCheckComputedForCall()).thenReturn(false);
        when(mockCall1.getHandle()).thenReturn(Uri.parse(""));
        // alert the user of the call

        // run the method under test
        assertTrue(mRingerUnderTest.shouldRingForContact(mockCall1));

        // THEN
        // verify we never set the call object and matchesCallFilter is called
        verify(mockCall1, never()).setCallIsSuppressedByDoNotDisturb(false);
        verify(mockNotificationManager, times(1))
                .matchesCallFilter(any(Uri.class));
    }

    /**
     * ensure Telecom does not re-query the NotificationManager if the call object already has
     * the result.
     */
    @Test
    public void testShouldRingForContact_matchesCallFilterIsAlreadyComputed() {
        // WHEN
        when(mockCall1.wasDndCheckComputedForCall()).thenReturn(true);
        when(mockCall1.isCallSuppressedByDoNotDisturb()).thenReturn(true);

        // THEN
        assertFalse(mRingerUnderTest.shouldRingForContact(mockCall1));
        verify(mockCall1, never()).setCallIsSuppressedByDoNotDisturb(false);
        verify(mockNotificationManager, never()).matchesCallFilter(any(Uri.class));
    }

    /**
     * Ensure that when the call filter did not run we will re-computer it in Ringer.
     */
    @Test
    @RequiresFlagsEnabled(com.android.internal.telecom.flags.Flags.FLAG_VOIP_DND_FOCUS)
    public void testShouldRingForContact_matchesCallfilterIsNotComputed() {
        // We assume the caller cannot bypass DND.
        when(mockNotificationManager.matchesCallFilter(any(Uri.class))).thenReturn(false);

        // WHEN
        // This should mean we are recomputing "matchesCallFilter".
        when(mockCall1.wasDndCheckComputedForCall()).thenReturn(false);

        // THEN
        assertFalse(mRingerUnderTest.shouldRingForContact(mockCall1));
        // Because DND Filter was not computed, we should not check the call.
        verify(mockCall1, never()).isCallSuppressedByDoNotDisturb();
        // Expect this to be recomputed now, where it did not in the prior case.
        verify(mockNotificationManager).matchesCallFilter(any(Uri.class));
    }

    /**
     * Ensure that when the call filter did not run we will re-computer it in Ringer.
     */
    @Test
    @RequiresFlagsEnabled(com.android.server.telecom.flags.Flags.FLAG_VOIP_DND_FOCUS)
    public void testShouldRingForContact_matchesCallfilterIsNotComputedTwo() {
        // We assume the caller can bypass DND.
        when(mockNotificationManager.matchesCallFilter(any(Uri.class))).thenReturn(true);

        // WHEN
        // This should mean we are recomputing "matchesCallFilter".
        when(mockCall1.wasDndCheckComputedForCall()).thenReturn(false);

        // THEN
        assertTrue(mRingerUnderTest.shouldRingForContact(mockCall1));
        // Because DND Filter was not computed, we should not check the call.
        verify(mockCall1, never()).isCallSuppressedByDoNotDisturb();
        // This should not have been called since it was not determined during filtering.
        verify(mockCall1, never()).setCallIsSuppressedByDoNotDisturb(anyBoolean());
        // Expect this to be recomputed now, where it did not in the prior case.
        verify(mockNotificationManager).matchesCallFilter(any(Uri.class));
    }

    @Test
    public void testNoFlashNotificationWhenCallSuppressed() throws Exception {
        ensureRingtoneMocked();
        // Start call waiting to make sure that it doesn't stop when we start ringing
        mRingerUnderTest.startCallWaiting(mockCall1);
        when(mockCall2.wasDndCheckComputedForCall()).thenReturn(false);
        when(mockCall2.getHandle()).thenReturn(Uri.parse(""));
        when(mockNotificationManager.matchesCallFilter(any(Uri.class))).thenReturn(false);

        assertFalse(mRingerUnderTest.shouldRingForContact(mockCall2));
        assertFalse(startRingingAndWaitForAsync(mockCall2, false));
        verify(mockAccessibilityManagerAdapter, never())
                .startFlashNotificationSequence(any(Context.class), anyInt());
    }

    @Test
    public void testStartFlashNotificationWhenRingStarts() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        ensureRingtoneMocked();
        // Start call waiting to make sure that it doesn't stop when we start ringing
        mRingerUnderTest.startCallWaiting(mockCall1);
        when(mockCall2.wasDndCheckComputedForCall()).thenReturn(false);
        when(mockCall2.getHandle()).thenReturn(Uri.parse(""));

        // Ringer needs to be audible to start flash/ring
        ensureRingerIsAudible();

        assertTrue(mRingerUnderTest.shouldRingForContact(mockCall2));
        assertTrue(startRingingAndWaitForAsync(mockCall2, false));
        verify(mockAccessibilityManagerAdapter, atLeastOnce())
                .startFlashNotificationSequence(any(Context.class), anyInt());
    }

    @Test
    public void testStopFlashNotificationWhenRingStops() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        Ringtone mockRingtone = mock(Ringtone.class);
        when(mockRingtoneFactory.getRingtone(
                any(Call.class), nullable(VolumeShaper.Configuration.class), anyBoolean()))
                .thenAnswer(x -> {
                    // Be slow to create ringtone.
                    try {
                        Thread.sleep(300);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return new Pair(FAKE_RINGTONE_URI, mockRingtone);
                });
        // Start call waiting to make sure that it doesn't stop when we start ringing
        enableVibrationWhenRinging();
        mRingerUnderTest.startCallWaiting(mockCall1);
        when(mockCall2.wasDndCheckComputedForCall()).thenReturn(false);
        when(mockCall2.getHandle()).thenReturn(Uri.parse(""));

        // Ringer needs to be audible to start flash/ring
        ensureRingerIsAudible();

        assertTrue(mRingerUnderTest.shouldRingForContact(mockCall2));
        assertTrue(mRingerUnderTest.startRinging(mockCall2, false));
        mRingerUnderTest.stopRinging();
        verify(mockAccessibilityManagerAdapter, atLeastOnce())
                .stopFlashNotificationSequence(any(Context.class));
        mRingCompletionFuture.get();  // Don't leak async work.
        verify(mockVibrator, never())  // cancelled before it started.
                .vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    public void testNoRingingForQuietProfile() throws Exception {
        UserManager um = mContext.getSystemService(UserManager.class);
        when(um.isManagedProfile(PA_HANDLE.getUserHandle().getIdentifier())).thenReturn(true);
        when(um.isQuietModeEnabled(PA_HANDLE.getUserHandle())).thenReturn(true);
        // We don't want to acquire audio focus when self-managed
        assertFalse(startRingingAndWaitForAsync(mockCall2, true));

        verify(mockTonePlayer, never()).stopTone();
        verifyNoMoreInteractions(mockRingtoneFactory);
        verify(mockVibrator, never())
                .vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    @SmallTest
    @Test
    @EnableFlags(Flags.FLAG_ENABLE_RINGTONE_HAPTICS_CUSTOMIZATION)
    public void testNoVibrateForSilentRingtoneIfRingtoneHasVibration() throws Exception {
        final Context context = ApplicationProvider.getApplicationContext();
        Uri defaultRingtoneUri = RingtoneManager.getActualDefaultRingtoneUri(context,
                RingtoneManager.TYPE_RINGTONE);
        assumeNotNull(defaultRingtoneUri);
        Uri FAKE_RINGTONE_VIBRATION_URI =
                defaultRingtoneUri.buildUpon().appendQueryParameter(
                        VIBRATION_PARAM, FAKE_VIBRATION_URI.toString()).build();
        Ringtone mockRingtone = mock(Ringtone.class);
        Pair<Uri, Ringtone> ringtoneInfo = new Pair(FAKE_RINGTONE_VIBRATION_URI, mockRingtone);
        when(mockRingtoneFactory.getRingtone(
                any(Call.class), nullable(VolumeShaper.Configuration.class), anyBoolean()))
                .thenReturn(ringtoneInfo);
        int mockResourceId = Resources.getSystem().getIdentifier(
                "config_ringtoneVibrationSettingsSupported", "bool",
                "android");
        when(mMockResources.getBoolean(mockResourceId)).thenReturn(true);
        try {
            RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE,
                    FAKE_RINGTONE_VIBRATION_URI);
            createRingerUnderTest(); // Needed after mock the config.

            mRingerUnderTest.startCallWaiting(mockCall1);
            when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_VIBRATE);
            // when(mockAudioManager.shouldNotificationSoundPlay(any(AudioAttributes.class)))
            //         .thenReturn(false);
            enableVibrationWhenRinging();
            assertFalse(startRingingAndWaitForAsync(mockCall2, false));

            verify(mockRingtoneFactory, atLeastOnce())
                    .getRingtone(any(Call.class), eq(null), eq(false));
            verifyNoMoreInteractions(mockRingtoneFactory);
            verify(mockTonePlayer).stopTone();
            // Skip vibration play in Ringer if a vibration was specified to the ringtone
            verify(mockVibrator, never()).vibrate(any(VibrationEffect.class),
                    any(VibrationAttributes.class));
        } finally {
            // Restore the default ringtone Uri
            RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE,
                    defaultRingtoneUri);
        }
    }

    @SmallTest
    @Test
    @RequiresFlagsEnabled(android.telecom.flags.Flags.FLAG_CALL_CONNECTED_INDICATOR_PREFERENCE)
    public void testStartVibratingForOutgoingCallActive() throws Exception {
        when(mCallConnectedIndicatorSettings.isCallConnectedVibrationEnabled()).thenReturn(true);
        createRingerUnderTest();

        mRingerUnderTest.startVibratingForOutgoingCallActive();
        verify(mockVibrator).vibrate(any(VibrationEffect.class), any(VibrationAttributes.class));
    }

    /**
     * Verifies that the Ringer's internal ExecutorService is correctly shut down via
     * {@link Ringer#shutdownExecutor()} and can be re-initialized on a subsequent call to
     * {@link Ringer#getExecutor()}.
     */
    @SmallTest
    @Test
    public void testExecutorServiceLifecycle_ShutdownAndRecreation() throws Exception {
        // Get the initial executor and verify it's active
        ExecutorService executor1 = mRingerUnderTest.getExecutor();
        assertNotNull(executor1);
        assertFalse("ExecutorService should not be shutdown initially", executor1.isShutdown());

        // Ensure it can execute a task
        CountDownLatch task1Latch = new CountDownLatch(1);
        executor1.execute(task1Latch::countDown);
        assertTrue("Task 1 should execute on initial executor",
                task1Latch.await(1, TimeUnit.SECONDS));

        // Shutdown the executor
        mRingerUnderTest.shutdownExecutor();

        // Verify the original executor instance is shutdown
        assertTrue("ExecutorService (exec1) should be shutdown after call to shutdownExecutor()",
                executor1.isShutdown());
        // Depending on the exact implementation of shutdownExecutor,
        // isTerminated might also be true or become true quickly.
        // shutdownExecutor calls awaitTermination, so it should be terminated.
        assertTrue("ExecutorService (exec1) should be terminated",
                executor1.awaitTermination(500, TimeUnit.MILLISECONDS));


        // Attempting to execute on the old, shutdown executor should fail
        try {
            executor1.execute(() -> {
                // This should not run
            });
            fail("Executing a task on a shutdown executor (exec1) should throw" +
                    " RejectedExecutionException");
        } catch (RejectedExecutionException e) {
            // Expected behavior
        }

        // Get the executor again; it should be a new, active instance
        ExecutorService executor2 = mRingerUnderTest.getExecutor();
        assertNotNull(executor2);
        assertNotSame("Should get a new ExecutorService instance after shutdown and re-request",
                executor1, executor2);
        assertFalse("New ExecutorService (exec2) should not be shutdown", executor2.isShutdown());

        // Ensure the new executor can execute tasks
        CountDownLatch task2Latch = new CountDownLatch(1);
        executor2.execute(task2Latch::countDown);
        assertTrue("Task 2 should execute on new executor (exec2)",
                task2Latch.await(1, TimeUnit.SECONDS));
    }

    /**
     * Call startRinging and wait for its effects to have played out, to allow reliable assertions
     * after it. The effects are generally "start playing ringtone" and "start vibration" - not
     * waiting for anything open-ended.
     */
    private boolean startRingingAndWaitForAsync(Call mockCall2, boolean isHfpDeviceAttached)
            throws Exception {
        boolean result = mRingerUnderTest.startRinging(mockCall2, isHfpDeviceAttached);
        mRingCompletionFuture.get();
        return result;
    }

    private void ensureRingerIsAudible() {
        when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_NORMAL);
        // when(mockAudioManager.shouldNotificationSoundPlay(any(AudioAttributes.class)))
        //         .thenReturn(true);
    }

    private void ensureRingerIsNotAudible() {
        when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_NORMAL);
        // when(mockAudioManager.shouldNotificationSoundPlay(any(AudioAttributes.class)))
        //         .thenReturn(false);
    }

    private void enableVibrationWhenRinging() {
        when(mockVibrator.hasVibrator()).thenReturn(true);
        when(mockSystemSettingsUtil.isRingVibrationEnabled(any(Context.class))).thenReturn(true);
    }

    private void enableVibrationOnlyWhenNotRinging() {
        when(mockVibrator.hasVibrator()).thenReturn(true);
        when(mockSystemSettingsUtil.isRingVibrationEnabled(any(Context.class))).thenReturn(false);
    }

    private void enableRampingRinger() {
        when(mockSystemSettingsUtil.isRampingRingerEnabled(any(Context.class))).thenReturn(true);
    }

    private void setIsUsingHaptics(Ringtone mockRingtone, boolean useHaptics) {
        // Note: using haptics can also depend on mIsHapticPlaybackSupported. If changing
        // that, the ringerUnderTest needs to be re-created.
        when(mockSystemSettingsUtil.isAudioCoupledVibrationForRampingRingerEnabled())
            .thenReturn(useHaptics);
        when(mockRingtone.hasHapticChannels()).thenReturn(useHaptics);
    }

    private Ringtone ensureRingtoneMocked() {
        Ringtone mockRingtone = mock(Ringtone.class);
        Pair<Uri, Ringtone> ringtoneInfo = new Pair(
                FAKE_RINGTONE_URI, mockRingtone);
        when(mockRingtoneFactory.getRingtone(
                any(Call.class), any(), anyBoolean()))
                .thenReturn(ringtoneInfo);
        return mockRingtone;
    }

    @Test
    public void testIsRinging_RingerAttributesNull() {
        mRingerUnderTest.stopRinging();
        assertFalse(mRingerUnderTest.isRinging());
    }

    @Test
    public void testStartRinging_CrsCallConfiguresVolume() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        when(mockCall1.isCrsCall()).thenReturn(true);
        when(mCrsAudioController.getCrsRingToneType(mockCall1))
                .thenReturn(Call.RINGTONE_SOURCE_NETWORK_RING_MODE);
        ensureRingerIsAudible();
        startRingingAndWaitForAsync(mockCall1, false);
        verify(mCrsAudioController).configureCrsRingVolume(any());
    }

    @Test
    public void testStartRinging_NonCrsCallPlaysRingtone() throws Exception {
        if (true) {
            // skip until b/470399806 is fixed
            return;
        }
        when(mockCall1.isCrsCall()).thenReturn(false);
        ensureRingtoneMocked();
        ensureRingerIsAudible();
        startRingingAndWaitForAsync(mockCall1, false);
        verify(mockRingtoneFactory, atLeastOnce())
                .getRingtone(any(Call.class), nullable(VolumeShaper.Configuration.class),
                        anyBoolean());
    }

    @Test
    public void testStartRinging_AfterRingtoneLogicOnlyOnceForCrs() throws Exception {
        when(mockCall1.isCrsCall()).thenReturn(true);
        when(mCrsAudioController.getCrsRingToneType(mockCall1))
                .thenReturn(Call.RINGTONE_SOURCE_NETWORK_RING_MODE);
        ensureRingerIsAudible();
        CompletableFuture<Void> future = new CompletableFuture<>();
        mRingerUnderTest.setBlockOnRingingFuture(future);
        mRingerUnderTest.startRinging(mockCall1, false);
        future.get();
        // The afterRingtoneLogic should only be called once.
        // If it were called twice, the future would be completed twice, causing an exception.
    }

    @SmallTest
    @Test
    public void testVibrationInVibrateModeWithRampingRingerEnabled() throws Exception {
        Ringtone mockRingtone = ensureRingtoneMocked();
        // Ensure ringtone vibration is supported.
        int mockResourceId = Resources.getSystem().getIdentifier(
                "config_ringtoneVibrationSettingsSupported", "bool",
                "android");
        when(mMockResources.getBoolean(mockResourceId)).thenReturn(true);
        createRingerUnderTest();

        when(mockAudioManager.getRingerMode()).thenReturn(AudioManager.RINGER_MODE_VIBRATE);
        // Add vibration_uri parameter to the ringtone URI to trigger useCustomVibration
        Uri ringtoneUriWithVibration = FAKE_RINGTONE_URI.buildUpon()
                .appendQueryParameter(VIBRATION_PARAM, FAKE_VIBRATION_URI.toString()).build();
        when(mockCall1.getRingtone()).thenReturn(ringtoneUriWithVibration);

        enableVibrationWhenRinging();
        enableRampingRinger();
        when(mockSystemSettingsUtil.isAudioCoupledVibrationForRampingRingerEnabled()).thenReturn(
                false);

        assertFalse(startRingingAndWaitForAsync(mockCall1, false));

        // Verify that getRingtone was called with hapticChannelsMuted = false
        verify(mockRingtoneFactory, atLeastOnce())
                .getRingtone(any(Call.class), any(), eq(false));
    }

    @SmallTest
    @Test
    @EnableFlags(com.android.internal.telecom.flags.Flags.FLAG_CUSTOMIZABLE_RAMPING_RINGER)
    public void testCustomRampingRinger() throws Exception {
        Ringtone mockRingtone = ensureRingtoneMocked();
        when(mockAudioManager.getStreamVolume(AudioManager.STREAM_RING)).thenReturn(100);

        // Stub custom values
        int customVibeDuration = 2000;
        int customRingerDuration = 4000;
        float customStartVolume = 0.2f;
        float customEndVolume = 0.8f;

        Resources fixtureResources = mComponentContextFixture.getTestDouble().getResources();
        doReturn(customVibeDuration).when(fixtureResources).getInteger(MOCK_VIBRATION_DURATION_ID);
        doReturn(customRingerDuration).when(fixtureResources).getInteger(MOCK_RINGER_DURATION_ID);
        doReturn(customStartVolume).when(fixtureResources).getFloat(MOCK_STARTING_VOLUME_ID);
        doReturn(customEndVolume).when(fixtureResources).getFloat(MOCK_ENDING_VOLUME_ID);

        // Re-create ringer to read new values
        createRingerUnderTest();

        ensureRingerIsAudible();
        enableRampingRinger();
        enableVibrationWhenRinging();

        assertTrue(startRingingAndWaitForAsync(mockCall2, false));

        org.mockito.ArgumentCaptor<VolumeShaper.Configuration> configCaptor =
                org.mockito.ArgumentCaptor.forClass(VolumeShaper.Configuration.class);
        verify(mockRingtoneFactory, atLeastOnce())
                .getRingtone(any(Call.class), configCaptor.capture(), anyBoolean());

        VolumeShaper.Configuration capturedConfig = configCaptor.getValue();
        assertNotNull(capturedConfig);

        // Verify duration (vibe + ringer)
        assertEquals(customVibeDuration + customRingerDuration, capturedConfig.getDuration());

        // Verify curve
        float[] times = capturedConfig.getTimes();
        float[] volumes = capturedConfig.getVolumes();

        assertEquals(4, times.length);
        assertEquals(4, volumes.length);

        // Expected times: [0.0, silencePoint, silencePoint + EPSILON, 1.0]
        float expectedSilencePoint = (float) customVibeDuration / (customVibeDuration + customRingerDuration);
        assertEquals(0.0f, times[0], EPSILON);
        assertEquals(expectedSilencePoint, times[1], EPSILON);
        assertEquals(expectedSilencePoint + EPSILON, times[2], EPSILON);
        assertEquals(1.0f, times[3], EPSILON);

        // Expected volumes: [0.0, 0.0, customStartVolume, customEndVolume]
        assertEquals(0.0f, volumes[0], EPSILON);
        assertEquals(0.0f, volumes[1], EPSILON);
        assertEquals(customStartVolume, volumes[2], EPSILON);
        assertEquals(customEndVolume, volumes[3], EPSILON);
    }
}
