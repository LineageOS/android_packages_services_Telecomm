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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.IndentingPrintWriter;

import com.android.server.telecom.OemCallScreeningSettings;

import java.io.StringWriter;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;
import org.mockito.Mock;

@RunWith(JUnit4.class)
public class OemCallScreeningSettingsTest extends TelecomTestCase {

    private OemCallScreeningSettings mOemCallScreeningSettings;

    @Mock Context mMockContext;
    @Mock SharedPreferences mMockSharedPreferences;
    @Mock SharedPreferences.Editor mMockEditor;

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();
        when(mMockContext.getSharedPreferences(anyString(), anyInt()))
                .thenReturn(mMockSharedPreferences);
        when(mMockSharedPreferences.edit()).thenReturn(mMockEditor);
        when(mMockEditor.putBoolean(anyString(), anyBoolean())).thenReturn(mMockEditor);
        when(mMockSharedPreferences.getBoolean(anyString(), eq(true))).thenReturn(true);

        mOemCallScreeningSettings = new OemCallScreeningSettings(mMockContext);
    }

    @Override
    public void tearDown() throws Exception {
        super.tearDown();
    }

    @Test
    public void testDefaultIsEnabled() {
        assertTrue(mOemCallScreeningSettings.isOemCallScreeningServiceEnabled());
    }

    @Test
    public void testInitialLoadDisabled() {
        SharedPreferences mockPrefs = mock(SharedPreferences.class);
        when(mockPrefs.getBoolean(anyString(), eq(true))).thenReturn(false);
        Context mockContext = mock(Context.class);
        when(mockContext.getSharedPreferences(anyString(), anyInt())).thenReturn(mockPrefs);

        OemCallScreeningSettings settings = new OemCallScreeningSettings(mockContext);
        assertFalse(settings.isOemCallScreeningServiceEnabled());
    }

    @Test
    public void testSetEnablementFalseAndTrue() throws Exception {
        mOemCallScreeningSettings.setOemCallScreeningServiceEnabled(false);
        assertFalse(mOemCallScreeningSettings.isOemCallScreeningServiceEnabled());
        verify(mMockEditor).putBoolean(eq("oem_call_screening_enabled"), eq(false));
        verify(mMockEditor).apply();

        mOemCallScreeningSettings.setOemCallScreeningServiceEnabled(true);
        assertTrue(mOemCallScreeningSettings.isOemCallScreeningServiceEnabled());
        verify(mMockEditor).putBoolean(eq("oem_call_screening_enabled"), eq(true));
        verify(mMockEditor, times(2)).apply();
    }

    @Test
    public void testSetEnablementNoOpWhenSameValue() {
        // Initially true, setting true again should be a no-op
        mOemCallScreeningSettings.setOemCallScreeningServiceEnabled(true);
        assertTrue(mOemCallScreeningSettings.isOemCallScreeningServiceEnabled());
        verify(mMockEditor, never()).putBoolean(anyString(), anyBoolean());
    }

    @Test
    public void testExceptionHandlingGracefully() {
        when(mMockContext.getSharedPreferences(anyString(), anyInt()))
                .thenThrow(new RuntimeException("disk error"));

        OemCallScreeningSettings settings = new OemCallScreeningSettings(mMockContext);
        assertTrue(settings.isOemCallScreeningServiceEnabled());

        // Setting value when SharedPreferences throws should not crash
        settings.setOemCallScreeningServiceEnabled(false);
    }

    @Test
    public void testRegisterAndNotifyCallback() throws Exception {
        com.android.internal.telecom.IOemCallScreeningEnabledCallback mockCallback =
                mock(com.android.internal.telecom.IOemCallScreeningEnabledCallback.class);
        when(mockCallback.asBinder()).thenReturn(mock(android.os.IBinder.class));
        mOemCallScreeningSettings.registerCallback(mockCallback);

        mOemCallScreeningSettings.setOemCallScreeningServiceEnabled(false);
        verify(mockCallback).onOemCallScreeningEnabledChanged(false);

        mOemCallScreeningSettings.setOemCallScreeningServiceEnabled(true);
        verify(mockCallback).onOemCallScreeningEnabledChanged(true);
    }

    @Test
    public void testUnregisterCallback() throws Exception {
        com.android.internal.telecom.IOemCallScreeningEnabledCallback mockCallback =
                mock(com.android.internal.telecom.IOemCallScreeningEnabledCallback.class);
        when(mockCallback.asBinder()).thenReturn(mock(android.os.IBinder.class));
        mOemCallScreeningSettings.registerCallback(mockCallback);
        mOemCallScreeningSettings.unregisterCallback(mockCallback);

        mOemCallScreeningSettings.setOemCallScreeningServiceEnabled(false);
        verify(mockCallback, never()).onOemCallScreeningEnabledChanged(anyBoolean());
    }

    @Test
    public void testDump() {
        StringWriter stringWriter = new StringWriter();
        IndentingPrintWriter pw = new IndentingPrintWriter(stringWriter, "  ");
        mOemCallScreeningSettings.dump(pw);
        pw.flush();
        assertTrue(stringWriter.toString().contains("mEnabled: true"));
        assertTrue(stringWriter.toString().contains("mCallbacks: 0"));
    }
}
