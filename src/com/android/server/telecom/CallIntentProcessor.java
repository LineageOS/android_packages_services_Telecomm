package com.android.server.telecom;

import static android.content.pm.PackageManager.MATCH_DEFAULT_ONLY;

import android.Manifest;
import com.android.server.telecom.flags.FeatureFlags;
import com.android.server.telecom.ui.UiConstants;
import com.android.server.telecom.metrics.EventStats;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import android.os.ResultReceiver;
import android.os.UserHandle;
import android.os.UserManager;
import android.telecom.Log;
import android.telecom.Logging.Session;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telecom.VideoProfile;
import android.telephony.DisconnectCause;
import android.telephony.PhoneNumberUtils;
import android.widget.Toast;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Single point of entry for all outgoing and incoming calls.
 * {@link com.android.server.telecom.components.UserCallIntentProcessor} serves as a trampoline that
 * captures call intents for individual users and forwards it to the {@link CallIntentProcessor}
 * which interacts with the rest of Telecom, both of which run only as the primary user.
 */
public class CallIntentProcessor {


    public static final String KEY_IS_UNKNOWN_CALL = "is_unknown_call";
    public static final String KEY_IS_INCOMING_CALL = "is_incoming_call";
    public static final String FORWARD_INTENT_TO_PARENT =
            "com.android.internal.app.ForwardIntentToParent";

    /**
     * The user initiating the outgoing call.
     */
    public static final String KEY_INITIATING_USER = "initiating_user";


    private final Context mContext;
    private final CallsManager mCallsManager;
    private final DefaultDialerCache mDefaultDialerCache;
    private final String mTelecomPackageName;
    private final FeatureFlags mFeatureFlags;

    public CallIntentProcessor(Context context, CallsManager callsManager,
            DefaultDialerCache defaultDialerCache, String telecomUiPackageName,
            FeatureFlags featureFlags) {
        this.mContext = context;
        this.mCallsManager = callsManager;
        this.mDefaultDialerCache = defaultDialerCache;
        this.mTelecomPackageName = telecomUiPackageName;
        this.mFeatureFlags = featureFlags;
    }

    public void processIntent(Intent intent, String callingPackage) {
        final boolean isUnknownCall = intent.getBooleanExtra(KEY_IS_UNKNOWN_CALL, false);
        Log.i(this, "onReceive - isUnknownCall: %s", isUnknownCall);

        if (isUnknownCall) {
            processUnknownCallIntent(intent);
        } else {
            processOutgoingCallIntent(intent, callingPackage);
        }
    }

    private Uri getHandleFromOutgoingCallIntent(Intent intent) {
        Uri handle = intent.getData();
        String scheme = handle.getScheme();
        String uriString = handle.getSchemeSpecificPart();

        // Ensure sip URIs dialed using TEL scheme get converted to SIP scheme.
        if (PhoneAccount.SCHEME_TEL.equals(scheme) && PhoneNumberUtils.isUriNumber(uriString)) {
            handle = Uri.fromParts(PhoneAccount.SCHEME_SIP, uriString, null);
        }

        return handle;
    }

    private Bundle getClientExtrasFromOutgoingCallIntent(Intent intent) {
        Bundle clientExtras = null;
        if (intent.hasExtra(TelecomManager.EXTRA_OUTGOING_CALL_EXTRAS)) {
            clientExtras = intent.getBundleExtra(TelecomManager.EXTRA_OUTGOING_CALL_EXTRAS);
        }
        if (clientExtras == null) {
            clientExtras = new Bundle();
        }

        if (intent.hasExtra(TelecomManager.EXTRA_IS_USER_INTENT_EMERGENCY_CALL)) {
            clientExtras.putBoolean(TelecomManager.EXTRA_IS_USER_INTENT_EMERGENCY_CALL,
                    intent.getBooleanExtra(TelecomManager.EXTRA_IS_USER_INTENT_EMERGENCY_CALL,
                            false));
        }

        // Ensure call subject is passed on to the connection service.
        if (intent.hasExtra(TelecomManager.EXTRA_CALL_SUBJECT)) {
            String callsubject = intent.getStringExtra(TelecomManager.EXTRA_CALL_SUBJECT);
            clientExtras.putString(TelecomManager.EXTRA_CALL_SUBJECT, callsubject);
        }

        if (intent.hasExtra(android.telecom.TelecomManager.EXTRA_PRIORITY)) {
            clientExtras.putInt(android.telecom.TelecomManager.EXTRA_PRIORITY, intent.getIntExtra(
                    android.telecom.TelecomManager.EXTRA_PRIORITY,
                            android.telecom.TelecomManager.PRIORITY_NORMAL));
        }

        if (intent.hasExtra(android.telecom.TelecomManager.EXTRA_LOCATION)) {
            clientExtras.putParcelable(android.telecom.TelecomManager.EXTRA_LOCATION,
                    intent.getParcelableExtra(android.telecom.TelecomManager.EXTRA_LOCATION,
                            android.location.Location.class));
        }

        if (intent.hasExtra(android.telecom.TelecomManager.EXTRA_OUTGOING_PICTURE)) {
            clientExtras.putParcelable(android.telecom.TelecomManager.EXTRA_OUTGOING_PICTURE,
                    intent.getParcelableExtra(
                            android.telecom.TelecomManager.EXTRA_OUTGOING_PICTURE, Uri.class));
        }

        final int videoState = intent.getIntExtra( TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE,
                VideoProfile.STATE_AUDIO_ONLY);
        clientExtras.putInt(TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE, videoState);

        return clientExtras;
    }


    /**
     * Processes CALL, CALL_PRIVILEGED, and CALL_EMERGENCY intents.
     *
     * @param intent Call intent containing data about the handle to call.
     * @param callingPackage The package which initiated the outgoing call (if known).
     */
    public void processOutgoingCallIntent(Intent intent, String callingPackage) {
        Uri handle = getHandleFromOutgoingCallIntent(intent);

        PhoneAccountHandle phoneAccountHandle = intent.getParcelableExtra(
                TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, PhoneAccountHandle.class);

        Bundle clientExtras = getClientExtrasFromOutgoingCallIntent(intent);

        if (!mCallsManager.isSelfManaged(phoneAccountHandle,
                intent.getParcelableExtra(KEY_INITIATING_USER, UserHandle.class))) {
            boolean fixedInitiatingUser = fixInitiatingUserIfNecessary(intent);
            // Show the toast to warn user that it is a personal call though initiated in work
            // profile.
            if (fixedInitiatingUser) {
                mContext.getMainExecutor().execute(() ->
                        Toast.makeText(mContext, TelecomResourceId.getString(mContext,
                                "toast_personal_call_msg"), Toast.LENGTH_LONG).show());
            }
        } else {
            Log.i(CallIntentProcessor.class,
                    "processOutgoingCallIntent: skip initiating user check");
        }

        UserHandle initiatingUser = intent.getParcelableExtra(
                KEY_INITIATING_USER, UserHandle.class);

        boolean isPrivilegedDialer = mDefaultDialerCache.isDefaultOrSystemDialer(callingPackage,
                initiatingUser.getIdentifier())
                || (callingPackage != null
                        && UserUtil.getPackageManagerFromUserHandler(mContext, initiatingUser)
                                .checkPermission(Manifest.permission.CALL_PRIVILEGED,
                                                 callingPackage)
                                == PackageManager.PERMISSION_GRANTED);

        if (!mCallsManager.isSelfManaged(phoneAccountHandle, initiatingUser)
                && !TelephonyUtil.shouldProcessAsEmergency(mContext, handle)
                && UserUtil.isPrivateProfile(initiatingUser, mContext)) {
            boolean dialogShown = maybeRedirectToIntentForwarderForPrivate(intent, initiatingUser);
            if (dialogShown) {
                return;
            }
        }

        NewOutgoingCallIntentBroadcaster broadcaster = new NewOutgoingCallIntentBroadcaster(
                mContext, mCallsManager, intent, mCallsManager.getPhoneNumberUtilsAdapter(),
                isPrivilegedDialer, mDefaultDialerCache, new MmiUtils(), mFeatureFlags);

        // If the broadcaster comes back with an immediate error, disconnect and show a dialog.
        NewOutgoingCallIntentBroadcaster.CallDisposition disposition = broadcaster.evaluateCall();
        if (disposition.disconnectCause != DisconnectCause.NOT_DISCONNECTED) {
            showErrorDialog(disposition.disconnectCause);
            return;
        }

        if (disposition.showCallForwardingConfirmationDialog) {
            Intent dialogIntent = new Intent();
            dialogIntent.setClassName(mTelecomPackageName,
                    UiConstants.COMPONENT_CALL_FORWARDING_CONFIRMATION_DIALOG);

            int callerUid = -1;
            if (callingPackage != null) {
                try {
                    callerUid = UserUtil.getPackageManagerFromUserHandler(mContext, initiatingUser)
                            .getPackageUid(callingPackage, 0);
                } catch (PackageManager.NameNotFoundException e) {
                    Log.w(CallIntentProcessor.class,
                            "unable to find the uid for package " + callingPackage);
                }
            } else {
                Log.w(CallIntentProcessor.class,
                        "unable to find the uid for null calling package");
            }
            int finalCallerUid = callerUid;

            Handler handler = new Handler(Looper.getMainLooper());
            ResultReceiver resultReceiver = new ResultReceiver(handler) {
                @Override
                protected void onReceiveResult(int resultCode, Bundle resultData) {
                    Log.i(CallIntentProcessor.class, "onReceiveResult: resultCode=" + resultCode);
                    if (resultCode == UiConstants.DIALOG_RESULT_OK) {
                        mCallsManager.getMetricsController().getEventStats().log(
                                new EventStats.CriticalEvent(
                                        EventStats.ID_CALL_FORWARDING_CONFIRMATION_DIALOG,
                                        finalCallerUid,
                                        EventStats.CAUSE_CALL_FORWARDING_DIALOG_OK));
                        startOutgoingCall(handle, phoneAccountHandle, clientExtras, initiatingUser,
                                intent, callingPackage, broadcaster, disposition);
                    } else if (resultCode == UiConstants.DIALOG_RESULT_CANCEL) {
                        mCallsManager.getMetricsController().getEventStats().log(
                                new EventStats.CriticalEvent(
                                        EventStats.ID_CALL_FORWARDING_CONFIRMATION_DIALOG,
                                        finalCallerUid,
                                        EventStats.CAUSE_CALL_FORWARDING_DIALOG_CANCEL));
                    } else if (resultCode == UiConstants.DIALOG_RESULT_DISMISSED) {
                        mCallsManager.getMetricsController().getEventStats().log(
                                new EventStats.CriticalEvent(
                                        EventStats.ID_CALL_FORWARDING_CONFIRMATION_DIALOG,
                                        finalCallerUid,
                                        EventStats.CAUSE_CALL_FORWARDING_DIALOG_DISMISSED));
                    } else {
                        mCallsManager.getMetricsController().getEventStats().log(
                                new EventStats.CriticalEvent(
                                        EventStats.ID_CALL_FORWARDING_CONFIRMATION_DIALOG,
                                        finalCallerUid,
                                        EventStats.CAUSE_CALL_FORWARDING_DIALOG_UNKNOWN));
                    }
                }
            };

            dialogIntent.putExtra(
                    UiConstants.EXTRA_CALL_FORWARDING_CONFIRMATION_DIALOG_RESULT_RECEIVER,
                    prepareForIpc(resultReceiver));
            dialogIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivityAsUser(dialogIntent, UserHandle.CURRENT);

            // Log dialog shown
            mCallsManager.getMetricsController().getEventStats().log(
                    new EventStats.CriticalEvent(
                            EventStats.ID_CALL_FORWARDING_CONFIRMATION_DIALOG,
                            finalCallerUid,
                            EventStats.CAUSE_CALL_FORWARDING_DIALOG_SHOWN));
        } else {
            startOutgoingCall(handle, phoneAccountHandle, clientExtras, initiatingUser, intent,
                    callingPackage, broadcaster, disposition);
        }
    }

    private void startOutgoingCall(Uri handle, PhoneAccountHandle phoneAccountHandle,
            Bundle clientExtras, UserHandle initiatingUser, Intent intent, String callingPackage,
            NewOutgoingCallIntentBroadcaster broadcaster,
            NewOutgoingCallIntentBroadcaster.CallDisposition disposition) {
        // Send to CallsManager to ensure the InCallUI gets kicked off before the broadcast returns
        CompletableFuture<Call> callFuture = mCallsManager
                .startOutgoingCall(handle, phoneAccountHandle, clientExtras, initiatingUser,
                        intent, callingPackage);

        final Session logSubsession = Log.createSubsession();
        callFuture.thenAccept((call) -> {
            if (call != null) {
                Log.i(CallIntentProcessor.class, "Call for outgoing call - %s", call);
                Log.continueSession(logSubsession, "CIP.sNOCI");
                try {
                    broadcaster.processCall(call, disposition);
                } finally {
                    Log.endSession();
                }
            }
        }).exceptionally(
                e -> {
                    Log.e(CallIntentProcessor.class, e, "Failed to start outgoing call");
                    return null;
                }
        );
    }

    /**
     * Determines if the {@link RoleManager} for the specified user has a role holder for the dialer
     * role.
     * @param user the user to check.
     * @return {@code true} if the dialer role is held by a valid apk that meets the requirements of
     * being a dialer app, {@code false} otherwise.
     */
    private boolean doesUserHaveDialerRoleHolder(UserHandle user) {
        Context userContext = mContext.createContextAsUser(user, 0);
        RoleManager roleManager = userContext.getSystemService(RoleManager.class);
        List<String> roleHolders = roleManager.getRoleHolders(RoleManager.ROLE_DIALER);
        if (roleHolders.isEmpty()) {
            return false;
        }

        String dialerPackage = roleHolders.getFirst();
        try {
            ApplicationInfo info = userContext.getPackageManager()
                    .getApplicationInfo(dialerPackage, 0);
            return info.enabled;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /**
     * If the call is initiated from managed profile but there is no work dialer installed, treat
     * the call is initiated from its parent user.
     *
     * @return whether the initiating user is fixed.
     */
    private boolean fixInitiatingUserIfNecessary(Intent intent) {
        final UserHandle initiatingUser = intent.getParcelableExtra(KEY_INITIATING_USER,
                UserHandle.class);
        if (UserUtil.isManagedProfile(mContext, initiatingUser)) {
            // Note: We used to just check DefaultDialerManager.getInstalledDialerApplications to
            // see if some activity handles the ACTION_DIAL intent.  An OS bug was introduced
            // where we were seeing that a work profile had something handling the ACTION_DIAL
            // intent in the android package, despite none existing. (╯°□°)╯︵ ┻━┻
            // That method was introduced in 2015 when there was no concept of a dialer role and
            // RoleManager.  It is much more reliable to check if the RoleManager reports that
            // there is a role holder for that user instead.  Just because you handle the dial
            // intent it does not mean you are actually a dialer.
            boolean noDialerInstalled = !doesUserHaveDialerRoleHolder(initiatingUser);
            if (noDialerInstalled) {
                final UserManager userManager = mContext.getSystemService(UserManager.class);
                UserHandle parentUserHandle = userManager.getProfileParent(initiatingUser);
                intent.putExtra(KEY_INITIATING_USER, parentUserHandle);

                Log.i(CallIntentProcessor.class, "fixInitiatingUserIfNecessary: no dialer installed"
                        + " for current user; setting initiator to parent %s" + parentUserHandle);
                return true;
            }
        }
        return false;
    }

    public void processIncomingCallIntent(Intent intent) {
        PhoneAccountHandle phoneAccountHandle = intent.getParcelableExtra(
                TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, PhoneAccountHandle.class);

        if (phoneAccountHandle == null) {
            Log.w(CallIntentProcessor.class,
                    "Rejecting incoming call due to null phone account");
            return;
        }
        if (phoneAccountHandle.getComponentName() == null) {
            Log.w(CallIntentProcessor.class,
                    "Rejecting incoming call due to null component name");
            return;
        }

        Bundle clientExtras = null;
        if (intent.hasExtra(TelecomManager.EXTRA_INCOMING_CALL_EXTRAS)) {
            clientExtras = intent.getBundleExtra(TelecomManager.EXTRA_INCOMING_CALL_EXTRAS);
        }
        if (clientExtras == null) {
            clientExtras = new Bundle();
        }

        Log.d(CallIntentProcessor.class,
                "Processing incoming call from connection service [%s]",
                phoneAccountHandle.getComponentName());
        mCallsManager.processIncomingCallIntent(phoneAccountHandle, clientExtras);
    }

    public void processUnknownCallIntent(Intent intent) {
        PhoneAccountHandle phoneAccountHandle = intent.getParcelableExtra(
                TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, PhoneAccountHandle.class);

        if (phoneAccountHandle == null) {
            Log.w(CallIntentProcessor.class, "Rejecting unknown call due to null phone account");
            return;
        }
        if (phoneAccountHandle.getComponentName() == null) {
            Log.w(CallIntentProcessor.class, "Rejecting unknown call due to null component name");
            return;
        }

        mCallsManager.addNewUnknownCall(phoneAccountHandle, intent.getExtras());
    }

    private void showErrorDialog(int errorCode) {
        final Intent errorIntent = new Intent();
        errorIntent.setClassName(mTelecomPackageName, UiConstants.COMPONENT_ERROR_DIALOG);

        CharSequence errorMessage = switch (errorCode) {
            case DisconnectCause.INVALID_NUMBER, DisconnectCause.NO_PHONE_NUMBER_SUPPLIED ->
                    TelecomResourceId.getString(mContext,
                            "outgoing_call_error_no_phone_number_supplied");
            default -> null;
        };
        if (errorMessage != null) {
            errorIntent.putExtra(UiConstants.ERROR_MESSAGE_STRING_EXTRA, errorMessage);
            errorIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivityAsUser(errorIntent, UserHandle.CURRENT);
        }
    }

    private boolean maybeRedirectToIntentForwarderForPrivate(Intent forwardCallIntent,
            UserHandle initiatingUser) {
        // If CALL intent filters are set to SKIP_CURRENT_PROFILE, PM will resolve this to an
        // intent forwarder activity.
        forwardCallIntent.setComponent(null);
        forwardCallIntent.setPackage(null);
        Context userContext = mContext.createContextAsUser(initiatingUser, 0 /* flags */);

        ResolveInfo resolveInfo = userContext.getPackageManager().resolveActivity(
                forwardCallIntent,
                PackageManager.ResolveInfoFlags.of(MATCH_DEFAULT_ONLY));

        if (resolveInfo == null || resolveInfo.activityInfo == null) {
          return false;
        }

        ComponentName componentName = new ComponentName(
            resolveInfo.activityInfo.packageName,
            resolveInfo.activityInfo.name);

        if (!componentName.getShortClassName().equals(FORWARD_INTENT_TO_PARENT)) {
          return false;
        }

        try {
            userContext.startActivity(forwardCallIntent);
            return true;
        } catch (ActivityNotFoundException e) {
            Log.e(CallIntentProcessor.class, e, "Unable to start call intent in the main user");
            return false;
        }
    }

    /**
     * Convert an instance of a "locally-defined" ResultReceiver to an instance of
     * {@link android.os.ResultReceiver} itself, which the receiving process will be able to
     * unmarshall.
     */
    private static <T extends ResultReceiver> ResultReceiver prepareForIpc(T resultReceiver) {
        final Parcel parcel = Parcel.obtain();
        resultReceiver.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        final ResultReceiver ipcFriendly = ResultReceiver.CREATOR.createFromParcel(parcel);
        parcel.recycle();

        return ipcFriendly;
    }
}
