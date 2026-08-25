package com.android.server.telecom.tests;

import static com.android.server.telecom.TelecomSystem.SyncRoot;

import static junit.framework.Assert.assertEquals;
import static junit.framework.Assert.assertFalse;
import static junit.framework.Assert.assertNotNull;
import static junit.framework.Assert.assertNull;
import static junit.framework.Assert.assertTrue;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import android.content.ComponentName;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.UserHandle;
import android.telecom.Connection;
import android.telecom.ParcelableCall;
import android.telecom.PhoneAccountHandle;
import android.telephony.ims.ImsCallProfile;

import androidx.test.filters.SmallTest;

import com.android.server.telecom.Call;
import com.android.server.telecom.CallState;
import com.android.server.telecom.CallerInfoLookupHelper;
import com.android.server.telecom.CallsManager;
import com.android.server.telecom.ClockProxy;
import com.android.server.telecom.ParcelableCallUtils;
import com.android.server.telecom.PhoneAccountRegistrar;
import com.android.server.telecom.PhoneNumberUtilsAdapter;
import com.android.server.telecom.ui.ToastFactory;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@RunWith(JUnit4.class)
public class ParcelableCallUtilsTest extends TelecomTestCase {

    private SyncRoot mLock = new SyncRoot() {};
    @Mock private ClockProxy mClockProxy;
    @Mock private ToastFactory mToastProxy;
    @Mock private CallsManager mCallsManager;
    @Mock private CallerInfoLookupHelper mCallerInfoLookupHelper;
    @Mock private PhoneNumberUtilsAdapter mPhoneNumberUtilsAdapter;
    @Mock private PhoneAccountRegistrar mPhoneAccountRegistrar;
    private Call mCall;

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();
        MockitoAnnotations.initMocks(this);
        when(mClockProxy.currentTimeMillis()).thenReturn(System.currentTimeMillis());
        when(mClockProxy.elapsedRealtime()).thenReturn(SystemClock.elapsedRealtime());
        when(mCallsManager.getCallerInfoLookupHelper()).thenReturn(mCallerInfoLookupHelper);
        when(mCallsManager.getPhoneAccountRegistrar()).thenReturn(mPhoneAccountRegistrar);
        when(mCallsManager.getCurrentUserHandle()).thenReturn(UserHandle.CURRENT);
        when(mPhoneAccountRegistrar.getPhoneAccountUnchecked(any())).thenReturn(null);
        when(mComponentContextFixture.getTelephonyManager().isEmergencyNumber(any()))
                .thenReturn(false);
        mCall = new Call("1",
                mContext /* context */,
                mCallsManager,
                mLock,
                null /* ConnectionServiceRepository */,
                mPhoneNumberUtilsAdapter,
                Uri.fromParts("tel", "6505551212", null),
                null /* GatewayInfo */,
                null /* connectionMgr */,
                new PhoneAccountHandle(
                        ComponentName.unflattenFromString("com.test/Class"), "test"),
                Call.CALL_DIRECTION_INCOMING,
                false /* shouldAttachToExistingConnection */,
                false /* isConference */,
                mClockProxy /* ClockProxy */,
                mToastProxy,
                mFeatureFlags,
                -1 /* telemetryId */);
    }

    @Override
    @After
    public void tearDown() throws Exception {
        super.tearDown();
    }

    @SmallTest
    @Test
    public void testParcelForNonSystemDialer() {
        mCall.putConnectionServiceExtras(getSomeExtras());
        ParcelableCall call = ParcelableCallUtils.toParcelableCall(mCall,
                false /* includevideoProvider */,
                null /* phoneAccountRegistrar */,
                false /* supportsExternalCalls */,
                false /* includeRttCall */,
                false /* isForSystemDialer */);

        Bundle parceledExtras = call.getExtras();
        assertFalse(parceledExtras.containsKey(Connection.EXTRA_SIP_INVITE));
        assertFalse(parceledExtras.containsKey(Connection.EXTRA_TELEMETRY_ID));
        assertTrue(parceledExtras.containsKey(ImsCallProfile.EXTRA_IS_BUSINESS_CALL));
        assertFalse(parceledExtras.containsKey("SomeExtra"));
        assertTrue(parceledExtras.containsKey(Connection.EXTRA_CALL_SUBJECT));
    }

    @SmallTest
    @Test
    public void testParcelForSystemDialer() {
        mCall.putConnectionServiceExtras(getSomeExtras());
        ParcelableCall call = ParcelableCallUtils.toParcelableCall(mCall,
                false /* includevideoProvider */,
                null /* phoneAccountRegistrar */,
                false /* supportsExternalCalls */,
                false /* includeRttCall */,
                true /* isForSystemDialer */);

        Bundle parceledExtras = call.getExtras();
        assertTrue(parceledExtras.containsKey(Connection.EXTRA_SIP_INVITE));
        assertTrue(parceledExtras.containsKey(Connection.EXTRA_TELEMETRY_ID));
        assertTrue(parceledExtras.containsKey(ImsCallProfile.EXTRA_IS_BUSINESS_CALL));
        assertTrue(parceledExtras.containsKey("SomeExtra"));
        assertTrue(parceledExtras.containsKey(Connection.EXTRA_CALL_SUBJECT));
    }

    @SmallTest
    @Test
    public void testParcelForSystemCallScreening() {
        mCall.putConnectionServiceExtras(getSomeExtras());
        ParcelableCall call = ParcelableCallUtils.toParcelableCallForScreening(mCall,
                true /* isPartOfSystemDialer */,
                true /* hasReadPrivilegedPhoneStatePermission */);

        Bundle parceledExtras = call.getExtras();
        assertTrue(parceledExtras.containsKey(Connection.EXTRA_SIP_INVITE));
        assertTrue(parceledExtras.containsKey(ImsCallProfile.EXTRA_IS_BUSINESS_CALL));
        assertFalse(parceledExtras.containsKey("SomeExtra"));
        assertFalse(parceledExtras.containsKey(Connection.EXTRA_CALL_SUBJECT));

        assertNotNull(call.getAccountHandle());
    }

    @SmallTest
    @Test
    public void testParcelForSystemNonSystemCallScreening() {
        mCall.putConnectionServiceExtras(getSomeExtras());
        ParcelableCall call = ParcelableCallUtils.toParcelableCallForScreening(mCall,
                false /* isPartOfSystemDialer */,
                false /* hasReadPrivilegedPhoneStatePermission */);

        Bundle parceledExtras = call.getExtras();
        assertFalse(parceledExtras.containsKey(Connection.EXTRA_SIP_INVITE));
        assertFalse(parceledExtras.containsKey(ImsCallProfile.EXTRA_IS_BUSINESS_CALL));
        assertFalse(parceledExtras.containsKey("SomeExtra"));
        assertFalse(parceledExtras.containsKey(Connection.EXTRA_CALL_SUBJECT));

        assertNull(call.getAccountHandle());
    }

    @SmallTest
    @Test
    public void testVerificationStatusParcelingForScreening() {
        checkVerStatParcelingForCallScreening(Connection.VERIFICATION_STATUS_NOT_VERIFIED, false,
                false);
        checkVerStatParcelingForCallScreening(Connection.VERIFICATION_STATUS_NOT_VERIFIED, true,
                false);
        checkVerStatParcelingForCallScreening(Connection.VERIFICATION_STATUS_PASSED, false,
                false);
        checkVerStatParcelingForCallScreening(Connection.VERIFICATION_STATUS_PASSED, true,
                false);
        checkVerStatParcelingForCallScreening(Connection.VERIFICATION_STATUS_FAILED, false,
                false);
        checkVerStatParcelingForCallScreening(Connection.VERIFICATION_STATUS_FAILED, true,
                false);
    }

    @SmallTest
    @Test
    public void testVerificationStatusParcelingForDialer() {
        checkVerStatParcelingForDialer(Connection.VERIFICATION_STATUS_NOT_VERIFIED, false);
        checkVerStatParcelingForDialer(Connection.VERIFICATION_STATUS_NOT_VERIFIED, true);
        checkVerStatParcelingForDialer(Connection.VERIFICATION_STATUS_PASSED, false);
        checkVerStatParcelingForDialer(Connection.VERIFICATION_STATUS_PASSED, true);
        checkVerStatParcelingForDialer(Connection.VERIFICATION_STATUS_FAILED, false);
        checkVerStatParcelingForDialer(Connection.VERIFICATION_STATUS_FAILED, true);
    }

    @SmallTest
    @Test
    public void testTreatCallStateAnsweredAsActive() {
        int prevCallState = mCall.getState();
        mCall.setState(CallState.ANSWERED, null);
        // Verify that if we're parceling the call for the BT ICS that we translate the call state
        // to ACTIVE.
        ParcelableCall call = ParcelableCallUtils.toParcelableCall(mCall,
                false /* includeVideoProvider */, null /* phoneAccountRegistrar */,
                false /* supportsExternalCalls */, -1 /* overrideState */,
                null, false /* includeRttCall */, false /* isForSystemInCallService */,
                true /* isBluetoothInCallService */);
        // Verify that setting call state to ANSWERED is processed as ACTIVE from telecom fwk
        assertEquals(call.getState(), android.telecom.Call.STATE_ACTIVE);
        // Now verify that if we're not parceling the call for the BT ICS that we continue to
        // translate the call state to RINGING.
        ParcelableCall call2 = ParcelableCallUtils.toParcelableCall(mCall,
                false /* includeVideoProvider */, null /* phoneAccountRegistrar */,
                false /* supportsExternalCalls */, -1 /* overrideState */,
                null, false /* includeRttCall */, false /* isForSystemInCallService */,
                false /* isBluetoothInCallService */);
        // Verify that setting call state to ANSWERED is processed as RINGING from telecom fwk
        assertEquals(call2.getState(), android.telecom.Call.STATE_RINGING);
        // Restore call state after test verification
        mCall.setState(prevCallState, null);
    }

    private void checkVerStatParcelingForCallScreening(int connectionVerificationStatus,
            boolean isForSystemDialer, boolean hasReadPrivilegedPhoneStatePermission) {
        mCall.setCallerNumberVerificationStatus(connectionVerificationStatus);
        ParcelableCall call = ParcelableCallUtils.toParcelableCallForScreening(mCall,
                isForSystemDialer /* isPartOfSystemDialer */,
                hasReadPrivilegedPhoneStatePermission);
        assertEquals(connectionVerificationStatus, call.getCallerNumberVerificationStatus());
    }

    private void checkVerStatParcelingForDialer(int connectionVerificationStatus,
            boolean isForSystemDialer) {
        mCall.setCallerNumberVerificationStatus(connectionVerificationStatus);
        ParcelableCall call = ParcelableCallUtils.toParcelableCall(mCall,
                false /* includevideoProvider */,
                null /* phoneAccountRegistrar */,
                false /* supportsExternalCalls */,
                false /* includeRttCall */,
                isForSystemDialer /* isForSystemDialer */);
        assertEquals(connectionVerificationStatus, call.getCallerNumberVerificationStatus());
    }

    private Bundle getSomeExtras() {
        Bundle extras = new Bundle();
        extras.putString(Connection.EXTRA_SIP_INVITE, "scary data");
        extras.putInt(Connection.EXTRA_TELEMETRY_ID, 42);
        extras.putString("SomeExtra", "Extra Extra");
        extras.putString(Connection.EXTRA_CALL_SUBJECT, "Blah");
        extras.putBoolean(ImsCallProfile.EXTRA_IS_BUSINESS_CALL, true);
        return extras;
    }
}
