/*
###############################################################################
#                                                                             #
#    Copyright 2016, AdeptJ (http://www.adeptj.com)                           #
#                                                                             #
#    Licensed under the Apache License, Version 2.0 (the "License");          #
#    you may not use this file except in compliance with the License.         #
#    You may obtain a copy of the License at                                  #
#                                                                             #
#        http://www.apache.org/licenses/LICENSE-2.0                           #
#                                                                             #
#    Unless required by applicable law or agreed to in writing, software      #
#    distributed under the License is distributed on an "AS IS" BASIS,        #
#    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. #
#    See the License for the specific language governing permissions and      #
#    limitations under the License.                                           #
#                                                                             #
###############################################################################
*/

package com.adeptj.modules.commons.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.NANOSECONDS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link TimeUtil}.
 */
@DisplayName("TimeUtil")
class TimeUtilTest {

    @Test
    @DisplayName("#elapsedMillis returns ~0 for a start time of now")
    void elapsedMillisForStartTimeNowIsNearZero() {
        long elapsed = TimeUtil.elapsedMillis(System.nanoTime());
        assertTrue(elapsed >= 0 && elapsed < 5, "expected near zero but was " + elapsed);
    }

    @Test
    @DisplayName("#elapsedMillis converts a one second nanos offset to millis")
    void elapsedMillisForOneSecondOffset() {
        long startTime = System.nanoTime() - NANOSECONDS.convert(1, MILLISECONDS) * 1000;
        long elapsed = TimeUtil.elapsedMillis(startTime);
        assertTrue(elapsed >= 1000 && elapsed <= 1500, "expected ~1000ms but was " + elapsed);
    }

    @Test
    @DisplayName("#elapsedMillis truncates towards zero like TimeUnit")
    void elapsedMillisTruncatesLikeTimeUnit() {
        long nanos = MILLISECONDS.toNanos(1500) + NANOSECONDS.convert(500, MILLISECONDS);
        long startTime = System.nanoTime() - nanos;
        long elapsed = TimeUtil.elapsedMillis(startTime);
        long expected = NANOSECONDS.toMillis(nanos);
        assertEquals(2000L, expected);
        // a few microseconds always pass between the two nanoTime() reads
        assertTrue(elapsed >= expected && elapsed <= expected + 1, "was " + elapsed);
    }

    @Test
    @DisplayName("#elapsedSeconds returns 0 for a start time of now")
    void elapsedSecondsForStartTimeNowIsZero() {
        assertTrue(TimeUtil.elapsedSeconds(System.currentTimeMillis()) < 1);
    }

    @Test
    @DisplayName("#elapsedSeconds converts a two second millis offset to seconds")
    void elapsedSecondsForTwoSecondOffset() {
        long startTime = System.currentTimeMillis() - 2000;
        long elapsed = TimeUtil.elapsedSeconds(startTime);
        assertTrue(elapsed >= 2 && elapsed <= 4, "expected ~2s but was " + elapsed);
    }

    @Test
    @DisplayName("#elapsedSeconds floors partial seconds")
    void elapsedSecondsFloorsPartialSecond() {
        long startTime = System.currentTimeMillis() - 1900;
        assertEquals(1, TimeUtil.elapsedSeconds(startTime));
    }
}
