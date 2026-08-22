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

import android.telecom.DisconnectCause;

/**
 * Container for tracking foundational call session telemetry metrics dimensions.
 */
public class CallSessionMetrics {
    // App Connection Events
    public static final int APP_CONNECTION_EVENT_UNKNOWN = 0;
    public static final int APP_CONNECTION_EVENT_NEW_CALL_CREATED = 1;
    public static final int APP_CONNECTION_EVENT_BIND_CONNECTION_SERVICE = 2;
    public static final int APP_CONNECTION_EVENT_NOTIFY_CONNECTION_SERVICE_BOUND = 3;
    public static final int APP_CONNECTION_EVENT_CREATE_CONNECTION_COMPLETE = 4;
    public static final int APP_CONNECTION_EVENT_UI_INCALL_SERVICE_BOUND = 5;
    public static final int APP_CONNECTION_EVENT_NONUI_INCALL_SERVICE_BOUND = 6;

    // Call Setup Failure Causes
    public static final int CALL_SETUP_FAILURE_UNSPECIFIED = 0;
    public static final int CALL_SETUP_FAILURE_INCOMING_UNSPECIFIED = 1;
    public static final int CALL_SETUP_FAILURE_INCOMING_SECURITY_EXCEPTION = 2;
    public static final int CALL_SETUP_FAILURE_INCOMING_NO_ROOM = 3;
    public static final int CALL_SETUP_FAILURE_INCOMING_NOT_PERMITTED = 4;
    public static final int CALL_SETUP_FAILURE_INCOMING_CONNECTION_SERVICE_BINDING_FAILURE = 5;
    public static final int CALL_SETUP_FAILURE_INCOMING_CONNECTION_SERVICE_TIMEOUT = 6;
    public static final int CALL_SETUP_FAILURE_INCOMING_INCALL_SERVICE_BINDING_FAILURE = 7;
    public static final int CALL_SETUP_FAILURE_INCOMING_INCALL_SERVICE_TIMEOUT = 8;
    public static final int CALL_SETUP_FAILURE_INCOMING_CALL_FILTERING_TIMEOUT = 9;
    public static final int CALL_SETUP_FAILURE_INCOMING_CALL_FILTERING_CRASH = 10;

    public static final int CALL_SETUP_FAILURE_OUTGOING_UNSPECIFIED = 11;
    public static final int CALL_SETUP_FAILURE_OUTGOING_SECURITY_EXCEPTION = 12;
    public static final int CALL_SETUP_FAILURE_OUTGOING_NO_PHONE_ACCOUNTS = 13;
    public static final int CALL_SETUP_FAILURE_OUTGOING_NO_ROOM = 14;
    public static final int CALL_SETUP_FAILURE_OUTGOING_CALL_REDIRECT_ERROR = 15;
    public static final int CALL_SETUP_FAILURE_OUTGOING_NOT_PERMITTED = 16;
    public static final int CALL_SETUP_FAILURE_OUTGOING_CONNECTION_SERVICE_BINDING_FAILURE = 17;
    public static final int CALL_SETUP_FAILURE_OUTGOING_CONNECTION_SERVICE_TIMEOUT = 18;
    public static final int CALL_SETUP_FAILURE_OUTGOING_INCALL_SERVICE_BINDING_FAILURE = 19;
    public static final int CALL_SETUP_FAILURE_OUTGOING_INCALL_SERVICE_TIMEOUT = 20;
    public static final int CALL_SETUP_FAILURE_OUTGOING_PHONE_ACCOUNT_SELECTION_CANCELLED = 21;
    public static final int CALL_SETUP_FAILURE_OUTGOING_PHONE_ACCOUNT_SELECTION_TIMEOUT = 22;
    public static final int CALL_SETUP_FAILURE_OUTGOING_CALL_REDIRECTION_TIMEOUT = 23;
    public static final int CALL_SETUP_FAILURE_OUTGOING_AUDIO_FOCUS_DENIED = 24;
    public static final int CALL_SETUP_FAILURE_OUTGOING_CALL_REDIRECTION_USER_CANCELED = 25;
    public static final int CALL_SETUP_FAILURE_OUTGOING_CS_CREATION_FAILED = 26;

    // Call Filtering Results
    public static final int CALL_FILTERING_RESULT_UNSPECIFIED = 0;
    public static final int CALL_FILTERING_RESULT_ALLOWED = 1;
    public static final int CALL_FILTERING_RESULT_BLOCKED_SYSTEM_NUMBER = 2;
    public static final int CALL_FILTERING_RESULT_BLOCKED_SYSTEM_CRITERIA = 3;
    public static final int CALL_FILTERING_RESULT_DIRECT_TO_VOICEMAIL = 4;
    public static final int CALL_FILTERING_RESULT_SUPPRESSED_BY_DND = 5;
    public static final int CALL_FILTERING_RESULT_BLOCKED_BY_SCREENING_APP = 6;
    public static final int CALL_FILTERING_RESULT_BLOCKED_BY_CARRIER = 7;
    public static final int CALL_FILTERING_RESULT_SCREEN_VIA_AUDIO = 8;
    public static final int CALL_FILTERING_RESULT_REJECTED_AS_MISSED = 9;
    public static final int CALL_FILTERING_RESULT_BLOCKED_AS_SPAM = 10;

    // Missed Reasons
    public static final int MISSED_REASON_UNSPECIFIED = 0;
    public static final int MISSED_REASON_NOT_MISSED = 1;
    public static final int MISSED_REASON_AUTO_EMERGENCY_CALL = 2;
    public static final int MISSED_REASON_AUTO_MAXIMUM_RINGING = 3;
    public static final int MISSED_REASON_AUTO_MAXIMUM_DIALING = 4;
    public static final int MISSED_REASON_AUTO_UNWANTED = 5;
    public static final int MISSED_REASON_USER_NO_ANSWER = 6;
    public static final int MISSED_REASON_USER_SHORT_RING = 7;
    public static final int MISSED_REASON_USER_DND_MODE = 8;
    public static final int MISSED_REASON_USER_LOW_RING_VOLUME = 9;
    public static final int MISSED_REASON_USER_NO_VIBRATE = 10;
    public static final int MISSED_REASON_USER_CALL_SCREENING_SERVICE_SILENCED = 11;
    public static final int MISSED_REASON_USER_CALL_FILTERS_TIMEOUT = 12;
    public static final int MISSED_REASON_USER_NEVER_RANG = 13;

    private int mTelemetryId = -1;

    // Creation dimensions
    private boolean mIsEmergency = false;
    private boolean mIsVideo = false;
    private boolean mIsRtt = false;
    private boolean mIsStartedByCallIntent = false;
    private int mDirection = 0; // Call.CALL_DIRECTION_UNKNOWN

    // Call filtering dimensions
    private int mCallFilteringResult = 0;
    private long mMissedCallReason = 0;

    // Audio state dimensions
    private boolean mIsMutedInitially = false;
    private int mInitialAudioRoute = 0;
    private int mLastAudioRoute = 0;

    // Setup failure and disconnection dimensions
    private int mCallSetupFailureCause = 0;
    private DisconnectCause mDisconnectCause = null;
    private int mLastAppConnectionEvent = APP_CONNECTION_EVENT_UNKNOWN;

    public CallSessionMetrics() {}

    public int getTelemetryId() {
        return mTelemetryId;
    }

    public void setTelemetryId(int telemetryId) {
        mTelemetryId = telemetryId;
    }

    public boolean isEmergency() {
        return mIsEmergency;
    }

    public void setIsEmergency(boolean isEmergency) {
        mIsEmergency = isEmergency;
    }

    public boolean isVideo() {
        return mIsVideo;
    }

    public void setIsVideo(boolean isVideo) {
        mIsVideo = isVideo;
    }

    public boolean isRtt() {
        return mIsRtt;
    }

    public void setIsRtt(boolean isRtt) {
        mIsRtt = isRtt;
    }

    public boolean isStartedByCallIntent() {
        return mIsStartedByCallIntent;
    }

    public void setIsStartedByCallIntent(boolean isStartedByCallIntent) {
        mIsStartedByCallIntent = isStartedByCallIntent;
    }

    public int getDirection() {
        return mDirection;
    }

    public void setDirection(int direction) {
        mDirection = direction;
    }

    public int getCallFilteringResult() {
        return mCallFilteringResult;
    }

    public void setCallFilteringResult(int callFilteringResult) {
        mCallFilteringResult = callFilteringResult;
    }

    public long getMissedCallReason() {
        return mMissedCallReason;
    }

    public void setMissedCallReason(long missedCallReason) {
        mMissedCallReason = missedCallReason;
    }

    public boolean isMutedInitially() {
        return mIsMutedInitially;
    }

    public void setIsMutedInitially(boolean isMutedInitially) {
        mIsMutedInitially = isMutedInitially;
    }

    public int getInitialAudioRoute() {
        return mInitialAudioRoute;
    }

    public void setInitialAudioRoute(int initialAudioRoute) {
        mInitialAudioRoute = initialAudioRoute;
    }

    public int getLastAudioRoute() {
        return mLastAudioRoute;
    }

    public void setLastAudioRoute(int lastAudioRoute) {
        mLastAudioRoute = lastAudioRoute;
    }

    public void updateAudioRoute(int route) {
        if (route != 0) {
            if (mInitialAudioRoute == 0) {
                mInitialAudioRoute = route;
            }
            mLastAudioRoute = route;
        }
    }

    public int getCallSetupFailureCause() {
        return mCallSetupFailureCause;
    }

    public void setCallSetupFailureCause(int callSetupFailureCause) {
        mCallSetupFailureCause = callSetupFailureCause;
    }

    public DisconnectCause getDisconnectCause() {
        return mDisconnectCause;
    }

    public void setDisconnectCause(DisconnectCause disconnectCause) {
        mDisconnectCause = disconnectCause;
    }

    public int getLastAppConnectionEvent() {
        return mLastAppConnectionEvent;
    }

    public void setLastAppConnectionEvent(int lastAppConnectionEvent) {
        mLastAppConnectionEvent = lastAppConnectionEvent;
    }
}
