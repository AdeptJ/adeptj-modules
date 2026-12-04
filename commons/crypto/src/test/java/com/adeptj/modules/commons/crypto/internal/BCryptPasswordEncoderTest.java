/*
###############################################################################
#                                                                             #
#    Copyright 2016-2024, AdeptJ (http://www.adeptj.com)                      #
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

package com.adeptj.modules.commons.crypto.internal;

import com.adeptj.modules.commons.crypto.PasswordEncoder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.framework.BundleContext;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link BCryptPasswordEncoder}.
 *
 * <p>The bcrypt cost is mocked through the OSGi framework properties; no OSGi framework is started.
 * The known hashes below are bcrypt reference vectors, so {@code matches} is verified against
 * output produced outside of these tests.</p>
 *
 * @author Rakesh Kumar
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("BCryptPasswordEncoder")
class BCryptPasswordEncoderTest {

    private static final String COST_PROPERTY = "bcrypt.exponential.cost";

    private static final String MISSING_COST_MESSAGE =
            "OSGi framework property [bcrypt.exponential.cost] can't be null or empty!!";

    private static final String RANGE_COST_MESSAGE =
            "OSGi framework property [bcrypt.exponential.cost] should be between [4] and [31]";

    /**
     * A bcrypt shaped string whose salt is valid base64 but whose hash simply does not match.
     */
    private static final String WELL_FORMED_OTHER_HASH = "$2a$04$" + "x".repeat(53);

    private static final String MAX_LENGTH_PASSWORD = "z".repeat(72);

    private static BCryptPasswordEncoder encoder(String cost) {
        Map<String, String> properties = new HashMap<>();
        properties.put(COST_PROPERTY, cost);
        BundleContext context = mock(BundleContext.class);
        when(context.getProperty(anyString()))
                .thenAnswer(invocation -> properties.get(invocation.<String>getArgument(0)));
        return new BCryptPasswordEncoder(context);
    }

    private static BCryptPasswordEncoder encoder() {
        return encoder("4");
    }

    private static String passwordOfLength(int length) {
        return "x".repeat(length);
    }

    private static Stream<Arguments> passwords() {
        return Stream.of(Arguments.of("a"), Arguments.of("pass123"), Arguments.of(" "),
                Arguments.of("pässw0rd"), Arguments.of("é€漢"), Arguments.of("!\"#$%&/()=?"),
                Arguments.of(passwordOfLength(72)));
    }

    @Nested
    @DisplayName("activation from OSGi framework properties")
    class Activation {

        @Test
        @DisplayName("reads the cost property exactly once while activating")
        void readsTheCostPropertyOnce() {
            Map<String, String> properties = new HashMap<>();
            properties.put(COST_PROPERTY, "4");
            BundleContext context = mock(BundleContext.class);
            when(context.getProperty(anyString()))
                    .thenAnswer(invocation -> properties.get(invocation.<String>getArgument(0)));
            new BCryptPasswordEncoder(context);
            verify(context).getProperty(COST_PROPERTY);
        }

        @ParameterizedTest(name = "cost [{0}]")
        @NullAndEmptySource
        @DisplayName("a missing or empty cost fails activation with IllegalStateException")
        void missingCostFailsActivation(String cost) {
            IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> encoder(cost));
            assertEquals(MISSING_COST_MESSAGE, thrown.getMessage());
        }

        @ParameterizedTest(name = "cost {0}")
        @CsvSource({"3", "2", "0", "-1", "32", "100"})
        @DisplayName("a cost outside [4, 31] fails activation")
        void costOutOfRange(int cost) {
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> encoder(String.valueOf(cost)));
            assertEquals(RANGE_COST_MESSAGE, thrown.getMessage());
        }

        @ParameterizedTest(name = "cost {0}")
        @CsvSource({"4", "5", "6"})
        @DisplayName("the fast end of the accepted cost range encodes and verifies")
        void acceptedCostsEncode(int cost) {
            BCryptPasswordEncoder passwordEncoder = encoder(String.valueOf(cost));
            assertTrue(passwordEncoder.matches("abc", passwordEncoder.encode("abc")));
        }

        @Test
        @DisplayName("cost 31 is accepted at activation, the work factor is only paid on encode")
        void upperCostBoundaryActivates() {
            BCryptPasswordEncoder passwordEncoder = encoder("31");
            assertInstanceOf(PasswordEncoder.class, passwordEncoder);
        }

        @ParameterizedTest(name = "cost ''{0}''")
        @CsvSource({"abc", "1e2", "4.0", "' '"})
        @DisplayName("a non numeric cost surfaces the raw NumberFormatException")
        void nonNumericCost(String cost) {
            NumberFormatException thrown = assertThrows(NumberFormatException.class, () -> encoder(cost));
            assertTrue(thrown.getMessage().startsWith("For input string"), thrown.getMessage());
        }

        @Test
        @DisplayName("a zero padded cost means the same work factor")
        void zeroPaddedCost() {
            assertTrue(encoder("04").encode("abc").startsWith("$2a$04$"));
        }

        @Test
        @DisplayName("the configured cost is embedded in the hash")
        void costIsEmbeddedInTheHash() {
            assertTrue(encoder("6").encode("abc").startsWith("$2a$06$"));
        }

        @Test
        @DisplayName("is a PasswordEncoder")
        void implementsPasswordEncoder() {
            assertInstanceOf(PasswordEncoder.class, encoder());
        }
    }

    @Nested
    @DisplayName("#encode(String)")
    class EncodeString {

        @Test
        @DisplayName("produces a 60 character modular crypt format bcrypt hash")
        void producesModularCryptFormat() {
            String encoded = encoder().encode("pass123");
            assertEquals(60, encoded.length());
            assertTrue(encoded.matches("^\\$2a\\$04\\$[./A-Za-z0-9]{53}$"), encoded);
        }

        @ParameterizedTest(name = "encode(''{0}'')")
        @MethodSource("com.adeptj.modules.commons.crypto.internal.BCryptPasswordEncoderTest#passwords")
        @DisplayName("every accepted password round trips through matches")
        void encodesRoundTrip(String rawPassword) {
            BCryptPasswordEncoder passwordEncoder = encoder();
            assertTrue(passwordEncoder.matches(rawPassword, passwordEncoder.encode(rawPassword)));
        }

        @Test
        @DisplayName("each call uses a fresh salt, so two hashes of the same password differ")
        void saltsEveryEncoding() {
            BCryptPasswordEncoder passwordEncoder = encoder();
            String first = passwordEncoder.encode("same password");
            String second = passwordEncoder.encode("same password");
            assertNotEquals(first, second);
            assertNotEquals(first.substring(0, 29), second.substring(0, 29), "the 22 character salt must differ");
            assertTrue(passwordEncoder.matches("same password", first));
            assertTrue(passwordEncoder.matches("same password", second));
        }

        @ParameterizedTest(name = "encode({0})")
        @NullAndEmptySource
        @DisplayName("null and empty passwords are rejected with IllegalArgumentException")
        void rejectsNullOrEmpty(String rawPassword) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> encoder().encode(rawPassword));
            assertEquals("rawPassword can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("a 72 byte password is the longest one accepted")
        void acceptsSeventyTwoBytes() {
            assertEquals(60, encoder().encode(passwordOfLength(72)).length());
        }

        @Test
        @DisplayName("a password longer than 72 bytes is rejected rather than silently truncated")
        void rejectsPasswordsLongerThan72Bytes() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> encoder().encode(passwordOfLength(73)));
            assertEquals("password cannot be more than 72 bytes", thrown.getMessage());
        }

        @Test
        @DisplayName("whitespace is part of the password, it is never trimmed")
        void blankPasswordIsEncoded() {
            BCryptPasswordEncoder passwordEncoder = encoder();
            String encoded = passwordEncoder.encode("   ");
            assertTrue(passwordEncoder.matches("   ", encoded));
            assertFalse(passwordEncoder.matches(" ", encoded));
            assertThrows(IllegalArgumentException.class, () -> passwordEncoder.matches("", encoded));
        }
    }

    @Nested
    @DisplayName("#encode(byte[])")
    class EncodeBytes {

        @Test
        @DisplayName("hashes the raw bytes, so the string and byte forms agree")
        void agreesWithTheStringEncoding() {
            BCryptPasswordEncoder passwordEncoder = encoder();
            String rawPassword = "pässw0rd-é€漢";
            assertTrue(passwordEncoder.matches(rawPassword,
                    passwordEncoder.encode(rawPassword.getBytes(StandardCharsets.UTF_8))));
        }

        @Test
        @DisplayName("produces the same shape as the string overload")
        void producesTheSameShape() {
            String encoded = encoder().encode("pass123".getBytes(StandardCharsets.UTF_8));
            assertEquals(60, encoded.length());
            assertTrue(encoded.matches("^\\$2a\\$04\\$[./A-Za-z0-9]{53}$"), encoded);
        }

        @ParameterizedTest(name = "encode(bytes of ''{0}'')")
        @MethodSource("com.adeptj.modules.commons.crypto.internal.BCryptPasswordEncoderTest#passwords")
        @DisplayName("byte arrays round trip through both matches overloads")
        void roundTripsThroughBothMatchesOverloads(String rawPassword) {
            BCryptPasswordEncoder passwordEncoder = encoder();
            String encoded = passwordEncoder.encode(rawPassword.getBytes(StandardCharsets.UTF_8));
            assertTrue(passwordEncoder.matches(rawPassword, encoded));
            assertTrue(passwordEncoder.matches(rawPassword.getBytes(StandardCharsets.UTF_8), encoded));
        }

        @Test
        @DisplayName("a null byte array is rejected")
        void rejectsNullBytes() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> encoder().encode((byte[]) null));
            assertEquals("rawPassword can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("an empty byte array is rejected")
        void rejectsEmptyBytes() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> encoder().encode(new byte[0]));
            assertEquals("rawPassword can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("more than 72 bytes is rejected")
        void rejectsTooManyBytes() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> encoder().encode(passwordOfLength(73).getBytes(StandardCharsets.UTF_8)));
            assertEquals("password cannot be more than 72 bytes", thrown.getMessage());
        }
    }

    @Nested
    @DisplayName("#matches(String, String)")
    class MatchesString {

        @ParameterizedTest(name = "''{1}'' is the bcrypt of ''{0}''")
        @CsvSource(delimiter = '|', value = {
                "a|$2a$06$m0CrhHm10qJ3lXRY.5zDGO3rS2KdeeWLuGmsfGlMfOxih58VYVfxe",
                "abc|$2a$06$.b.s1OzVVW0p7QEEc9p6Z.fOh7C091sGJ4GfksgHVfcH.yVsYliVW",
                "password|$2a$06$XrR3FE2gYX8nMKFz3q1zH.F4s0Y8tFNRo3nJewh0h42Dx9dBw23ru"
        })
        @DisplayName("accepts the known bcrypt hash of that password")
        void acceptsKnownHashes(String rawPassword, String encodedPassword) {
            assertTrue(encoder().matches(rawPassword, encodedPassword));
        }

        @ParameterizedTest(name = "''{1}'' does not match ''{0}''")
        @CsvSource(delimiter = '|', value = {
                "A|$2a$06$m0CrhHm10qJ3lXRY.5zDGO3rS2KdeeWLuGmsfGlMfOxih58VYVfxe",
                "AdeptJ|$2a$06$m0CrhHm10qJ3lXRY.5zDGO3rS2KdeeWLuGmsfGlMfOxih58VYVfxe",
                "abcde|$2a$06$.b.s1OzVVW0p7QEEc9p6Z.fOh7C091sGJ4GfksgHVfcH.yVsYliVW",
                "passwor|$2a$06$XrR3FE2gYX8nMKFz3q1zH.F4s0Y8tFNRo3nJewh0h42Dx9dBw23ru"
        })
        @DisplayName("rejects near misses, including case and length changes")
        void rejectsNearMisses(String rawPassword, String encodedPassword) {
            assertFalse(encoder().matches(rawPassword, encodedPassword));
        }

        @Test
        @DisplayName("a different password never verifies")
        void rejectsWrongPassword() {
            assertFalse(encoder().matches("wrong-password", encoder().encode("pass123")));
        }

        @Test
        @DisplayName("verification is case sensitive")
        void isCaseSensitive() {
            assertFalse(encoder().matches("PASS123", encoder().encode("pass123")));
        }

        @Test
        @DisplayName("the cost stored in the hash wins over the configured cost")
        void hashCarriesItsOwnCost() {
            String cheap = encoder("4").encode("pass123");
            String expensive = encoder("6").encode("pass123");
            assertTrue(encoder("6").matches("pass123", cheap));
            assertTrue(encoder("4").matches("pass123", expensive));
        }

        @Test
        @DisplayName("a well formed bcrypt hash of a different password returns false")
        void wellFormedOtherHashReturnsFalse() {
            assertFalse(encoder().matches("pass123", WELL_FORMED_OTHER_HASH));
        }

        @ParameterizedTest(name = "matches(''{0}'', ...)")
        @NullAndEmptySource
        @DisplayName("null and empty raw passwords are rejected")
        void rejectsNullOrEmptyRawPassword(String rawPassword) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> encoder().matches(rawPassword, encoder().encode("pass123")));
            assertEquals("rawPassword can't be null!!", thrown.getMessage());
        }

        @ParameterizedTest(name = "matches(..., {0})")
        @NullAndEmptySource
        @DisplayName("null and empty encoded passwords are rejected")
        void rejectsNullOrEmptyEncodedPassword(String encodedPassword) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> encoder().matches("pass123", encodedPassword));
            assertEquals("encodedPassword can't be null!!", thrown.getMessage());
        }

        @ParameterizedTest(name = "matches(..., ''{0}'')")
        @MethodSource("nonBcryptStoredValues")
        @DisplayName("a stored value that is not bcrypt raises IllegalArgumentException instead of returning false")
        void rejectsNonBcryptStoredValues(String encodedPassword) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> encoder().matches("pass123", encodedPassword));
            assertTrue(thrown.getMessage().startsWith("Invalid salt"), thrown.getMessage());
        }

        private static Stream<String> nonBcryptStoredValues() {
            return Stream.of("not-a-bcrypt-hash", "$2a$04$short", "x".repeat(60), "x".repeat(28),
                    "password12345678901234567890123456");
        }

        @Test
        @DisplayName("a truncated bcrypt hash simply does not match")
        void truncatedHashDoesNotMatch() {
            String encoded = encoder().encode("pass123");
            assertFalse(encoder().matches("pass123", encoded.substring(0, 59)));
        }

        @Test
        @DisplayName("bcrypt truncates the raw password at 72 bytes when verifying")
        void longRawPasswordIsTruncatedToSeventyTwoBytes() {
            String encoded = encoder().encode(MAX_LENGTH_PASSWORD);
            assertTrue(encoder().matches(MAX_LENGTH_PASSWORD + "y", encoded),
                    "the 73rd byte and beyond are ignored by bcrypt, so the prefix still verifies");
            assertFalse(encoder().matches("y" + MAX_LENGTH_PASSWORD.substring(1), encoded));
        }

        @Test
        @DisplayName("an embedded NUL is part of the password, not a terminator")
        void nulByteIsNotATerminator() {
            String encoded = encoder().encode("pass123");
            assertFalse(encoder().matches("pass123\u0000more", encoded));
        }

        @Test
        @DisplayName("the 72 byte boundary verifies")
        void seventyTwoBytesVerifies() {
            BCryptPasswordEncoder passwordEncoder = encoder();
            assertTrue(passwordEncoder.matches(MAX_LENGTH_PASSWORD, passwordEncoder.encode(MAX_LENGTH_PASSWORD)));
        }
    }

    @Nested
    @DisplayName("#matches(byte[], String)")
    class MatchesBytes {

        @Test
        @DisplayName("accepts the same password material as the string overload")
        void agreesWithTheStringOverload() {
            BCryptPasswordEncoder passwordEncoder = encoder();
            String encoded = passwordEncoder.encode("pässw0rd");
            assertTrue(passwordEncoder.matches("pässw0rd".getBytes(StandardCharsets.UTF_8), encoded));
            assertFalse(passwordEncoder.matches("Pässw0rd".getBytes(StandardCharsets.UTF_8), encoded));
        }

        @Test
        @DisplayName("accepts a known bcrypt hash through the byte overload")
        void acceptsKnownHash() {
            assertTrue(encoder().matches("a".getBytes(StandardCharsets.UTF_8),
                    "$2a$06$m0CrhHm10qJ3lXRY.5zDGO3rS2KdeeWLuGmsfGlMfOxih58VYVfxe"));
        }

        @Test
        @DisplayName("a null byte array is rejected")
        void rejectsNullBytes() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> encoder().matches((byte[]) null, encoder().encode("pass123")));
            assertEquals("rawPassword can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("an empty byte array is rejected")
        void rejectsEmptyBytes() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> encoder().matches(new byte[0], encoder().encode("pass123")));
            assertEquals("rawPassword can't be null!!", thrown.getMessage());
        }

        @ParameterizedTest(name = "matches(bytes, {0})")
        @NullAndEmptySource
        @DisplayName("null and empty encoded passwords are rejected")
        void rejectsNullOrEmptyEncodedPassword(String encodedPassword) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> encoder().matches("pass123".getBytes(StandardCharsets.UTF_8), encodedPassword));
            assertEquals("encodedPassword can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("byte passwords are truncated at 72 bytes when verifying, like the string overload")
        void longerByteArrayWithSamePrefixStillMatches() {
            BCryptPasswordEncoder passwordEncoder = encoder();
            String encoded = passwordEncoder.encode(MAX_LENGTH_PASSWORD.getBytes(StandardCharsets.UTF_8));
            assertTrue(passwordEncoder.matches((MAX_LENGTH_PASSWORD + "y").getBytes(StandardCharsets.UTF_8), encoded));
            assertFalse(passwordEncoder.matches("y" + MAX_LENGTH_PASSWORD.substring(1)
                    .getBytes(StandardCharsets.UTF_8), encoded));
        }
    }
}
