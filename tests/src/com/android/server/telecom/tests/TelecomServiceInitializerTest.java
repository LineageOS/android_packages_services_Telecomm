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

import static org.junit.Assert.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.UserHandle;
import android.os.UserManager;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.telecom.service.TelecomServiceInitializer;

import androidx.test.filters.SmallTest;

import com.android.internal.telecom.ITelecomService;
import com.android.internal.telecom.flags.Flags;
import com.android.server.telecom.TelecomServiceImpl;
import com.android.server.telecom.TelecomSystem;
import com.android.server.telecom.ui.UiConstants;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import java.util.Collections;
import java.util.List;

@RunWith(JUnit4.class)
public class TelecomServiceInitializerTest extends TelecomTestCase {

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Mock private UserManager mUserManager;
    @Mock private PackageManager mPackageManager;
    @Mock private TelecomSystem mTelecomSystem;
    @Mock private TelecomServiceImpl mTelecomServiceImpl;
    @Mock private ITelecomService.Stub mMockBinder;
    @Mock private Context mUserContext;

    private Context mSpyContext;
    private TelecomServiceInitializer mInitializer;

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();
        mSpyContext = spy(mContext);
        when(mSpyContext.getApplicationContext()).thenReturn(mSpyContext);
        mInitializer = new TelecomServiceInitializer("com.android.systemui");

        doReturn(mUserManager).when(mSpyContext).getSystemService(UserManager.class);
        when(mUserManager.getUserHandles(true))
                .thenReturn(List.of(UserHandle.SYSTEM, UserHandle.of(10)));

        doReturn(mUserContext).when(mSpyContext)
                .createContextAsUser(any(UserHandle.class), anyInt());
        when(mUserContext.getPackageManager()).thenReturn(mPackageManager);
        when(mSpyContext.getPackageManager()).thenReturn(mPackageManager);
        when(mPackageManager.queryIntentActivities(any(Intent.class), anyInt()))
                .thenReturn(Collections.emptyList());

        TelecomSystem.SyncRoot lock = new TelecomSystem.SyncRoot() { };
        when(mTelecomSystem.getLock()).thenReturn(lock);
        when(mTelecomSystem.getTelecomServiceImpl()).thenReturn(mTelecomServiceImpl);
        when(mTelecomServiceImpl.getBinder()).thenReturn(mMockBinder);
        TelecomSystem.setInstance(mTelecomSystem);
    }

    @Override
    @After
    public void tearDown() throws Exception {
        TelecomSystem.setInstance(null);
        super.tearDown();
    }

    @SmallTest
    @Test
    @EnableFlags(Flags.FLAG_ASYNC_TELECOM_UI_ENABLEMENT)
    public void testInitialize_asyncEnablementEnabled() {
        IBinder binder = mInitializer.initialize(mSpyContext);
        assertNotNull(binder);

        verify(mPackageManager, timeout(2000).times(2)).setApplicationEnabledSetting(
                eq(UiConstants.DEFAULT_TELECOM_UI_PACKAGE),
                eq(PackageManager.COMPONENT_ENABLED_STATE_ENABLED),
                eq(PackageManager.DONT_KILL_APP));
    }

    @SmallTest
    @Test
    @DisableFlags(Flags.FLAG_ASYNC_TELECOM_UI_ENABLEMENT)
    public void testInitialize_asyncEnablementDisabled() {
        IBinder binder = mInitializer.initialize(mSpyContext);
        assertNotNull(binder);

        // Synchronous verification without timeout
        verify(mPackageManager, times(2)).setApplicationEnabledSetting(
                eq(UiConstants.DEFAULT_TELECOM_UI_PACKAGE),
                eq(PackageManager.COMPONENT_ENABLED_STATE_ENABLED),
                eq(PackageManager.DONT_KILL_APP));
    }

    @SmallTest
    @Test
    @EnableFlags(Flags.FLAG_ASYNC_TELECOM_UI_ENABLEMENT)
    public void testUserAddedReceiver_asyncEnablementEnabled() {
        doReturn(new Intent()).when(mSpyContext).registerReceiver(
                any(BroadcastReceiver.class), any(IntentFilter.class), anyInt());

        mInitializer.initialize(mSpyContext);

        ArgumentCaptor<BroadcastReceiver> captor =
                ArgumentCaptor.forClass(BroadcastReceiver.class);
        verify(mSpyContext).registerReceiver(
                captor.capture(), any(IntentFilter.class), anyInt());

        BroadcastReceiver receiver = captor.getValue();
        assertNotNull(receiver);

        Context mockNewUserContext = mock(Context.class);
        when(mSpyContext.createContextAsUser(eq(UserHandle.of(11)), anyInt()))
                .thenReturn(mockNewUserContext);
        when(mockNewUserContext.getPackageManager()).thenReturn(mPackageManager);

        Intent intent = new Intent(Intent.ACTION_USER_ADDED)
                .putExtra(Intent.EXTRA_USER, UserHandle.of(11));
        receiver.onReceive(mSpyContext, intent);

        verify(mPackageManager, timeout(2000).times(3)).setApplicationEnabledSetting(
                eq(UiConstants.DEFAULT_TELECOM_UI_PACKAGE),
                eq(PackageManager.COMPONENT_ENABLED_STATE_ENABLED),
                eq(PackageManager.DONT_KILL_APP));
    }

    @SmallTest
    @Test
    @DisableFlags(Flags.FLAG_ASYNC_TELECOM_UI_ENABLEMENT)
    public void testUserAddedReceiver_asyncEnablementDisabled() {
        doReturn(new Intent()).when(mSpyContext).registerReceiver(
                any(BroadcastReceiver.class), any(IntentFilter.class), anyInt());

        mInitializer.initialize(mSpyContext);

        ArgumentCaptor<BroadcastReceiver> captor =
                ArgumentCaptor.forClass(BroadcastReceiver.class);
        verify(mSpyContext).registerReceiver(
                captor.capture(), any(IntentFilter.class), anyInt());

        BroadcastReceiver receiver = captor.getValue();
        assertNotNull(receiver);

        Context mockNewUserContext = mock(Context.class);
        when(mSpyContext.createContextAsUser(eq(UserHandle.of(11)), anyInt()))
                .thenReturn(mockNewUserContext);
        when(mockNewUserContext.getPackageManager()).thenReturn(mPackageManager);

        Intent intent = new Intent(Intent.ACTION_USER_ADDED)
                .putExtra(Intent.EXTRA_USER, UserHandle.of(11));
        receiver.onReceive(mSpyContext, intent);

        verify(mPackageManager, times(3)).setApplicationEnabledSetting(
                eq(UiConstants.DEFAULT_TELECOM_UI_PACKAGE),
                eq(PackageManager.COMPONENT_ENABLED_STATE_ENABLED),
                eq(PackageManager.DONT_KILL_APP));
    }

    @SmallTest
    @Test
    @EnableFlags(Flags.FLAG_ASYNC_TELECOM_UI_ENABLEMENT)
    public void testInitialize_nullUserManager() {
        doReturn(null).when(mSpyContext).getSystemService(UserManager.class);
        IBinder binder = mInitializer.initialize(mSpyContext);
        assertNotNull(binder);

        verify(mPackageManager, timeout(2000).times(0)).setApplicationEnabledSetting(
                any(), anyInt(), anyInt());
    }
}

