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

import android.os.SystemClock;

import com.android.internal.annotations.VisibleForTesting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Generates unique random IDs within a specified range [0, maxId).
 * IDs are guaranteed to be unique until all are used. Once all are used, the generator
 * reshuffles and starts a new sequence of draws.
 */
public class UniqueIdGenerator {
    private static final long MAX_AGE_MILLIS = 3 * 24 * 60 * 60 * 1000L;
    private final int mMaxId;
    private final List<Integer> mIds;
    private int mCurrentIndex = 0;
    private long mLastResetTimeMillis = 0;

    /**
     * Constructs a new UniqueIdGenerator.
     *
     * @param maxId The upper bound (exclusive) of the range of IDs to generate, [0, maxId).
     */
    public UniqueIdGenerator(int maxId) {
        mMaxId = maxId;
        mIds = new ArrayList<>(maxId);
        reset();
    }

    private void reset() {
        synchronized (mIds) {
            mIds.clear();
            for (int i = 0; i < mMaxId; i++) {
                mIds.add(i);
            }
            Collections.shuffle(mIds);
            mCurrentIndex = 0;
            mLastResetTimeMillis = SystemClock.elapsedRealtime();
        }
    }

    /**
     * Retrieves the next unique ID.
     * Starts over with a new reshuffled set of IDs once all IDs in the range have been exhausted.
     *
     * @return a unique ID in the range of [0, maxId)
     */
    public int nextId() {
        synchronized (mIds) {
            if (mCurrentIndex >= mIds.size()
                    || SystemClock.elapsedRealtime() - mLastResetTimeMillis > MAX_AGE_MILLIS) {
                reset();
            }
            return mIds.get(mCurrentIndex++);
        }
    }

    @VisibleForTesting
    public List<Integer> getIds() {
        synchronized (mIds) {
            return new ArrayList<>(mIds);
        }
    }
}
