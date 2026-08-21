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

package com.android.server.telecom.metrics;

import static com.android.server.telecom.TelecomStatsLog.CALL_SESSION;

import android.annotation.NonNull;
import android.app.StatsManager;
import android.content.Context;
import android.os.Looper;
import android.provider.CallLog.Calls;
import android.telecom.CallAudioState;
import android.telecom.DisconnectCause;
import android.telecom.Log;
import android.telecom.PhoneAccount;
import android.util.StatsEvent;

import androidx.annotation.VisibleForTesting;

import com.android.internal.telecom.flags.Flags;
import com.android.server.telecom.Call;
import com.android.server.telecom.CallsManager;
import com.android.server.telecom.TelecomStatsLog;
import com.android.server.telecom.nano.PulledAtomsClass;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pulled atom implementation for logging discrete Telecom Call Sessions.
 */
public class CallSessionStats extends TelecomPulledAtom {
    private static final String TAG = CallSessionStats.class.getSimpleName();
    private static final String FILE_NAME = "call_session_stats";
    private static final int MAX_CALL_SESSIONS = 500;

    private final List<PulledAtomsClass.CallSession> mCallSessionList = new ArrayList<>();

    public CallSessionStats(@NonNull Context context, @NonNull Looper looper,
            boolean isTestMode, boolean isGoogleModule) {
        super(context, looper, isTestMode, isGoogleModule);
        loadAtoms();
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    @Override
    public int getTag() {
        return CALL_SESSION;
    }

    @Override
    protected String getFileName() {
        return FILE_NAME;
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    @Override
    public synchronized int onPull(final List<StatsEvent> data) {
        if (mPulledAtoms.callSession != null && mPulledAtoms.callSession.length != 0) {
            Arrays.stream(mPulledAtoms.callSession).forEach(v -> data.add(
                    TelecomStatsLog.buildStatsEvent(getTag(),
                            v.getMetricId(),
                            v.getIsEmergency(),
                            v.getIsVideo(),
                            v.getIsRtt(),
                            v.getIsStartedByCallIntent(),
                            v.getSimultaneousCallState(),
                            v.getCallInitiationUid(),
                            v.getCallSource(),
                            v.getDirection(),
                            v.getDisconnectCause(),
                            v.getLastAppConnectionEvent(),
                            v.getCallSetupFailureCause(),
                            v.getCallFilteringResult(),
                            v.getIsMutedInitially(),
                            v.getMissedCallReason(),
                            v.getInitialAudioRoute(),
                            v.getLastAudioRoute())));
            mCallSessionList.clear();
            onAggregate();
        }
        return StatsManager.PULL_SUCCESS;
    }

    @Override
    protected synchronized void onLoad() {
        if (mPulledAtoms.callSession != null) {
            mCallSessionList.addAll(Arrays.asList(mPulledAtoms.callSession));
        }
        mLastPulledTimestamps = mPulledAtoms.getCallSessionPullTimestampMillis();
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    @Override
    public synchronized void onAggregate() {
        Log.d(TAG, "onAggregate: %d sessions", mCallSessionList.size());
        clearAtoms();
        if (mCallSessionList.isEmpty()) {
            return;
        }
        mPulledAtoms.setCallSessionPullTimestampMillis(mLastPulledTimestamps);
        mPulledAtoms.callSession = mCallSessionList.toArray(
                new PulledAtomsClass.CallSession[0]);
        save(DELAY_FOR_PERSISTENT_MILLIS);
    }

    public void onCallEnd(Call call) {
        if (!Flags.extractTelecomCallSessionMetrics() || call == null) {
            return;
        }
        post(() -> {
            synchronized (this) {
                logCallSessionInternal(call);
            }
        });
    }

    private void logCallSessionInternal(Call call) {
        CallSessionMetrics sessionMetrics = call.getCallSessionMetrics();
        if (sessionMetrics == null) {
            return;
        }

        PulledAtomsClass.CallSession session = new PulledAtomsClass.CallSession();
        session.setMetricId(sessionMetrics.getTelemetryId());
        session.setIsEmergency(sessionMetrics.isEmergency() || call.isEmergencyCall());
        session.setIsVideo(sessionMetrics.isVideo() || call.hasVideoCall());
        session.setIsRtt(sessionMetrics.isRtt() || call.wasEverRttCall());
        session.setIsStartedByCallIntent(sessionMetrics.isStartedByCallIntent());
        session.setSimultaneousCallState(call.getSimultaneousType());

        int uid = call.getCallingPackageIdentity() != null
                ? call.getCallingPackageIdentity().mCallingPackageUid : -1;
        try {
            if (call.getTargetPhoneAccount() != null
                    && call.getTargetPhoneAccount().getComponentName() != null) {
                uid = mContext.getPackageManager().getApplicationInfo(
                        call.getTargetPhoneAccount().getComponentName().getPackageName(), 0).uid;
            }
        } catch (Exception e) {
            Log.i(TAG, "failed to get the uid for " + e);
        }
        session.setCallInitiationUid(uid);
        session.setCallSource(getAccountType(call.getPhoneAccountFromHandle()));
        session.setDirection(mapDirection(call, sessionMetrics));

        int disconnectCauseCode = sessionMetrics.getDisconnectCause() != null
                ? sessionMetrics.getDisconnectCause().getCode() : DisconnectCause.UNKNOWN;
        session.setDisconnectCause(disconnectCauseCode);
        session.setLastAppConnectionEvent(sessionMetrics.getLastAppConnectionEvent());
        session.setCallSetupFailureCause(sessionMetrics.getCallSetupFailureCause());
        session.setCallFilteringResult(sessionMetrics.getCallFilteringResult());
        session.setIsMutedInitially(sessionMetrics.isMutedInitially());
        long missedReason = call.getMissedReason() != 0
                ? call.getMissedReason() : sessionMetrics.getMissedCallReason();
        session.setMissedCallReason(mapMissedReason(missedReason, disconnectCauseCode));
        session.setInitialAudioRoute(mapAudioRoute(sessionMetrics.getInitialAudioRoute()));
        session.setLastAudioRoute(mapAudioRoute(sessionMetrics.getLastAudioRoute()));

        if (mCallSessionList.size() >= MAX_CALL_SESSIONS) {
            mCallSessionList.remove(0);
        }
        mCallSessionList.add(session);
        onAggregate();
    }

    private int mapDirection(Call call, CallSessionMetrics metrics) {
        if (metrics.getDirection() != 0) {
            return metrics.getDirection();
        }
        if (call.isIncoming()) {
            return 1; // DIR_INCOMING
        } else if (call.isOutgoing()) {
            return 2; // DIR_OUTGOING
        }
        return 0; // DIR_UNKNOWN
    }

    private int getAccountType(PhoneAccount account) {
        if (account == null) {
            return 0; // ACCOUNT_UNKNOWN
        }
        if (account.hasCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)) {
            return account.hasCapabilities(
                    PhoneAccount.CAPABILITY_SUPPORTS_TRANSACTIONAL_OPERATIONS)
                    ? 4 /* ACCOUNT_VOIP_API */
                    : 3 /* ACCOUNT_SELFMANAGED */;
        }
        if (account.hasCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)) {
            return account.hasCapabilities(
                    PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION)
                    ? 1 /* ACCOUNT_SIM */
                    : 2 /* ACCOUNT_MANAGED */;
        }
        return 0; // ACCOUNT_UNKNOWN
    }

    private int mapAudioRoute(int route) {
        if ((route & CallAudioState.ROUTE_EARPIECE) == CallAudioState.ROUTE_EARPIECE) {
            return 5; // CALL_AUDIO_EARPIECE
        } else if ((route & CallAudioState.ROUTE_SPEAKER) == CallAudioState.ROUTE_SPEAKER) {
            return 1; // CALL_AUDIO_PHONE_SPEAKER
        } else if ((route & CallAudioState.ROUTE_BLUETOOTH) == CallAudioState.ROUTE_BLUETOOTH) {
            return 3; // CALL_AUDIO_BLUETOOTH
        } else if ((route & CallAudioState.ROUTE_WIRED_HEADSET)
                == CallAudioState.ROUTE_WIRED_HEADSET) {
            return 6; // CALL_AUDIO_WIRED_HEADSET
        } else if ((route & CallAudioState.ROUTE_STREAMING) == CallAudioState.ROUTE_STREAMING) {
            return 4; // CALL_AUDIO_AUTO
        }
        return 0; // CALL_AUDIO_UNSPECIFIED
    }

    private int mapMissedReason(long missedReason, int disconnectCauseCode) {
        if ((missedReason & Calls.AUTO_MISSED_EMERGENCY_CALL) != 0) {
            return CallSessionMetrics.MISSED_REASON_AUTO_EMERGENCY_CALL;
        }
        if ((missedReason & Calls.AUTO_MISSED_MAXIMUM_RINGING) != 0) {
            return CallSessionMetrics.MISSED_REASON_AUTO_MAXIMUM_RINGING;
        }
        if ((missedReason & Calls.AUTO_MISSED_MAXIMUM_DIALING) != 0) {
            return CallSessionMetrics.MISSED_REASON_AUTO_MAXIMUM_DIALING;
        }
        if ((missedReason & Calls.AUTO_MISSED_UNWANTED) != 0) {
            return CallSessionMetrics.MISSED_REASON_AUTO_UNWANTED;
        }
        if ((missedReason & Calls.USER_MISSED_NO_ANSWER) != 0) {
            return CallSessionMetrics.MISSED_REASON_USER_NO_ANSWER;
        }
        if ((missedReason & Calls.USER_MISSED_SHORT_RING) != 0) {
            return CallSessionMetrics.MISSED_REASON_USER_SHORT_RING;
        }
        if ((missedReason & Calls.USER_MISSED_DND_MODE) != 0) {
            return CallSessionMetrics.MISSED_REASON_USER_DND_MODE;
        }
        if ((missedReason & Calls.USER_MISSED_LOW_RING_VOLUME) != 0) {
            return CallSessionMetrics.MISSED_REASON_USER_LOW_RING_VOLUME;
        }
        if ((missedReason & Calls.USER_MISSED_NO_VIBRATE) != 0) {
            return CallSessionMetrics.MISSED_REASON_USER_NO_VIBRATE;
        }
        if ((missedReason
                & Calls.USER_MISSED_CALL_SCREENING_SERVICE_SILENCED) != 0) {
            return CallSessionMetrics.MISSED_REASON_USER_CALL_SCREENING_SERVICE_SILENCED;
        }
        if ((missedReason & Calls.USER_MISSED_CALL_FILTERS_TIMEOUT) != 0) {
            return CallSessionMetrics.MISSED_REASON_USER_CALL_FILTERS_TIMEOUT;
        }
        if ((missedReason & CallsManager.USER_MISSED_NEVER_RANG) != 0) {
            return CallSessionMetrics.MISSED_REASON_USER_NEVER_RANG;
        }
        if (disconnectCauseCode == DisconnectCause.MISSED) {
            return CallSessionMetrics.MISSED_REASON_UNSPECIFIED;
        }
        return CallSessionMetrics.MISSED_REASON_NOT_MISSED;
    }

    @VisibleForTesting
    public List<PulledAtomsClass.CallSession> getCallSessions() {
        return mCallSessionList;
    }
}
