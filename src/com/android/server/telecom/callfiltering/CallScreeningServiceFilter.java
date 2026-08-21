/*
 * Copyright (C) 2019 The Android Open Source Project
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

package com.android.server.telecom.callfiltering;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.IBinder;
import android.os.RemoteException;
import android.provider.CallLog;
import android.telecom.Log;
import android.telecom.ParcelableCallResponse;
import android.telecom.TelecomManager;
import android.telecom.flags.Flags;

import com.android.internal.telecom.ICallScreeningAdapter;
import com.android.internal.telecom.ICallScreeningService;
import com.android.server.telecom.flags.FeatureFlags;
import com.android.server.telecom.metrics.CallSessionMetrics;
import com.android.server.telecom.AppLabelProxy;
import com.android.server.telecom.Call;
import com.android.server.telecom.CallScreeningServiceHelper;
import com.android.server.telecom.LogUtils;
import com.android.server.telecom.ParcelableCallUtils;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

public class CallScreeningServiceFilter extends CallFilter {
    public static final int PACKAGE_TYPE_CARRIER = 0;
    public static final int PACKAGE_TYPE_DEFAULT_DIALER = 1;
    public static final int PACKAGE_TYPE_USER_CHOSEN = 2;
    public static final int PACKAGE_TYPE_OEM = 3;
    public static final long CALL_SCREENING_FILTER_TIMEOUT = 5000;

    private final Call mCall;
    private final String mPackageName;
    private final int mPackageType;
    private final PackageManager mPackageManager;
    private final Context mContext;
    private final CharSequence mAppName;
    private final ParcelableCallUtils.Converter mParcelableCallUtilsConverter;
    private final FeatureFlags mFeatureFlags;
    private final Object mLock = new Object();
    // Lock on mLock to ensure consistency across threads.
    private CallScreeningServiceConnection mConnection;

    private class CallScreeningAdapter extends ICallScreeningAdapter.Stub {
        private CompletableFuture<CallFilteringResult> mResultFuture;

        public CallScreeningAdapter(CompletableFuture<CallFilteringResult> resultFuture) {
            mResultFuture = resultFuture;
        }

        @Override
        public void onScreeningResponse(String callId, ComponentName componentName,
                ParcelableCallResponse callResponse) {
            if (callResponse == null) {
                Log.w(this, "Null responses are only supposed to happen for outgoing calls");
                return;
            }
            if (callResponse.shouldDisallowCall()) {
                disallowCall(callId, componentName, callResponse);
            } else if (callResponse.shouldSilenceCall()) {
                silenceCall(callId, componentName, callResponse);
            } else if (callResponse.shouldScreenCallViaAudioProcessing()) {
                screenCallFurther(callId, componentName, callResponse);
            } else {
                allowCall(callId, componentName, callResponse);
            }
        }

        public void allowCall(String callId, ComponentName componentName,
                ParcelableCallResponse response) {
            long token = Binder.clearCallingIdentity();
            Log.startSession("NCSSF.aC");
            try {
                if (mCall == null || (!mCall.getId().equals(callId))) {
                    Log.w(this, "allowCall, unknown call id: %s", callId);
                }
                if (com.android.internal.telecom.flags.Flags
                        .extractTelecomCallSessionMetrics() && mCall != null
                        && mCall.getCallSessionMetrics() != null) {
                    mCall.getCallSessionMetrics().setCallFilteringResult(
                            CallSessionMetrics.CALL_FILTERING_RESULT_ALLOWED);
                }
                CallFilteringResult result = new CallFilteringResult.Builder()
                        .setShouldAllowCall(true)
                        .setShouldReject(false)
                        .setShouldSilence(false)
                        .setShouldAddToCallLog(mPriorStageResult.shouldAddToCallLog)
                        .setShouldShowNotification(mPriorStageResult.shouldShowNotification)
                        .setCallScreeningAppName(mAppName)
                        .setCallScreeningComponentName(componentName.flattenToString())
                        .setCallScreeningResponse(response, isSystemDialer())
                        .setContactExists(mPriorStageResult.contactExists)
                        .build();
                Log.addEvent(mCall, LogUtils.Events.SCREENING_COMPLETED, result);
                mResultFuture.complete(result);
            } finally {
                unbindCallScreeningService();
                Binder.restoreCallingIdentity(token);
                Log.endSession();
            }
        }

        private void recordDisallowCallFilteringResult(ParcelableCallResponse response) {
            if (com.android.internal.telecom.flags.Flags
                    .extractTelecomCallSessionMetrics()
                    && mCall != null && mCall.getCallSessionMetrics() != null) {
                int filteringResult;
                if (mPackageType == PACKAGE_TYPE_CARRIER) {
                    filteringResult = CallSessionMetrics
                            .CALL_FILTERING_RESULT_BLOCKED_BY_CARRIER;
                } else if (Flags.rejectAsMissedApi() && response.shouldRejectAsMissed()) {
                    filteringResult = CallSessionMetrics
                            .CALL_FILTERING_RESULT_REJECTED_AS_MISSED;
                } else {
                    filteringResult = CallSessionMetrics
                            .CALL_FILTERING_RESULT_BLOCKED_BY_SCREENING_APP;
                }
                mCall.getCallSessionMetrics().setCallFilteringResult(filteringResult);
            }
        }

        public void disallowCall(String callId, ComponentName componentName,
                ParcelableCallResponse response) {
            long token = Binder.clearCallingIdentity();
            Log.startSession("NCSSF.dC");
            try {
                if (mCall != null && mCall.getId().equals(callId)) {
                    recordDisallowCallFilteringResult(response);
                    CallFilteringResult result = new CallFilteringResult.Builder()
                            .setShouldAllowCall(false)
                            .setShouldReject(response.shouldRejectCall())
                            .setShouldSilence(false)
                            .setShouldAddToCallLog(!response.shouldSkipCallLog()
                                    || packageTypeShouldAdd(mPackageType))
                            .setShouldShowNotification(!response.shouldSkipNotification())
                            .setShouldRejectAsMissed(Flags.rejectAsMissedApi()
                                    && response.shouldRejectAsMissed())
                            .setCallBlockReason(CallLog.Calls.BLOCK_REASON_CALL_SCREENING_SERVICE)
                            .setCallScreeningAppName(mAppName)
                            .setCallScreeningComponentName(componentName.flattenToString())
                            .setCallScreeningResponse(response, isSystemDialer())
                            .setContactExists(mPriorStageResult.contactExists)
                            .build();
                    Log.addEvent(mCall, LogUtils.Events.SCREENING_COMPLETED, result);
                    mResultFuture.complete(result);
                } else {
                    Log.w(this, "disallowCall, unknown call id: %s", callId);
                    mResultFuture.complete(mPriorStageResult);
                }
            } finally {
                unbindCallScreeningService();
                Log.endSession();
                Binder.restoreCallingIdentity(token);
            }
        }

        public void silenceCall(String callId, ComponentName componentName,
                ParcelableCallResponse response) {
            long token = Binder.clearCallingIdentity();
            Log.startSession("NCSSF.sC");
            try {
                if (mCall != null && mCall.getId().equals(callId)) {
                    if (com.android.internal.telecom.flags.Flags
                            .extractTelecomCallSessionMetrics()
                            && mCall.getCallSessionMetrics() != null) {
                        mCall.getCallSessionMetrics().setCallFilteringResult(
                                CallSessionMetrics.CALL_FILTERING_RESULT_ALLOWED);
                        mCall.getCallSessionMetrics().setMissedCallReason(
                                CallLog.Calls.USER_MISSED_CALL_SCREENING_SERVICE_SILENCED);
                    }
                    CallFilteringResult result = new CallFilteringResult.Builder()
                            .setShouldAllowCall(true)
                            .setShouldReject(false)
                            .setShouldSilence(true)
                            .setShouldAddToCallLog(true)
                            .setShouldShowNotification(true)
                            .setCallScreeningResponse(response, isSystemDialer())
                            .setCallScreeningAppName(mAppName)
                            .setCallScreeningComponentName(componentName.flattenToString())
                            .setContactExists(mPriorStageResult.contactExists)
                            .build();
                    Log.addEvent(mCall, LogUtils.Events.SCREENING_COMPLETED, result);
                    mResultFuture.complete(result);
                } else {
                    Log.w(this, "silenceCall, unknown call id: %s", callId);
                    mResultFuture.complete(mPriorStageResult);
                }
            } finally {
                unbindCallScreeningService();
                Log.endSession();
                Binder.restoreCallingIdentity(token);
            }
        }

        public void screenCallFurther(String callId, ComponentName componentName,
                ParcelableCallResponse response) {
            if (mPackageType != PACKAGE_TYPE_DEFAULT_DIALER) {
                throw new SecurityException("Only the default/system dialer may request screen via"
                    + "background call audio");
            }
            // Enforce CAPTURE_AUDIO_OUTPUT permission before initiating further screening
            mContext.enforceCallingPermission(
                    Manifest.permission.CAPTURE_AUDIO_OUTPUT,
                    "screenCallFurther - requires CAPTURE_AUDIO_OUTPUT");
            long token = Binder.clearCallingIdentity();
            Log.startSession("NCSSF.sCF");

            try {
                if (mCall != null && mCall.getId().equals(callId)) {
                    if (com.android.internal.telecom.flags.Flags
                            .extractTelecomCallSessionMetrics()
                            && mCall.getCallSessionMetrics() != null) {
                        mCall.getCallSessionMetrics().setCallFilteringResult(
                                CallSessionMetrics.CALL_FILTERING_RESULT_SCREEN_VIA_AUDIO);
                    }
                    CallFilteringResult result = new CallFilteringResult.Builder()
                            .setShouldAllowCall(true)
                            .setShouldReject(false)
                            .setShouldSilence(false)
                            .setShouldScreenViaAudio(true)
                            .setCallScreeningAppName(mAppName)
                            .setCallScreeningComponentName(componentName.flattenToString())
                            .setCallScreeningResponse(response, isSystemDialer())
                            .setContactExists(mPriorStageResult.contactExists)
                            .build();
                    Log.addEvent(mCall, LogUtils.Events.SCREENING_COMPLETED, result);
                    mResultFuture.complete(result);
                } else {
                    Log.w(this, "screenCallFurther, unknown call id: %s", callId);
                    mResultFuture.complete(mPriorStageResult);
                }
            } finally {
                unbindCallScreeningService();
                Log.endSession();
                Binder.restoreCallingIdentity(token);
            }
        }
    }

    private class CallScreeningServiceConnection implements ServiceConnection {
        private CompletableFuture<CallFilteringResult> mResultFuture;

        public CallScreeningServiceConnection(CompletableFuture<CallFilteringResult> resultFuture) {
            mResultFuture = resultFuture;
        }

        @Override
        public void onServiceConnected(ComponentName componentName, IBinder service) {
            ICallScreeningService callScreeningService =
                    ICallScreeningService.Stub.asInterface(service);
            try {
                callScreeningService.screenCall(new CallScreeningAdapter(mResultFuture),
                        mParcelableCallUtilsConverter.
                                toParcelableCallForScreening(mCall, isSystemDialer(),
                                        hasReadPrivilegedPhoneStatePermission()));
            } catch (RemoteException e) {
                Log.e(this, e, "Failed to set the call screening adapter");
                mResultFuture.complete(mPriorStageResult);
            }
            Log.addEvent(mCall, LogUtils.Events.SCREENING_BOUND, componentName);
            Log.i(this, "Binding completed.");
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            mResultFuture.complete(mPriorStageResult);
            Log.i(this, "Service disconnected.");
            unbindCallScreeningService();
        }

        @Override
        public void onBindingDied(ComponentName name) {
            mResultFuture.complete(mPriorStageResult);
            Log.i(this, "Binding died.");
            unbindCallScreeningService();
        }

        @Override
        public void onNullBinding(ComponentName name) {
            mResultFuture.complete(mPriorStageResult);
            Log.i(this, "Null binding.");
            unbindCallScreeningService();
        }
    }

    public CallScreeningServiceFilter(
            Call call,
            String packageName,
            int packageType,
            Context context,
            AppLabelProxy appLabelProxy,
            ParcelableCallUtils.Converter parcelableCallUtilsConverter,
            FeatureFlags featureFlags) {
        super();
        mCall = call;
        mPackageName = packageName;
        mPackageType = packageType;
        mContext = context;
        mPackageManager = mContext.getPackageManager();
        mAppName = appLabelProxy.getAppLabel(mPackageName,
                mCall.getAssociatedUser());
        mParcelableCallUtilsConverter = parcelableCallUtilsConverter;
        mFeatureFlags = featureFlags;
    }

    @Override
    public CompletionStage<CallFilteringResult> startFilterLookup(
            CallFilteringResult priorStageResult) {
        mPriorStageResult = priorStageResult;
        if (mPackageName == null) {
            return CompletableFuture.completedFuture(priorStageResult);
        }

        if (!priorStageResult.shouldAllowCall) {
            // Call already blocked by other filters, no need to bind to call screening service.
            return CompletableFuture.completedFuture(priorStageResult);
        }

        if (priorStageResult.contactExists && (!hasReadContactsPermission())) {
            // Binding to the call screening service will be skipped if it does NOT hold
            // READ_CONTACTS permission and the number is in the user’s contacts
            return CompletableFuture.completedFuture(priorStageResult);
        }

        CompletableFuture<CallFilteringResult> resultFuture = new CompletableFuture<>();

        synchronized (mLock) {
            bindCallScreeningService(resultFuture);
        }
        return resultFuture;
    }

    @Override
    public String toString() {
        return super.toString() + ": " + mPackageName;
    }

    private boolean hasReadContactsPermission() {
        int permission = PackageManager.PERMISSION_DENIED;
        if (mPackageType == PACKAGE_TYPE_CARRIER || mPackageType == PACKAGE_TYPE_DEFAULT_DIALER
                || mPackageType == PACKAGE_TYPE_OEM) {
            permission = PackageManager.PERMISSION_GRANTED;
        } else if (mPackageManager != null) {
            permission = mPackageManager.checkPermission(Manifest.permission.READ_CONTACTS,
                    mPackageName);
        }
        return permission == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasReadPrivilegedPhoneStatePermission() {
        return mPackageManager != null
                && mPackageManager.checkPermission(Manifest.permission.READ_PRIVILEGED_PHONE_STATE,
                        mPackageName) == PackageManager.PERMISSION_GRANTED;
    }

    private void bindCallScreeningService(
            CompletableFuture<CallFilteringResult> resultFuture) {
        CallScreeningServiceConnection connection = new CallScreeningServiceConnection(
                resultFuture);
        if (!CallScreeningServiceHelper.bindCallScreeningService(mContext,
                mCall.getAssociatedUser(), mPackageName, connection, mFeatureFlags)) {
            Log.i(this, "Call screening service binding failed.");
            resultFuture.complete(mPriorStageResult);
        } else {
            mConnection = connection;
        }
    }

    public void unbindCallScreeningService() {
        synchronized (mLock) {
            try {
                if (mConnection != null) mContext.unbindService(mConnection);
            } catch (IllegalArgumentException e) {
                Log.i(this, "Exception when unbind service %s : %s", mConnection, e.getMessage());
            }
            mConnection = null;
        }
    }

    @Override
    public void cleanup() {
        unbindCallScreeningService();
    }

    private boolean isSystemDialer() {
        if (mPackageType != PACKAGE_TYPE_DEFAULT_DIALER) {
            return false;
        } else {
            return mPackageName.equals(
                    mContext.getSystemService(TelecomManager.class).getSystemDialerPackage());
        }
    }

    private boolean packageTypeShouldAdd(int packageType) {
        return packageType != PACKAGE_TYPE_CARRIER && packageType != PACKAGE_TYPE_OEM;
    }
}
