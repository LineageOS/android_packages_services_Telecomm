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
 * limitations under the License.
 */

package com.android.server.telecom.metrics;

import static com.android.server.telecom.TelecomStatsLog.CALL_STATS;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__ACCOUNT_TYPE__ACCOUNT_MANAGED;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__ACCOUNT_TYPE__ACCOUNT_SELFMANAGED;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__ACCOUNT_TYPE__ACCOUNT_SIM;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__ACCOUNT_TYPE__ACCOUNT_UNKNOWN;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__ACCOUNT_TYPE__ACCOUNT_VOIP_API;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__ACCOUNT_TYPE__ACCOUNT_NON_TELECOM_VOIP;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__ACCOUNT_TYPE__ACCOUNT_NON_TELECOM_VOIP_WITH_TELECOM_SUPPORT;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__CALL_DIRECTION__DIR_INCOMING;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__CALL_DIRECTION__DIR_OUTGOING;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__CALL_DIRECTION__DIR_UNKNOWN;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__DISCONNECT_CAUSE__ERROR_VOIP_APP;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__RAT_ON_END__NETWORK_TYPE_WIFI;
import static com.android.server.telecom.TelecomStatsLog.CALL_STATS__RAT_ON_END__NETWORK_TYPE_SATELLITE;

import com.android.internal.telecom.flags.Flags;

import android.annotation.NonNull;
import android.app.StatsManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Looper;
import android.telecom.Log;
import android.telecom.PhoneAccount;
import android.telephony.TelephonyManager;
import android.util.StatsEvent;

import androidx.annotation.VisibleForTesting;

import com.android.server.telecom.Call;
import com.android.server.telecom.TelecomStatsLog;
import com.android.server.telecom.nano.PulledAtomsClass;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class CallStats extends TelecomPulledAtom {
    private static final String TAG = CallStats.class.getSimpleName();

    private static final String FILE_NAME = "call_stats";
    private static final int MAX_DURATIONS_SIZE = 10;
    private final Set<String> mOngoingCallsWithoutMultipleAudioDevices = new HashSet<>();
    private final Set<String> mOngoingCallsWithMultipleAudioDevices = new HashSet<>();
    private Map<CallStatsKey, CallStatsData> mCallStatsMap = new HashMap<>();
    private boolean mHasMultipleAudioDevices;

    public CallStats(@NonNull Context context, @NonNull Looper looper, boolean isTestMode,
            boolean isGoogleModule) {
        super(context, looper, isTestMode, isGoogleModule);
        loadAtoms();
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    @Override
    public int getTag() {
        return CALL_STATS;
    }

    @Override
    protected String getFileName() {
        return FILE_NAME;
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    @Override
    public synchronized int onPull(final List<StatsEvent> data) {
        if (mPulledAtoms.callStats != null && mPulledAtoms.callStats.length != 0) {
            Arrays.stream(mPulledAtoms.callStats).forEach(v -> data.add(
                    TelecomStatsLog.buildStatsEvent(getTag(),
                            v.getCallDirection(), v.getExternalCall(), v.getEmergencyCall(),
                            v.getMultipleAudioAvailable(), v.getAccountType(), v.getUid(),
                            v.getCount(), v.getAverageDurationMs(), v.getDisconnectCause(),
                            v.getSimultaneousType(), v.getVideoCall(), v.getRatOnEnd(),
                            v.repeatedIntDurations, v.getIsGoogleModule())));
            mCallStatsMap.clear();
            onAggregate();
        }
        return StatsManager.PULL_SUCCESS;
    }

    @Override
    protected synchronized void onLoad() {
        if (mPulledAtoms.callStats != null) {
            for (PulledAtomsClass.CallStats v : mPulledAtoms.callStats) {
                mCallStatsMap.put(new CallStatsKey(v.getCallDirection(),
                        v.getExternalCall(), v.getEmergencyCall(),
                        v.getMultipleAudioAvailable(), v.getAccountType(),
                        v.getUid(), v.getDisconnectCause(), v.getSimultaneousType(),
                        v.getVideoCall(), v.getRatOnEnd()),
                        new CallStatsData(
                                v.getCount(), v.getAverageDurationMs(), v.repeatedIntDurations));
            }
        }
        mLastPulledTimestamps = mPulledAtoms.getCallStatsPullTimestampMillis();
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    @Override
    public synchronized void onAggregate() {
        Log.d(TAG, "onAggregate: %s", mCallStatsMap);
        clearAtoms();
        if (mCallStatsMap.isEmpty()) {
            return;
        }
        mPulledAtoms.setCallStatsPullTimestampMillis(mLastPulledTimestamps);
        mPulledAtoms.callStats = new PulledAtomsClass.CallStats[mCallStatsMap.size()];
        int[] index = new int[1];
        mCallStatsMap.forEach((k, v) -> {
            mPulledAtoms.callStats[index[0]] = new PulledAtomsClass.CallStats();
            mPulledAtoms.callStats[index[0]].setCallDirection(k.mDirection);
            mPulledAtoms.callStats[index[0]].setExternalCall(k.mIsExternal);
            mPulledAtoms.callStats[index[0]].setEmergencyCall(k.mIsEmergency);
            mPulledAtoms.callStats[index[0]].setMultipleAudioAvailable(k.mIsMultipleAudioAvailable);
            mPulledAtoms.callStats[index[0]].setAccountType(k.mAccountType);
            mPulledAtoms.callStats[index[0]].setUid(k.mUid);
            mPulledAtoms.callStats[index[0]].setDisconnectCause(k.mCause);
            mPulledAtoms.callStats[index[0]].setSimultaneousType(k.mSimultaneousType);
            mPulledAtoms.callStats[index[0]].setVideoCall(k.mHasVideoCall);
            mPulledAtoms.callStats[index[0]].setRatOnEnd(k.mRat);
            mPulledAtoms.callStats[index[0]].setCount(v.mCount);
            mPulledAtoms.callStats[index[0]].setAverageDurationMs(v.mAverageDuration);
            mPulledAtoms.callStats[index[0]].repeatedIntDurations = v.mDurations.stream()
                    .mapToInt(Integer::intValue).toArray();
            mPulledAtoms.callStats[index[0]].setIsGoogleModule(mIsGoogleModule);
            index[0]++;
        });
        save(DELAY_FOR_PERSISTENT_MILLIS);
    }

    public void log(int direction, boolean isExternal, boolean isEmergency,
        boolean isMultipleAudioAvailable, int accountType, int uid, int duration) {
        log(direction, isExternal, isEmergency, isMultipleAudioAvailable, accountType, uid,
                0, 0, false, 0, duration);
    }

    public void log(int direction, boolean isExternal, boolean isEmergency,
            boolean isMultipleAudioAvailable, int accountType, int uid,
            int disconnectCause, int simultaneousType, boolean hasVideoCall,
            int rat, int duration) {
        post(() -> {
            synchronized (this) {
                logInternal(direction, isExternal, isEmergency, isMultipleAudioAvailable,
                        accountType, uid, disconnectCause, simultaneousType, hasVideoCall, rat,
                        duration);
            }
        });
    }

    private void logInternal(int direction, boolean isExternal, boolean isEmergency,
            boolean isMultipleAudioAvailable, int accountType, int uid,
            int disconnectCause, int simultaneousType, boolean hasVideoCall,
            int rat, int duration) {
        CallStatsKey key = new CallStatsKey(direction, isExternal, isEmergency,
                isMultipleAudioAvailable, accountType, uid, disconnectCause, simultaneousType,
                hasVideoCall, rat);
        CallStatsData data = mCallStatsMap.computeIfAbsent(key, k -> new CallStatsData(0, 0));
        data.add(duration);
        onAggregate();
    }

    public void onCallStart(Call call) {
        post(() -> {
            synchronized (this) {
                if (mHasMultipleAudioDevices) {
                    mOngoingCallsWithMultipleAudioDevices.add(call.getId());
                } else {
                    mOngoingCallsWithoutMultipleAudioDevices.add(call.getId());
                }
            }
        });
    }

    public void onCallEnd(Call call) {
        final int duration = (int) (call.getAgeMillis());
        post(() -> {
            synchronized (this) {
                int rat = TelephonyManager.NETWORK_TYPE_UNKNOWN;
                if (mContext.getPackageManager().hasSystemFeature(
                        PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS)) {
                    TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
                    if (tm != null) {
                        rat = tm.getVoiceNetworkType();
                        if (rat == TelephonyManager.NETWORK_TYPE_UNKNOWN) {
                            rat = tm.getDataNetworkType();
                        }
                    }
                }
                ConnectivityManager cm = mContext.getSystemService(ConnectivityManager.class);
                if (cm != null) {
                    boolean hasWifi = false;
                    boolean hasSatellite = false;
                    Network[] networks = cm.getAllNetworks();
                    if (networks != null) {
                        for (Network network : networks) {
                            NetworkCapabilities nc = cm.getNetworkCapabilities(network);
                            if (nc != null && nc.hasCapability(
                                                NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                                    hasWifi = true;
                                }
                                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_SATELLITE)) {
                                    hasSatellite = true;
                                }
                            }
                        }
                    }
                    if (hasWifi) {
                        rat |= CALL_STATS__RAT_ON_END__NETWORK_TYPE_WIFI;
                        Log.i(TAG, "Call end RAT updated with WIFI");
                    } else if (hasSatellite) {
                        rat |= CALL_STATS__RAT_ON_END__NETWORK_TYPE_SATELLITE;
                        Log.i(TAG, "Call end RAT updated with SATELLITE INTERNET");
                    }
                }
                final boolean hasMultipleAudioDevices =
                        mOngoingCallsWithMultipleAudioDevices.remove(call.getId());
                mOngoingCallsWithoutMultipleAudioDevices.remove(call.getId());
                final int direction = call.isIncoming() ? CALL_STATS__CALL_DIRECTION__DIR_INCOMING
                        : (call.isOutgoing() ? CALL_STATS__CALL_DIRECTION__DIR_OUTGOING
                        : CALL_STATS__CALL_DIRECTION__DIR_UNKNOWN);
                final int accountType = getAccountType(call.getPhoneAccountFromHandle());
                int uid = call.getCallingPackageIdentity().mCallingPackageUid;
                try {
                    uid = mContext.getPackageManager().getApplicationInfo(
                            call.getTargetPhoneAccount().getComponentName().getPackageName(), 0)
                            .uid;
                } catch (Exception e) {
                    Log.i(TAG, "failed to get the uid for " + e);
                }

                int disconnectCauseCode = call.getDisconnectCause().getCode();
                if (Flags.allowVoipDisconnectCauseError()
                        && disconnectCauseCode == android.telecom.DisconnectCause.ERROR
                        && call.isDisconnectedByApp()) {
                    disconnectCauseCode = CALL_STATS__DISCONNECT_CAUSE__ERROR_VOIP_APP;
                }

                logInternal(direction, call.isExternalCall(), call.isEmergencyCall(),
                        hasMultipleAudioDevices, accountType, uid,
                        disconnectCauseCode,
                        call.getSimultaneousType(), call.hasVideoCall(), rat, duration);
            }
        });
    }

    /**
     * Used for logging non-telecom calls that have no associated {@link Call}.  This is inferred
     * from the {@link com.android.server.telecom.CallAudioWatchdog}.
     *
     * @param hasTelecomSupport {@code true} if the app making the non-telecom call has Telecom
     *                                      support (i.e. has a phone account};
     *                                      {@code false} otherwise.
     * @param uid The uid of the app making the call.
     * @param durationMillis The duration of the call, in millis.
     */
    public void onNonTelecomCallEnd(final boolean hasTelecomSupport, final int uid,
            final long durationMillis) {
        post(() -> {
            synchronized (this) {
                logInternal(CALL_STATS__CALL_DIRECTION__DIR_UNKNOWN,
                    false /* isExternalCall */,
                    false /* isEmergencyCall */,
                    false /* hasMultipleAudioDevices  */,
                    hasTelecomSupport
                        ? CALL_STATS__ACCOUNT_TYPE__ACCOUNT_NON_TELECOM_VOIP_WITH_TELECOM_SUPPORT
                        : CALL_STATS__ACCOUNT_TYPE__ACCOUNT_NON_TELECOM_VOIP,
                    uid, 0, 0, false, 0, (int) durationMillis);
            }
        });
    }

    private int getAccountType(PhoneAccount account) {
        if (account == null) {
            return CALL_STATS__ACCOUNT_TYPE__ACCOUNT_UNKNOWN;
        }
        if (account.hasCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)) {
            return account.hasCapabilities(
                    PhoneAccount.CAPABILITY_SUPPORTS_TRANSACTIONAL_OPERATIONS)
                    ? CALL_STATS__ACCOUNT_TYPE__ACCOUNT_VOIP_API
                    : CALL_STATS__ACCOUNT_TYPE__ACCOUNT_SELFMANAGED;
        }
        if (account.hasCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)) {
            return account.hasCapabilities(
                    PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION)
                    ? CALL_STATS__ACCOUNT_TYPE__ACCOUNT_SIM
                    : CALL_STATS__ACCOUNT_TYPE__ACCOUNT_MANAGED;
        }
        return CALL_STATS__ACCOUNT_TYPE__ACCOUNT_UNKNOWN;
    }

    public void onAudioDevicesChange(boolean hasMultipleAudioDevices) {
        post(() -> {
            synchronized (this) {
                if (mHasMultipleAudioDevices != hasMultipleAudioDevices) {
                    mHasMultipleAudioDevices = hasMultipleAudioDevices;
                    if (mHasMultipleAudioDevices) {
                        mOngoingCallsWithMultipleAudioDevices.addAll(
                                mOngoingCallsWithoutMultipleAudioDevices);
                        mOngoingCallsWithoutMultipleAudioDevices.clear();
                    }
                }
            }
        });
    }

    static class CallStatsKey {
        final int mDirection;
        final boolean mIsExternal;
        final boolean mIsEmergency;
        final boolean mIsMultipleAudioAvailable;
        final int mAccountType;
        final int mUid;
        final int mCause;
        final int mSimultaneousType;
        final boolean mHasVideoCall;
        final int mRat;

        CallStatsKey(int direction, boolean isExternal, boolean isEmergency,
            boolean isMultipleAudioAvailable, int accountType, int uid) {
            this(direction, isExternal, isEmergency, isMultipleAudioAvailable, accountType, uid,
                    0, 0, false, 0);
        }

        CallStatsKey(int direction, boolean isExternal, boolean isEmergency,
                boolean isMultipleAudioAvailable, int accountType, int uid,
                int cause, int simultaneousType, boolean hasVideoCall) {
            this(direction, isExternal, isEmergency, isMultipleAudioAvailable, accountType, uid,
                    cause, simultaneousType, hasVideoCall, 0);
        }

        CallStatsKey(int direction, boolean isExternal, boolean isEmergency,
                boolean isMultipleAudioAvailable, int accountType, int uid,
                int cause, int simultaneousType, boolean hasVideoCall, int rat) {
            mDirection = direction;
            mIsExternal = isExternal;
            mIsEmergency = isEmergency;
            mIsMultipleAudioAvailable = isMultipleAudioAvailable;
            mAccountType = accountType;
            mUid = uid;
            mCause = cause;
            mSimultaneousType = simultaneousType;
            mHasVideoCall = hasVideoCall;
            mRat = rat;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof CallStatsKey obj)) {
                return false;
            }
            return this.mDirection == obj.mDirection && this.mIsExternal == obj.mIsExternal
                    && this.mIsEmergency == obj.mIsEmergency
                    && this.mIsMultipleAudioAvailable == obj.mIsMultipleAudioAvailable
                    && this.mAccountType == obj.mAccountType && this.mUid == obj.mUid
                    && this.mCause == obj.mCause && this.mSimultaneousType == obj.mSimultaneousType
                    && this.mHasVideoCall == obj.mHasVideoCall && this.mRat == obj.mRat;
        }

        @Override
        public int hashCode() {
            return Objects.hash(mDirection, mIsExternal, mIsEmergency, mIsMultipleAudioAvailable,
                    mAccountType, mUid, mCause, mSimultaneousType, mHasVideoCall, mRat);
        }

        @Override
        public String toString() {
            return "[CallStatsKey: mDirection=" + mDirection + ", mIsExternal=" + mIsExternal
                    + ", mIsEmergency=" + mIsEmergency + ", mIsMultipleAudioAvailable="
                    + mIsMultipleAudioAvailable + ", mAccountType=" + mAccountType + ", mUid="
                    + mUid + ", mCause=" + mCause + ", mScType=" + mSimultaneousType
                    + ", mHasVideoCall =" + mHasVideoCall + ", mRat =" + mRat + "]";
        }
    }

    static class CallStatsData {

        int mCount;
        int mAverageDuration;
        List<Integer> mDurations;

        CallStatsData(int count, int averageDuration) {
            this(count, averageDuration, new int[0]);
        }

        CallStatsData(int count, int averageDuration, int[] durations) {
            mCount = count;
            mAverageDuration = averageDuration;
            mDurations = new ArrayList<>();
            if (durations != null) {
                for (int duration : durations) {
                    mDurations.add(duration);
                }
            }
        }

        void add(int duration) {
            mCount++;
            mAverageDuration += (duration - mAverageDuration) / mCount;
            if (mDurations.size() < MAX_DURATIONS_SIZE) {
                mDurations.add(duration);
            }
        }

        @Override
        public String toString() {
            return "[CallStatsData: mCount=" + mCount + ", mAverageDuration:" + mAverageDuration
                    + ", mDurations=" + mDurations + "]";
        }
    }
}
