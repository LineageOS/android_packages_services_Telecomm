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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;
import android.telecom.Call;
import android.telecom.Conference;
import android.telecom.Connection;
import android.telecom.ConnectionRequest;
import android.telecom.InCallService;
import android.telecom.ParcelableCall;

import androidx.test.filters.FlakyTest;
import androidx.test.filters.LargeTest;
import androidx.test.filters.MediumTest;
import androidx.test.filters.SmallTest;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

/**
 * Tests the {@link Connection} and {@link Call} extras functionality.
 */
@RunWith(JUnit4.class)
public class CallExtrasTest extends TelecomSystemTest {

    public final static String EXTRA_KEY_STR = "STRINGKEY";
    public final static String EXTRA_KEY_STR2 = "BLAHTEST";
    public final static String EXTRA_KEY_INT = "INTKEY";
    public final static String EXTRA_KEY_BOOL = "BOOLKEY";
    public final static String EXTRA_VALUE_STR = "socks";
    public final static String EXTRA_VALUE2_STR = "mozzarella";
    public final static int EXTRA_VALUE_INT = 1234;

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();
    }

    @Override
    @After
    public void tearDown() throws Exception {
        super.tearDown();
    }

    /**
     * Tests setting extras on the connection side and ensuring they are propagated through to
     * the InCallService.
     *
     * @throws Exception
     */
    @MediumTest
    @Test
    public void testCsPutExtras() throws Exception {
        // Get a call up and running.
        IdPair ids = startAndMakeActiveIncomingCall("650-555-1212",
                mPhoneAccountA0.getAccountHandle(), mConnectionServiceFixtureA);

        // Communicate extras from the ConnectionService to the InCallService.
        Bundle extras = new Bundle();
        extras.putString(EXTRA_KEY_STR, EXTRA_VALUE_STR);
        extras.putInt(EXTRA_KEY_INT, EXTRA_VALUE_INT);

        Connection connection = mConnectionServiceFixtureA.mLatestConnection;
        connection.putExtras(extras);
        mInCallServiceFixtureX.waitForUpdate();
        assertTrue(mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(
                EXTRA_KEY_STR));
        assertTrue(mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(
                EXTRA_KEY_INT));
    }

    /**
     * Tests setting extras on the connection side and ensuring they are propagated through to
     * the InCallService.
     *
     * @throws Exception
     */
    @MediumTest
    @Test
    public void testCsPutBooleanExtra() throws Exception {
        // Get a call up and running.
        IdPair ids = startAndMakeActiveIncomingCall("650-555-1212",
                mPhoneAccountA0.getAccountHandle(), mConnectionServiceFixtureA);

        Connection connection = mConnectionServiceFixtureA.mLatestConnection;

        Bundle newExtras = new Bundle();
        newExtras.putBoolean(EXTRA_KEY_BOOL, true);
        connection.putExtras(newExtras);
        mInCallServiceFixtureX.waitForUpdate();
        assertTrue(mInCallServiceFixtureX.getCall(ids.mCallId).getExtras()
                .containsKey(EXTRA_KEY_BOOL));
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().getBoolean(EXTRA_KEY_BOOL));
    }

    /**
     * Tests setting extras on the connection side and ensuring they are propagated through to
     * the InCallService.
     *
     * @throws Exception
     */
    @MediumTest
    @Test
    public void testCsPutIntExtra() throws Exception {
        // Get a call up and running.
        IdPair ids = startAndMakeActiveIncomingCall("650-555-1212",
                mPhoneAccountA0.getAccountHandle(), mConnectionServiceFixtureA);

        Connection connection = mConnectionServiceFixtureA.mLatestConnection;
        Bundle newExtras = new Bundle();
        newExtras.putInt(EXTRA_KEY_INT, EXTRA_VALUE_INT);
        connection.putExtras(newExtras);
        mInCallServiceFixtureX.waitForUpdate();
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_INT));
        assertEquals(EXTRA_VALUE_INT,
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().getInt(EXTRA_KEY_INT));
    }

    /**
     * Tests setting extras on the connection side and ensuring they are propagated through to
     * the InCallService.
     *
     * @throws Exception
     */
    @MediumTest
    @Test
    public void testCsPutStringExtra() throws Exception {
        // Get a call up and running.
        IdPair ids = startAndMakeActiveIncomingCall("650-555-1212",
                mPhoneAccountA0.getAccountHandle(), mConnectionServiceFixtureA);

        Connection connection = mConnectionServiceFixtureA.mLatestConnection;
        Bundle newExtras = new Bundle();
        newExtras.putString(EXTRA_KEY_STR, EXTRA_VALUE_STR);
        connection.putExtras(newExtras);

        mInCallServiceFixtureX.waitForUpdate();
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_STR));
        assertEquals(EXTRA_VALUE_STR,
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().getString(EXTRA_KEY_STR));
    }

    /**
     * Tests remove extras on the connection side and ensuring the removal is reflected in the
     * InCallService.
     *
     * @throws Exception
     */
    @MediumTest
    @Test
    public void testCsRemoveExtra() throws Exception {
        // Get a call up and running."STRING"
        IdPair ids = startAndMakeActiveIncomingCall("650-555-1212",
                mPhoneAccountA0.getAccountHandle(), mConnectionServiceFixtureA);

        // Add something.
        Connection connection = mConnectionServiceFixtureA.mLatestConnection;
        Bundle newExtras = new Bundle();
        newExtras.putString(EXTRA_KEY_STR2, EXTRA_VALUE_STR);
        newExtras.putString(EXTRA_KEY_STR, EXTRA_VALUE_STR);
        connection.putExtras(newExtras);
        mInCallServiceFixtureX.waitForUpdate();
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_STR));
        assertEquals(EXTRA_VALUE_STR,
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().getString(EXTRA_KEY_STR));

        // Take it away.
        connection.removeExtras(new ArrayList<String>(Arrays.asList(EXTRA_KEY_STR)));
        mInCallServiceFixtureX.waitForUpdate();
        assertFalse(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_STR));
        assertTrue(mInCallServiceFixtureX.getCall(ids.mCallId).getExtras()
                .containsKey(EXTRA_KEY_STR2));
    }

    /**
     * Tests putting a new value for an existing extras key.
     *
     * @throws Exception
     */
    @MediumTest
    @Test
    public void testCsUpdateExisting() throws Exception {
        // Get a call up and running.
        IdPair ids = startAndMakeActiveIncomingCall("650-555-1212",
                mPhoneAccountA0.getAccountHandle(), mConnectionServiceFixtureA);

        Connection connection = mConnectionServiceFixtureA.mLatestConnection;

        // Communicate extras from the ConnectionService to the InCallService.
        Bundle extras = new Bundle();
        extras.putString(EXTRA_KEY_STR, EXTRA_VALUE_STR);
        extras.putInt(EXTRA_KEY_INT, EXTRA_VALUE_INT);
        connection.putExtras(extras);
        mInCallServiceFixtureX.waitForUpdate();
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_STR));
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_INT));

        Bundle newExtras = connection.getExtras();
        newExtras.putString(EXTRA_KEY_STR, EXTRA_VALUE2_STR);
        connection.putExtras(newExtras);
        mInCallServiceFixtureX.waitForUpdate();
        assertEquals(EXTRA_VALUE2_STR,
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().getString(EXTRA_KEY_STR));
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_INT));
    }

    /**
     * Tests ability of the deprecated setExtras method to detect changes to the extras bundle
     * and merge these changes into the telecom extras.  The old setExtras worked by just replacing
     * the entire extras bundle, so we need to ensure that we can properly handle cases where an
     * API user has added or removed items from the extras, but still gracefully merge this into the
     * extras maintained for the connection.
     *
     * @throws Exception
     */
    @MediumTest
    @Test
    public void testCsSetExtras() throws Exception {
        // Get a call up and running.
        IdPair ids = startAndMakeActiveIncomingCall("650-555-1212",
                mPhoneAccountA0.getAccountHandle(), mConnectionServiceFixtureA);

        Connection connection = mConnectionServiceFixtureA.mLatestConnection;

        // Set the initial bundle.
        Bundle extras = new Bundle();
        extras.putString(EXTRA_KEY_STR, EXTRA_VALUE_STR);
        extras.putInt(EXTRA_KEY_INT, EXTRA_VALUE_INT);
        connection.setExtras(extras);
        mInCallServiceFixtureX.waitForUpdate();
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_STR));
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_INT));

        // Modify the initial bundle to add a value and remove another.
        extras.putString(EXTRA_KEY_STR2, EXTRA_VALUE2_STR);
        extras.remove(EXTRA_KEY_STR);
        connection.setExtras(extras);
        mInCallServiceFixtureX.waitForUpdate();
        assertFalse(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_STR));
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_INT));
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras()
                        .containsKey(EXTRA_KEY_STR2));
    }

    /**
     * Tests that additions to the extras via an {@link InCallService} are propagated back down to
     * the {@link Connection}.
     *
     * @throws Exception
     */
    @MediumTest
    @Test
    public void testICSPutExtras() throws Exception {
        Bundle extras = new Bundle();
        extras.putString(EXTRA_KEY_STR, EXTRA_VALUE_STR);
        extras.putInt(EXTRA_KEY_INT, EXTRA_VALUE_INT);

        // Get a call up and running.
        IdPair ids = startAndMakeActiveIncomingCall("650-555-1212",
                mPhoneAccountA0.getAccountHandle(), mConnectionServiceFixtureA);
        mInCallServiceFixtureX.mInCallAdapter.putExtras(ids.mCallId, extras);
        mConnectionServiceFixtureA.waitForExtras();

        Connection connection = mConnectionServiceFixtureA.mLatestConnection;
        assertNotNull(connection);
        Bundle connectionExtras = connection.getExtras();
        assertTrue(connectionExtras.containsKey(EXTRA_KEY_STR));
        assertEquals(EXTRA_VALUE_STR, extras.getString(EXTRA_KEY_STR));
        assertTrue(connectionExtras.containsKey(EXTRA_KEY_INT));
        assertEquals(EXTRA_VALUE_INT, extras.getInt(EXTRA_KEY_INT));
    }

    /**
     * A bi-directional test of the extras.  Tests setting extras from both the ConnectionService
     * and InCall side and ensuring the bundles are merged appropriately.
     *
     * @throws Exception
     */
    @LargeTest
    @Test
    public void testExtrasBidirectional() throws Exception {
        // Get a call up and running.
        IdPair ids = startAndMakeActiveIncomingCall("650-555-1212",
                mPhoneAccountA0.getAccountHandle(), mConnectionServiceFixtureA);

        Connection connection = mConnectionServiceFixtureA.mLatestConnection;

        // Set the initial bundle.
        Bundle someExtras = new Bundle();
        someExtras.putString(EXTRA_KEY_STR, EXTRA_VALUE_STR);
        someExtras.putInt(EXTRA_KEY_INT, EXTRA_VALUE_INT);
        connection.setExtras(someExtras);
        mInCallServiceFixtureX.waitForUpdate();
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_STR));
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_INT));

        // From the InCall side, add another key
        Bundle someMoreExtras = new Bundle();
        someMoreExtras.putBoolean(EXTRA_KEY_BOOL, true);
        mInCallServiceFixtureX.mInCallAdapter.putExtras(ids.mCallId, someMoreExtras);
        mConnectionServiceFixtureA.waitForExtras();
        Bundle connectionExtras = connection.getExtras();
        assertTrue(connectionExtras.containsKey(EXTRA_KEY_STR));
        assertTrue(connectionExtras.containsKey(EXTRA_KEY_INT));
        assertTrue(connectionExtras.containsKey(EXTRA_KEY_BOOL));

        // Modify the initial bundle to add a value and remove another.
        someExtras.putString(EXTRA_KEY_STR2, EXTRA_VALUE2_STR);
        someExtras.remove(EXTRA_KEY_STR);
        connection.setExtras(someExtras);
        mInCallServiceFixtureX.waitForUpdate();
        assertFalse(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_STR));
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras().containsKey(EXTRA_KEY_INT));
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras()
                        .containsKey(EXTRA_KEY_STR2));
        assertTrue(
                mInCallServiceFixtureX.getCall(ids.mCallId).getExtras()
                        .containsKey(EXTRA_KEY_BOOL));
    }

    /**
     * Similar to {@link #testCsSetExtras()}, tests to ensure the existing setExtras functionality
     * is maintained.
     *
     * @throws Exception
     */
    @LargeTest
    @Test
    public void testConferenceSetExtras() throws Exception {
        ParcelableCall call = makeConferenceCall(null, null);
        String conferenceId = call.getId();

        Conference conference = mConnectionServiceFixtureA.mLatestConference;
        assertNotNull(conference);

        Bundle someExtras = new Bundle();
        someExtras.putString(EXTRA_KEY_STR, EXTRA_VALUE_STR);
        someExtras.putInt(EXTRA_KEY_INT, EXTRA_VALUE_INT);
        conference.setExtras(someExtras);

        mInCallServiceFixtureX.waitForUpdate();
        assertTrue(
                mInCallServiceFixtureX.getCall(conferenceId).getExtras()
                        .containsKey(EXTRA_KEY_STR));
        assertTrue(
                mInCallServiceFixtureX.getCall(conferenceId).getExtras()
                        .containsKey(EXTRA_KEY_INT));

        someExtras.putString(EXTRA_KEY_STR2, EXTRA_VALUE2_STR);
        someExtras.remove(EXTRA_KEY_INT);
        conference.setExtras(someExtras);

        mInCallServiceFixtureX.waitForUpdate();
        assertTrue(
                mInCallServiceFixtureX.getCall(conferenceId).getExtras()
                        .containsKey(EXTRA_KEY_STR));
        assertFalse(
                mInCallServiceFixtureX.getCall(conferenceId).getExtras()
                        .containsKey(EXTRA_KEY_INT));
        assertTrue(
                mInCallServiceFixtureX.getCall(conferenceId).getExtras()
                        .containsKey(EXTRA_KEY_STR2));
    }

    /**
     * Tests putExtras for conferences.
     *
     * @throws Exception
     */
    @LargeTest
    @FlakyTest(bugId = 117751305)
    @Test
    public void testConferenceExtraOperations() throws Exception {
        ParcelableCall call = makeConferenceCall(null, null);
        String conferenceId = call.getId();
        Conference conference = mConnectionServiceFixtureA.mLatestConference;
        assertNotNull(conference);

        conference.putExtra(EXTRA_KEY_STR, EXTRA_VALUE_STR);
        conference.putExtra(EXTRA_KEY_INT, EXTRA_VALUE_INT);
        conference.putExtra(EXTRA_KEY_BOOL, true);
        mInCallServiceFixtureX.waitForUpdate();

        assertTrue(mInCallServiceFixtureX.getCall(conferenceId).getExtras()
                .containsKey(EXTRA_KEY_STR));
        assertEquals(EXTRA_VALUE_STR,
                mInCallServiceFixtureX.getCall(conferenceId).getExtras().get(EXTRA_KEY_STR));
        assertTrue(
                mInCallServiceFixtureX.getCall(conferenceId).getExtras()
                        .containsKey(EXTRA_KEY_INT));
        assertEquals(EXTRA_VALUE_INT,
                mInCallServiceFixtureX.getCall(conferenceId).getExtras().get(EXTRA_KEY_INT));
        assertEquals(true,
                mInCallServiceFixtureX.getCall(conferenceId).getExtras().get(EXTRA_KEY_BOOL));

        conference.removeExtras(new ArrayList<String>(Arrays.asList(EXTRA_KEY_STR)));
        mInCallServiceFixtureX.waitForUpdate();
        assertFalse(mInCallServiceFixtureX.getCall(conferenceId).getExtras()
                .containsKey(EXTRA_KEY_STR));
    }

    /**
     * Tests communication of extras from an InCallService to a Conference.
     *
     * @throws Exception
     */
    @LargeTest
    @Test
    public void testConferenceICS() throws Exception {
        ParcelableCall call = makeConferenceCall(null, null);
        String conferenceId = call.getId();
        Conference conference = mConnectionServiceFixtureA.mLatestConference;
        mConnectionServiceFixtureA.waitForExtras();

        Bundle someExtras = new Bundle();
        someExtras.putString(EXTRA_KEY_STR, EXTRA_VALUE_STR);
        mInCallServiceFixtureX.mInCallAdapter.putExtras(conferenceId, someExtras);
        mConnectionServiceFixtureA.waitForExtras();

        Bundle conferenceExtras = conference.getExtras();
        assertTrue(conferenceExtras.containsKey(EXTRA_KEY_STR));

        Bundle someMoreExtras = new Bundle();
        someMoreExtras.putString(EXTRA_KEY_STR2, EXTRA_VALUE_STR);
        someMoreExtras.putInt(EXTRA_KEY_INT, EXTRA_VALUE_INT);
        someMoreExtras.putBoolean(EXTRA_KEY_BOOL, true);
        mInCallServiceFixtureX.mInCallAdapter.putExtras(conferenceId, someMoreExtras);
        mConnectionServiceFixtureA.waitForExtras();
        conferenceExtras = conference.getExtras();
        assertTrue(conferenceExtras.containsKey(EXTRA_KEY_STR));
        assertTrue(conferenceExtras.containsKey(EXTRA_KEY_STR2));
        assertTrue(conferenceExtras.containsKey(EXTRA_KEY_INT));
        assertTrue(conferenceExtras.containsKey(EXTRA_KEY_BOOL));

        mInCallServiceFixtureX.mInCallAdapter.removeExtras(conferenceId,
                new ArrayList<String>(Arrays.asList(EXTRA_KEY_STR)));
        mConnectionServiceFixtureA.waitForExtras();
        conferenceExtras = conference.getExtras();
        assertFalse(conferenceExtras.containsKey(EXTRA_KEY_STR));
    }

    /**
     * Tests that EXTRA_TELEMETRY_ID sent from Telecom is intercepted to populate telemetryId
     * and stripped from Connection extras.
     */
    @MediumTest
    @Test
    public void testConnectionTelemetryIdStrippedFromExtras() throws Exception {
        IdPair ids = startAndMakeActiveIncomingCall("650-555-1212",
                mPhoneAccountA0.getAccountHandle(), mConnectionServiceFixtureA);

        Connection connection = mConnectionServiceFixtureA.mLatestConnection;
        assertNotNull(connection);
        int initialTelemetryId = connection.getTelemetryId();
        assertTrue(initialTelemetryId >= 0);

        Bundle extras = new Bundle();
        extras.putString(EXTRA_KEY_STR, EXTRA_VALUE_STR);
        extras.putInt(Connection.EXTRA_TELEMETRY_ID, 777);

        mInCallServiceFixtureX.mInCallAdapter.putExtras(ids.mCallId, extras);
        mConnectionServiceFixtureA.waitForExtras();

        // TelemetryId is immutable once set, so it remains the initialTelemetryId
        assertEquals(initialTelemetryId, connection.getTelemetryId());
        Bundle connectionExtras = connection.getExtras();
        assertNotNull(connectionExtras);
        assertTrue(connectionExtras.containsKey(EXTRA_KEY_STR));
        assertEquals(initialTelemetryId, connectionExtras.getInt(Connection.EXTRA_TELEMETRY_ID));
    }

    /**
     * Tests that EXTRA_TELEMETRY_ID sent from Telecom is intercepted to populate telemetryId
     * and stripped from Conference extras.
     */
    @LargeTest
    @Test
    public void testConferenceTelemetryIdStrippedFromExtras() throws Exception {
        ParcelableCall call = makeConferenceCall(null, null);
        String conferenceId = call.getId();
        Conference conference = mConnectionServiceFixtureA.mLatestConference;
        mConnectionServiceFixtureA.waitForExtras();

        int initialTelemetryId = conference.getTelemetryId();
        assertTrue(initialTelemetryId >= 0);

        Bundle extras = new Bundle();
        extras.putString(EXTRA_KEY_STR, EXTRA_VALUE_STR);
        extras.putInt(Connection.EXTRA_TELEMETRY_ID, 888);

        mInCallServiceFixtureX.mInCallAdapter.putExtras(conferenceId, extras);
        mConnectionServiceFixtureA.waitForExtras();

        // TelemetryId is immutable once set, so it remains the initialTelemetryId
        assertEquals(initialTelemetryId, conference.getTelemetryId());
        Bundle conferenceExtras = conference.getExtras();
        assertNotNull(conferenceExtras);
        assertTrue(conferenceExtras.containsKey(EXTRA_KEY_STR));
        assertEquals(initialTelemetryId, conferenceExtras.getInt(Connection.EXTRA_TELEMETRY_ID));
    }

    /**
     * Tests that Connection.getExtras() returns EXTRA_TELEMETRY_ID when telemetryId is set,
     * and does not return it when telemetryId is -1.
     */
    @SmallTest
    @Test
    public void testConnectionGetExtrasWithTelemetryId() {
        Connection connection = new Connection() {};
        // Initially telemetryId is -1 and extras is null
        assertNull(connection.getExtras());
        assertEquals(-1, connection.getTelemetryId());

        // When telemetry extra is set
        Bundle telemetryExtras = new Bundle();
        telemetryExtras.putInt(Connection.EXTRA_TELEMETRY_ID, 101);
        connection.setExtras(telemetryExtras);
        Bundle extras = connection.getExtras();
        assertNotNull(extras);
        assertEquals(101, connection.getTelemetryId());
        assertEquals(101, extras.getInt(Connection.EXTRA_TELEMETRY_ID));

        // When additional extras are present
        Bundle existingExtras = new Bundle();
        existingExtras.putString("foo", "bar");
        existingExtras.putInt(Connection.EXTRA_TELEMETRY_ID, 101);
        connection.setExtras(existingExtras);
        extras = connection.getExtras();
        assertNotNull(extras);
        assertEquals("bar", extras.getString("foo"));
        assertEquals(101, extras.getInt(Connection.EXTRA_TELEMETRY_ID));
    }

    /**
     * Tests that Conference.getExtras() returns EXTRA_TELEMETRY_ID when telemetryId is set,
     * and does not return it when telemetryId is -1.
     */
    @SmallTest
    @Test
    public void testConferenceGetExtrasWithTelemetryId() {
        Conference conference = new Conference(null) {};
        // Initially telemetryId is -1 and extras is null
        assertNull(conference.getExtras());
        assertEquals(-1, conference.getTelemetryId());

        // Set telemetryId
        conference.setTelemetryId(202);
        Bundle extras = conference.getExtras();
        assertNotNull(extras);
        assertEquals(202, extras.getInt(Connection.EXTRA_TELEMETRY_ID));

        // When existing extras are present
        Bundle existingExtras = new Bundle();
        existingExtras.putString("baz", "qux");
        conference.setExtras(existingExtras);
        extras = conference.getExtras();
        assertNotNull(extras);
        assertEquals("qux", extras.getString("baz"));
        assertEquals(202, extras.getInt(Connection.EXTRA_TELEMETRY_ID));
    }

    /**
     * Tests that Call.Details.getExtras() returns EXTRA_TELEMETRY_ID when telemetryId is set.
     */
    @SmallTest
    @Test
    public void testCallDetailsGetExtrasWithTelemetryId() {
        ParcelableCall parcelableCallWithoutTelemetryId =
                new ParcelableCall.ParcelableCallBuilder()
                        .setId("call1")
                        .setConferenceableCallIds(Collections.emptyList())
                        .setTelemetryId(-1)
                        .createParcelableCall();
        Call.Details detailsWithoutTelemetryId =
                Call.Details.createFromParcelableCall(parcelableCallWithoutTelemetryId);
        assertNull(detailsWithoutTelemetryId.getExtras());

        ParcelableCall parcelableCallWithTelemetryId =
                new ParcelableCall.ParcelableCallBuilder()
                        .setId("call2")
                        .setConferenceableCallIds(Collections.emptyList())
                        .setTelemetryId(303)
                        .createParcelableCall();
        Call.Details detailsWithTelemetryId =
                Call.Details.createFromParcelableCall(parcelableCallWithTelemetryId);
        Bundle extras = detailsWithTelemetryId.getExtras();
        assertNotNull(extras);
        assertEquals(303, extras.getInt(Connection.EXTRA_TELEMETRY_ID));

        Bundle existingExtras = new Bundle();
        existingExtras.putString("key1", "val1");
        ParcelableCall parcelableCallWithExistingExtras =
                new ParcelableCall.ParcelableCallBuilder()
                        .setId("call3")
                        .setConferenceableCallIds(Collections.emptyList())
                        .setExtras(existingExtras)
                        .setTelemetryId(303)
                        .createParcelableCall();
        Call.Details detailsWithExistingExtras =
                Call.Details.createFromParcelableCall(parcelableCallWithExistingExtras);
        Bundle extrasWithExisting = detailsWithExistingExtras.getExtras();
        assertNotNull(extrasWithExisting);
        assertEquals("val1", extrasWithExisting.getString("key1"));
        assertEquals(303, extrasWithExisting.getInt(Connection.EXTRA_TELEMETRY_ID));
    }

    /**
     * Tests that ConnectionRequest.getExtras() returns EXTRA_TELEMETRY_ID when telemetryId is set.
     */
    @SmallTest
    @Test
    public void testConnectionRequestGetExtrasWithTelemetryId() {
        ConnectionRequest requestWithoutTelemetryId = new ConnectionRequest.Builder()
                .setTelemetryId(-1)
                .build();
        assertNull(requestWithoutTelemetryId.getExtras());

        ConnectionRequest requestWithTelemetryId = new ConnectionRequest.Builder()
                .setTelemetryId(404)
                .build();
        Bundle extras = requestWithTelemetryId.getExtras();
        assertNotNull(extras);
        assertEquals(404, extras.getInt(Connection.EXTRA_TELEMETRY_ID));

        Bundle existingExtras = new Bundle();
        existingExtras.putString("k1", "v1");
        ConnectionRequest requestWithExistingExtras = new ConnectionRequest.Builder()
                .setExtras(existingExtras)
                .setTelemetryId(404)
                .build();
        Bundle extrasWithExisting = requestWithExistingExtras.getExtras();
        assertNotNull(extrasWithExisting);
        assertEquals("v1", extrasWithExisting.getString("k1"));
        assertEquals(404, extrasWithExisting.getInt(Connection.EXTRA_TELEMETRY_ID));

        // Test mutating extras returned by getExtras() is preserved
        extrasWithExisting.putString("k2", "v2");
        assertEquals("v2", requestWithExistingExtras.getExtras().getString("k2"));
    }
}
