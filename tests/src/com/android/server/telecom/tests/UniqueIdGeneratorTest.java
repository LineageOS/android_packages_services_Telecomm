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
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.filters.SmallTest;

import com.android.server.telecom.metrics.UniqueIdGenerator;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@RunWith(JUnit4.class)
public class UniqueIdGeneratorTest extends TelecomTestCase {

    @SmallTest
    @Test
    public void testUniqueIdsWithinRange() {
        int maxId = 2048;
        UniqueIdGenerator generator = new UniqueIdGenerator(maxId);
        Set<Integer> generatedIds = new HashSet<>();

        for (int i = 0; i < maxId; i++) {
            int val = generator.nextId();
            assertTrue("ID should be within range [0, 2048)", val >= 0 && val < maxId);
            assertTrue("IDs should be unique within one cycle", generatedIds.add(val));
        }
    }

    @SmallTest
    @Test
    public void testReshuffleAndWrapAround() {
        int maxId = 10;
        UniqueIdGenerator generator = new UniqueIdGenerator(maxId);

        // Record first cycle
        List<Integer> firstCycle = new ArrayList<>();
        for (int i = 0; i < maxId; i++) {
            firstCycle.add(generator.nextId());
        }

        // Record second cycle
        List<Integer> secondCycle = new ArrayList<>();
        for (int i = 0; i < maxId; i++) {
            secondCycle.add(generator.nextId());
        }

        // Both cycles should contain exactly the same set of numbers (0 to 9)
        Set<Integer> firstSet = new HashSet<>(firstCycle);
        Set<Integer> secondSet = new HashSet<>(secondCycle);

        assertEquals(maxId, firstSet.size());
        assertEquals(maxId, secondSet.size());
        assertEquals(firstSet, secondSet);

        // They should be in a different randomized order (statistically highly likely)
        assertNotEquals("Sequences should be reshuffled on wrap-around", firstCycle, secondCycle);
    }
}
