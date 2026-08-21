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

import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.telecom.DisconnectCause;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.internal.telecom.flags.Flags;
import com.android.server.telecom.metrics.CallSessionMetrics;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
@SmallTest
public class CallSessionMetricsTest extends TelecomTestCase {

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Test
    public void testCallSessionMetricsGettersAndSetters() {
        CallSessionMetrics metrics = new CallSessionMetrics();
        metrics.setTelemetryId(123);
        metrics.setIsEmergency(true);
        metrics.setIsVideo(true);
        metrics.setIsRtt(false);
        metrics.setIsStartedByCallIntent(true);
        metrics.setDirection(1);

        metrics.setCallFilteringResult(CallSessionMetrics.CALL_FILTERING_RESULT_ALLOWED);
        metrics.setMissedCallReason(2L);

        metrics.setIsMutedInitially(true);
        metrics.setInitialAudioRoute(2);
        metrics.setLastAudioRoute(8);

        metrics.setCallSetupFailureCause(
                CallSessionMetrics.CALL_SETUP_FAILURE_INCOMING_CALL_FILTERING_CRASH);
        DisconnectCause cause = new DisconnectCause(DisconnectCause.LOCAL);
        metrics.setDisconnectCause(cause);
        metrics.setLastAppConnectionEvent(
                CallSessionMetrics.APP_CONNECTION_EVENT_NEW_CALL_CREATED);

        assertEquals(123, metrics.getTelemetryId());
        assertTrue(metrics.isEmergency());
        assertTrue(metrics.isVideo());
        assertFalse(metrics.isRtt());
        assertTrue(metrics.isStartedByCallIntent());
        assertEquals(1, metrics.getDirection());

        assertEquals(CallSessionMetrics.CALL_FILTERING_RESULT_ALLOWED,
                metrics.getCallFilteringResult());
        assertEquals(2L, metrics.getMissedCallReason());

        assertTrue(metrics.isMutedInitially());
        assertEquals(2, metrics.getInitialAudioRoute());
        assertEquals(8, metrics.getLastAudioRoute());

        assertEquals(CallSessionMetrics.CALL_SETUP_FAILURE_INCOMING_CALL_FILTERING_CRASH,
                metrics.getCallSetupFailureCause());
        assertEquals(cause, metrics.getDisconnectCause());
        assertEquals(CallSessionMetrics.APP_CONNECTION_EVENT_NEW_CALL_CREATED,
                metrics.getLastAppConnectionEvent());
    }

    @Test
    @EnableFlags(Flags.FLAG_EXTRACT_TELECOM_CALL_SESSION_METRICS)
    public void testFlagEnabled() {
        assertTrue(Flags.extractTelecomCallSessionMetrics());
    }

    @Test
    @DisableFlags(Flags.FLAG_EXTRACT_TELECOM_CALL_SESSION_METRICS)
    public void testFlagDisabled() {
        assertFalse(Flags.extractTelecomCallSessionMetrics());
    }

    @Test
    public void testUpdateAudioRoute() {
        CallSessionMetrics metrics = new CallSessionMetrics();
        assertEquals(0, metrics.getInitialAudioRoute());
        assertEquals(0, metrics.getLastAudioRoute());

        // First route update sets both initial and last
        metrics.updateAudioRoute(2);
        assertEquals(2, metrics.getInitialAudioRoute());
        assertEquals(2, metrics.getLastAudioRoute());

        // Subsequent route update only updates last
        metrics.updateAudioRoute(8);
        assertEquals(2, metrics.getInitialAudioRoute());
        assertEquals(8, metrics.getLastAudioRoute());

        // Updating with 0 is a no-op
        metrics.updateAudioRoute(0);
        assertEquals(2, metrics.getInitialAudioRoute());
        assertEquals(8, metrics.getLastAudioRoute());
    }
}
