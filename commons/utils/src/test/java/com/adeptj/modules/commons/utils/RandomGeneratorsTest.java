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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link RandomGenerators}.
 */
@DisplayName("RandomGenerators")
class RandomGeneratorsTest {

    private static final String MAX_LENGTH_PROPERTY = "adeptj.secure.random.max.bytes.length";

    @AfterEach
    void clearMaxLengthProperty() {
        System.clearProperty(MAX_LENGTH_PROPERTY);
    }

    @Test
    @DisplayName("#getSecureRandom returns the same shared instance")
    void secureRandomIsSingleton() {
        assertSame(RandomGenerators.getSecureRandom(), RandomGenerators.getSecureRandom());
    }

    @Test
    @DisplayName("#getSecureRandom returns a SecureRandom, not an inherited Random subclass instance")
    void secureRandomIsUsable() {
        SecureRandom random = RandomGenerators.getSecureRandom();
        assertNotNull(random);
        assertNotNull(random.getAlgorithm());
    }

    @ParameterizedTest(name = "randomBytes({0}) returns exactly {0} bytes")
    @ValueSource(ints = {0, 1, 16, 32, 64})
    void randomBytesHonoursRequestedLength(int length) {
        assertEquals(length, RandomGenerators.randomBytes(length).length);
    }

    @Test
    @DisplayName("#randomBytes(0) returns an empty array rather than null")
    void randomBytesZeroLengthIsEmptyNotNull() {
        assertArrayEquals(new byte[0], RandomGenerators.randomBytes(0));
    }

    @Test
    @DisplayName("#randomBytes rejects lengths above the 64 byte default maximum")
    void randomBytesRejectsLengthAboveDefaultMax() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> RandomGenerators.randomBytes(65));
        assertTrue(thrown.getMessage().contains("length can't be greater than 64"));
    }

    @Test
    @DisplayName("#randomBytes maximum can be raised through the system property")
    void randomBytesMaxIsConfigurable() {
        System.setProperty(MAX_LENGTH_PROPERTY, "128");
        assertEquals(100, RandomGenerators.randomBytes(100).length);
    }

    @Test
    @DisplayName("#randomBytes maximum can be lowered through the system property")
    void randomBytesMaxCanBeLowered() {
        System.setProperty(MAX_LENGTH_PROPERTY, "8");
        assertEquals(8, RandomGenerators.randomBytes(8).length);
        assertThrows(IllegalArgumentException.class, () -> RandomGenerators.randomBytes(9));
    }

    @Test
    @DisplayName("#randomBytes produces a different value on every call")
    void randomBytesAreNotRepeatable() {
        Set<List<Byte>> seen = new HashSet<>();
        for (int i = 0; i < 32; i++) {
            seen.add(boxed(RandomGenerators.randomBytes(16)));
        }
        assertEquals(32, seen.size());
    }

    @Test
    @DisplayName("#randomBytes never returns all zeroes for a non-trivial length")
    void randomBytesAreActuallyRandomised() {
        assertFalse(Arrays.equals(RandomGenerators.randomBytes(32), new byte[32]),
                "32 secure random bytes must not all be zero");
    }

    @Test
    @DisplayName("#uuid returns a random based, version 4 UUID")
    void uuidIsVersion4() {
        assertEquals(4, RandomGenerators.uuid().version());
    }

    @Test
    @DisplayName("#uuidString is a parseable version 4 UUID string")
    void uuidStringRoundTrips() {
        String uuidString = RandomGenerators.uuidString();
        assertEquals(4, UUID.fromString(uuidString).version());
        assertEquals(uuidString, UUID.fromString(uuidString).toString());
    }

    @Test
    @DisplayName("#uuid generates unique values")
    void uuidsAreUnique() {
        Set<UUID> uuids = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            uuids.add(RandomGenerators.uuid());
        }
        assertEquals(2000, uuids.size());
    }

    @Test
    @DisplayName("#timeBasedUuid returns a time based, version 1 UUID")
    void timeBasedUuidIsVersion1() {
        UUID uuid = RandomGenerators.timeBasedUuid();
        assertEquals(1, uuid.version());
        assertEquals(2 /* IETF variant */, uuid.variant());
    }

    @Test
    @DisplayName("#timeBasedUuidString round trips through UUID.fromString")
    void timeBasedUuidStringRoundTrips() {
        String uuidString = RandomGenerators.timeBasedUuidString();
        assertEquals(uuidString, UUID.fromString(uuidString).toString());
        assertEquals(1, UUID.fromString(uuidString).version());
    }

    @Test
    @DisplayName("#timeBasedUuid generates unique values")
    void timeBasedUuidsAreUnique() {
        Set<UUID> uuids = new HashSet<>();
        for (int i = 0; i < 500; i++) {
            uuids.add(RandomGenerators.timeBasedUuid());
        }
        assertEquals(500, uuids.size());
    }

    private static List<Byte> boxed(byte[] bytes) {
        List<Byte> boxed = new ArrayList<>(bytes.length);
        for (byte b : bytes) {
            boxed.add(b);
        }
        return boxed;
    }
}
