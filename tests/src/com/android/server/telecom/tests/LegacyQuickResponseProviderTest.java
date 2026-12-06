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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.test.runner.AndroidJUnit4;

import com.android.server.telecom.LegacyQuickResponseProvider;
import com.android.server.telecom.QuickResponseUtils;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

/**
 * Unit test suite for {@link LegacyQuickResponseProvider}.
 *
 * <p>Validates the server-side provider endpoint logic in TelecomShim:
 * <ul>
 *   <li>{@code testCall_WithExistingData}: Verifies that legacy preferences are correctly read
 *       and packaged into a Bundle returned by ContentProvider.call().
 *   <li>{@code testCall_NoData}: Verifies that null is returned if no legacy responses exist.
 *   <li>{@code testCall_WrongMethod}: Verifies that unsupported IPC method calls return null.
 * </ul>
 */
@RunWith(AndroidJUnit4.class)
public class LegacyQuickResponseProviderTest extends TelecomTestCase {

    @Mock private SharedPreferences mPrefs;
    private LegacyQuickResponseProvider mProvider;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        MockitoAnnotations.initMocks(this);
        mProvider = new LegacyQuickResponseProvider();

        // Attach the mock context from TelecomTestCase
        mProvider.attachInfo(mContext, null);

        when(mContext.getSharedPreferences(
                QuickResponseUtils.SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE))
                .thenReturn(mPrefs);
    }

    @Test
    public void testCall_WithExistingData() {
        when(mPrefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1)).thenReturn(true);
        when(mPrefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2)).thenReturn(true);
        when(mPrefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3)).thenReturn(true);
        when(mPrefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4)).thenReturn(true);
        when(mPrefs.getString(eq(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1), any()))
                .thenReturn("Resp1");
        when(mPrefs.getString(eq(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2), any()))
                .thenReturn("Resp2");
        when(mPrefs.getString(eq(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3), any()))
                .thenReturn("Resp3");
        when(mPrefs.getString(eq(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4), any()))
                .thenReturn("Resp4");

        Bundle result = mProvider.call(QuickResponseUtils.METHOD_GET_LEGACY_RESPONSES, null, null);

        assertNotNull(result);
        assertEquals("Resp1", result.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1));
        assertEquals("Resp2", result.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2));
        assertEquals("Resp3", result.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3));
        assertEquals("Resp4", result.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4));
    }

    @Test
    public void testCall_NoData() {
        when(mPrefs.contains(anyString())).thenReturn(false);

        Bundle result = mProvider.call(QuickResponseUtils.METHOD_GET_LEGACY_RESPONSES, null, null);

        assertNull(result);
    }

    @Test
    public void testCall_WithPartialData() {
        when(mPrefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1)).thenReturn(false);
        when(mPrefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2)).thenReturn(true);
        when(mPrefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3)).thenReturn(false);
        when(mPrefs.contains(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4)).thenReturn(false);
        when(mPrefs.getString(eq(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2), any()))
                .thenReturn("Resp2");

        Bundle result = mProvider.call(
                QuickResponseUtils.METHOD_GET_LEGACY_RESPONSES, null, null);

        assertNotNull(result);
        assertNull(result.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_1));
        assertEquals("Resp2", result.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_2));
        assertNull(result.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_3));
        assertNull(result.getString(QuickResponseUtils.KEY_CANNED_RESPONSE_PREF_4));
    }

    @Test
    public void testCall_WrongMethod() {
        Bundle result = mProvider.call("someOtherMethod", null, null);
        assertNull(result); // Super returns null
    }

    @Test(expected = SecurityException.class)
    public void testCall_PermissionDenied_ThrowsSecurityException() {
        org.mockito.Mockito.doThrow(new SecurityException("Permission Denied"))
                .when(mContext).enforceCallingOrSelfPermission(
                        eq("com.android.telephonycore.permission.TELECOM_UI_ACCESS"),
                        anyString());

        mProvider.call(QuickResponseUtils.METHOD_GET_LEGACY_RESPONSES, null, null);
    }
}
