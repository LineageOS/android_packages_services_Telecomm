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

package com.android.server.telecomui;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.runner.AndroidJUnit4;

import com.android.internal.telecom.flags.Flags;
import com.android.server.telecom.QuickResponseUtils;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@RunWith(AndroidJUnit4.class)
public class QuickResponseUtilsTest {

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Mock private Context mContext;
    @Mock private Context mTelephonyContext;
    @Mock private SharedPreferences mPrefs;
    @Mock private SharedPreferences.Editor mEditor;
    @Mock private SharedPreferences mOldPrefs;
    @Mock private Resources mResources;

    private android.test.mock.MockContentResolver mContentResolver;
    private android.content.ContentProvider mMockProvider;
    private android.content.IContentProvider mMockTransport;

    @Before
    public void setUp() throws Exception {
        MockitoAnnotations.initMocks(this);
        android.content.pm.ApplicationInfo applicationInfo =
                new android.content.pm.ApplicationInfo();
        // Target SDK Version set to 36 (Android 16+ Baklava) to reflect current
        // active release level and enable Mainline process-split checks in unit tests.
        applicationInfo.targetSdkVersion = 36;
        when(mContext.getApplicationInfo()).thenReturn(applicationInfo);

        mContentResolver = new android.test.mock.MockContentResolver(mContext);
        mMockProvider = org.mockito.Mockito.mock(android.content.ContentProvider.class);
        mMockTransport = org.mockito.Mockito.mock(android.content.IContentProvider.class);
        when(mMockProvider.getIContentProvider()).thenReturn(mMockTransport);
        mContentResolver.addProvider(QuickResponseUtils.AUTHORITY_LEGACY_RESPONSES, mMockProvider);

        when(mContext.getContentResolver()).thenReturn(mContentResolver);
        when(mContext.getSharedPreferences(anyString(), anyInt())).thenReturn(mPrefs);
        when(mContext.createPackageContext(anyString(), anyInt())).thenReturn(mTelephonyContext);
        when(mContext.getResources()).thenReturn(mResources);
        when(mTelephonyContext.getSharedPreferences(anyString(), anyInt())).thenReturn(mOldPrefs);
        when(mPrefs.edit()).thenReturn(mEditor);
        when(mEditor.putString(anyString(), anyString())).thenReturn(mEditor);
        when(mEditor.remove(anyString())).thenReturn(mEditor);

        // Default behavior for getString to avoid NPEs
        when(mPrefs.getString(anyString(), anyString()))
                .thenAnswer(invocation -> invocation.getArgument(1));
        when(mOldPrefs.getString(anyString(), anyString()))
                .thenAnswer(invocation -> invocation.getArgument(1));
        when(mResources.getString(anyInt())).thenReturn("Default");
    }

    @Test
    public void testMaybeMigrateLegacyQuickResponses_AlreadyExists() {
        // Setup: Telecom prefs exist
        when(mPrefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1)).thenReturn(true);

        QuickResponseUtils.maybeMigrateLegacyQuickResponses(mContext);

        // Verify no migration
        verify(mEditor, never()).commit();
    }

    @Test
    public void testMaybeResetQuickResponses_ResetNeeded() {
        String defaultResponse = "Default";
        // All values are default, so all should be reset
        when(mPrefs.getString(anyString(), eq(""))).thenReturn(defaultResponse);

        QuickResponseUtils.maybeResetQuickResponses(mContext, mPrefs);

        verify(mEditor, times(4)).remove(anyString());
        verify(mEditor, times(4)).apply();
    }

    @Test
    public void testMaybeResetQuickResponses_NoResetNeeded() {
        String customResponse = "Custom";
        when(mPrefs.getString(anyString(), eq(""))).thenReturn(customResponse);

        QuickResponseUtils.maybeResetQuickResponses(mContext, mPrefs);

        verify(mEditor, never()).remove(anyString());
    }

    @Test
    @EnableFlags(Flags.FLAG_MIGRATE_QUICK_RESPONSES_TO_TELECOM_UI)
    public void testMaybeMigrateLegacyQuickResponses_TelecomMigration() throws Exception {
        // Setup: Telecom prefs empty, Telecom ContentProvider has data
        when(mPrefs.contains(anyString())).thenReturn(false);

        android.os.Bundle bundle = new android.os.Bundle();
        bundle.putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1, "Telecom 1");
        bundle.putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2, "Telecom 2");
        bundle.putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3, "Telecom 3");
        bundle.putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4, "Telecom 4");

        when(mMockTransport.call(
                any(),
                eq(QuickResponseUtils.AUTHORITY_LEGACY_RESPONSES),
                eq(QuickResponseUtils.METHOD_GET_LEGACY_RESPONSES),
                eq(null),
                eq(null)))
                .thenReturn(bundle);

        QuickResponseUtils.maybeMigrateLegacyQuickResponses(mContext);

        // Verify migration from ContentProvider Bundle
        verify(mEditor).putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1, "Telecom 1");
        verify(mEditor).putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2, "Telecom 2");
        verify(mEditor).putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3, "Telecom 3");
        verify(mEditor).putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4, "Telecom 4");
        verify(mEditor, atLeastOnce()).apply();
    }

    @Test
    @EnableFlags(Flags.FLAG_MIGRATE_QUICK_RESPONSES_TO_TELECOM_UI)
    public void testMaybeMigrateLegacyQuickResponses_TelecomMigration_PartialData()
            throws Exception {
        // Setup: Telecom prefs empty, Telecom ContentProvider has only pref_2
        when(mPrefs.contains(anyString())).thenReturn(false);

        android.os.Bundle bundle = new android.os.Bundle();
        bundle.putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2, "Telecom 2");

        when(mMockTransport.call(
                any(),
                eq(QuickResponseUtils.AUTHORITY_LEGACY_RESPONSES),
                eq(QuickResponseUtils.METHOD_GET_LEGACY_RESPONSES),
                eq(null),
                eq(null)))
                .thenReturn(bundle);

        QuickResponseUtils.maybeMigrateLegacyQuickResponses(mContext);

        // Verify migration from ContentProvider Bundle with default fallback for missing keys
        verify(mEditor).putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1, "Default");
        verify(mEditor).putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2, "Telecom 2");
        verify(mEditor).putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3, "Default");
        verify(mEditor).putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4, "Default");
        verify(mEditor, atLeastOnce()).apply();
    }

    @Test
    @DisableFlags(Flags.FLAG_MIGRATE_QUICK_RESPONSES_TO_TELECOM_UI)
    public void testMaybeMigrateLegacyQuickResponses_FallbackWhenFlagDisabled() throws Exception {
        // Setup: Telecom prefs empty, old Telecom prefs contain data
        when(mPrefs.contains(anyString())).thenReturn(false);
        when(mOldPrefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1)).thenReturn(true);
        when(mOldPrefs.getString(eq(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1), anyString()))
                .thenReturn("Old 1");
        when(mOldPrefs.getString(eq(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2), anyString()))
                .thenReturn("Old 2");
        when(mOldPrefs.getString(eq(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3), anyString()))
                .thenReturn("Old 3");
        when(mOldPrefs.getString(eq(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4), anyString()))
                .thenReturn("Old 4");

        QuickResponseUtils.maybeMigrateLegacyQuickResponses(mContext);

        // Verify fallback migration from createPackageContext SharedPreferences
        verify(mEditor).putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1, "Old 1");
        verify(mEditor).putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2, "Old 2");
        verify(mEditor).putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3, "Old 3");
        verify(mEditor).putString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4, "Old 4");
        verify(mEditor, atLeastOnce()).apply();
    }
}
