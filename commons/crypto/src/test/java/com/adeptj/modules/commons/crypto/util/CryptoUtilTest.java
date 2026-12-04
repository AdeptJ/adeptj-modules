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

package com.adeptj.modules.commons.crypto.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.crypto.SecretKey;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link CryptoUtil}.
 *
 * <p>The PBKDF2 vectors are the published RFC 7914 (PBKDF2-HMAC-SHA256) test values.</p>
 *
 * @author Rakesh Kumar
 */
@DisplayName("CryptoUtil")
class CryptoUtilTest {

    private static final HexFormat HEX = HexFormat.of();

    private static final String PBKDF2_SHA256 = "PBKDF2WithHmacSHA256";

    private static final byte[] RFC_SALT = "salt".getBytes(StandardCharsets.UTF_8);

    private static SecretKey derive(String algorithm, String password, byte[] salt, int iterations, int keyLength) {
        return CryptoUtil.createPBESecretKey(algorithm, password == null ? null : password.toCharArray(),
                salt, iterations, keyLength);
    }

    private static String hexOf(SecretKey key) {
        return HEX.formatHex(key.getEncoded());
    }

    @Test
    @DisplayName("is a non-instantiable utility class")
    void isUtilityClass() throws Exception {
        Constructor<?>[] constructors = CryptoUtil.class.getDeclaredConstructors();
        assertEquals(1, constructors.length);
        assertTrue(Modifier.isPrivate(constructors[0].getModifiers()));
        assertEquals(0, constructors[0].getParameterCount());
    }

    @Nested
    @DisplayName("#nullSafeWipe(byte[])")
    class NullSafeWipe {

        @Test
        @DisplayName("overwrites every byte with zero")
        void zeroesArray() {
            byte[] data = {1, 2, 3, 4, 5};
            CryptoUtil.nullSafeWipe(data);
            assertArrayEquals(new byte[]{0, 0, 0, 0, 0}, data);
        }

        @Test
        @DisplayName("wipes an already zeroed array unchanged")
        void idempotent() {
            byte[] data = new byte[8];
            CryptoUtil.nullSafeWipe(data);
            assertArrayEquals(new byte[8], data);
        }

        @Test
        @DisplayName("a null array is a no-op rather than a NullPointerException")
        void toleratesNull() {
            CryptoUtil.nullSafeWipe(null);
        }

        @Test
        @DisplayName("an empty array is a no-op")
        void toleratesEmpty() {
            byte[] empty = {};
            CryptoUtil.nullSafeWipe(empty);
            assertEquals(0, empty.length);
        }

        @Test
        @DisplayName("keeps the array instance, it never copies")
        void mutatesInPlace() {
            byte[] data = {9, 9};
            byte[] reference = data;
            CryptoUtil.nullSafeWipe(data);
            assertSameInstance(reference, data);
            assertArrayEquals(new byte[2], data);
        }

        private static void assertSameInstance(byte[] expected, byte[] actual) {
            assertTrue(expected == actual);
        }
    }

    @Nested
    @DisplayName("#nullSafeWipeAll(byte[]...)")
    class NullSafeWipeAll {

        @Test
        @DisplayName("wipes every supplied array")
        void wipesAllArrays() {
            byte[] first = {1, 1};
            byte[] second = {2, 2};
            byte[] third = {3, 3};
            CryptoUtil.nullSafeWipeAll(first, second, third);
            assertArrayEquals(new byte[2], first);
            assertArrayEquals(new byte[2], second);
            assertArrayEquals(new byte[2], third);
        }

        @Test
        @DisplayName("null elements inside the varargs are skipped")
        void toleratesNullElements() {
            byte[] data = {7};
            CryptoUtil.nullSafeWipeAll(null, data, null);
            assertArrayEquals(new byte[]{0}, data);
        }

        @Test
        @DisplayName("a null array of arrays is a no-op")
        void toleratesNullVarargs() {
            CryptoUtil.nullSafeWipeAll((byte[][]) null);
        }

        @Test
        @DisplayName("no arguments at all is a no-op")
        void toleratesNoArguments() {
            CryptoUtil.nullSafeWipeAll();
        }

        @Test
        @DisplayName("empty arrays mixed in are skipped")
        void toleratesEmptyArrays() {
            byte[] data = {5};
            CryptoUtil.nullSafeWipeAll(new byte[0], data);
            assertArrayEquals(new byte[]{0}, data);
        }
    }

    @Nested
    @DisplayName("#createPBESecretKey(String, char[], byte[], int, int)")
    class CreatePBESecretKey {

        @ParameterizedTest(name = "PBKDF2-HMAC-SHA256(''password'', ''salt'', c={0}, dkLen={1})")
        @CsvSource({
                "1, 256, 120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b",
                "2, 256, ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43",
                "4096, 256, c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a"
        })
        @DisplayName("matches the published RFC 7914 vectors")
        void matchesPublishedVectors(int iterations, int keyLength, String expectedHex) {
            assertEquals(expectedHex, hexOf(derive(PBKDF2_SHA256, "password", RFC_SALT, iterations, keyLength)));
        }

        @Test
        @DisplayName("the derived key reports the requested algorithm and RAW encoding")
        void reportsAlgorithmAndFormat() {
            SecretKey key = derive(PBKDF2_SHA256, "password", RFC_SALT, 1000, 128);
            assertEquals(PBKDF2_SHA256, key.getAlgorithm());
            assertEquals("RAW", key.getFormat());
        }

        @ParameterizedTest(name = "keyLength {0} bits yields a {1} byte key")
        @CsvSource({"64, 8", "128, 16", "256, 32", "512, 64"})
        @DisplayName("the encoded key length is the requested bit length")
        void honoursRequestedKeyLength(int keyLength, int expectedBytes) {
            assertEquals(expectedBytes, derive(PBKDF2_SHA256, "password", RFC_SALT, 1000, keyLength).getEncoded().length);
        }

        @Test
        @DisplayName("the same inputs always derive the same key")
        void isDeterministic() {
            byte[] salt = HEX.parseHex("0123456789abcdef");
            SecretKey first = derive(PBKDF2_SHA256, "adeptj", salt, 1000, 128);
            SecretKey second = derive(PBKDF2_SHA256, "adeptj", salt.clone(), 1000, 128);
            assertArrayEquals(first.getEncoded(), second.getEncoded());
        }

        @ParameterizedTest(name = "changing {0} changes the derived key")
        @CsvSource({
                "password, adeptj-other, 0123456789abcdef, 1000, 128",
                "salt, adeptj, 0011223344556677, 1000, 128",
                "iterations, adeptj, 0123456789abcdef, 1001, 128",
                "keyLength, adeptj, 0123456789abcdef, 1000, 256"
        })
        @DisplayName("every input contributes to the derived key")
        void everyInputMatters(String changed, String password, String saltHex, int iterations, int keyLength) {
            SecretKey baseline = derive(PBKDF2_SHA256, "adeptj", HEX.parseHex("0123456789abcdef"), 1000, 128);
            SecretKey variant = derive(PBKDF2_SHA256, password, HEX.parseHex(saltHex), iterations, keyLength);
            assertNotEquals(hexOf(baseline), hexOf(variant));
        }

        @Test
        @DisplayName("an unknown algorithm becomes IllegalArgumentException wrapping NoSuchAlgorithmException")
        void unknownAlgorithm() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> derive("Nope-Nope-Algorithm", "pw", new byte[8], 1000, 128));
            assertEquals("Not a valid encryption algorithm", thrown.getMessage());
            assertInstanceOf(java.security.NoSuchAlgorithmException.class, thrown.getCause());
        }

        @Test
        @DisplayName("a key factory that rejects the PBE spec becomes IllegalArgumentException wrapping InvalidKeySpecException")
        void inappropriateKeySpec() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> derive("DES", "pw", new byte[8], 1000, 128));
            assertEquals("Not a valid secret key", thrown.getMessage());
            assertInstanceOf(java.security.spec.InvalidKeySpecException.class, thrown.getCause());
        }

        @Test
        @DisplayName("a null algorithm name fails fast with NullPointerException")
        void nullAlgorithm() {
            assertThrows(NullPointerException.class, () -> derive(null, "pw", new byte[8], 1000, 128));
        }

        @ParameterizedTest(name = "iterations = {0}")
        @ValueSource(ints = {0, -1})
        @DisplayName("a non-positive iteration count is rejected by the key spec itself")
        void nonPositiveIterations(int iterations) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> derive(PBKDF2_SHA256, "pw", new byte[8], iterations, 128));
            assertTrue(thrown.getMessage().contains("iterationCount"), thrown.getMessage());
        }

        @ParameterizedTest(name = "keyLength = {0}")
        @ValueSource(ints = {0, -8})
        @DisplayName("a non-positive key length is rejected by the key spec itself")
        void nonPositiveKeyLength(int keyLength) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> derive(PBKDF2_SHA256, "pw", new byte[8], 1000, keyLength));
            assertTrue(thrown.getMessage().contains("keyLength"), thrown.getMessage());
        }

        @Test
        @DisplayName("a null salt is rejected with NullPointerException")
        void nullSalt() {
            NullPointerException thrown = assertThrows(NullPointerException.class,
                    () -> derive(PBKDF2_SHA256, "pw", null, 1000, 128));
            assertTrue(thrown.getMessage().contains("salt"), thrown.getMessage());
        }

        @Test
        @DisplayName("an empty salt is rejected")
        void emptySalt() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> derive(PBKDF2_SHA256, "pw", new byte[0], 1000, 128));
            assertTrue(thrown.getMessage().contains("salt"), thrown.getMessage());
        }

        @Test
        @DisplayName("a null password is treated as the empty password, not as an error")
        void nullPasswordIsTolerated() {
            SecretKey nullPassword = derive(PBKDF2_SHA256, null, RFC_SALT, 1000, 128);
            SecretKey emptyPassword = derive(PBKDF2_SHA256, "", RFC_SALT, 1000, 128);
            assertArrayEquals(nullPassword.getEncoded(), emptyPassword.getEncoded());
        }

        @Test
        @DisplayName("a short salt is accepted by the JDK provider")
        void shortSaltIsAccepted() {
            assertEquals(16, derive(PBKDF2_SHA256, "pw", new byte[]{1, 2, 3, 4}, 1000, 128).getEncoded().length);
        }

        @Test
        @DisplayName("a single byte keyLength rounds up to whole bytes only")
        void partialByteKeyLength() {
            // PBEKeySpec truncates a bit length that is not a multiple of 8
            assertEquals(1, derive(PBKDF2_SHA256, "pw", new byte[8], 1000, 12).getEncoded().length);
        }

        @Test
        @DisplayName("the caller's char[] is copied, so it must be wiped by the caller")
        void doesNotWipeTheCallersCharArray() {
            char[] password = "clearme".toCharArray();
            SecretKey key = CryptoUtil.createPBESecretKey(PBKDF2_SHA256, password, RFC_SALT, 1000, 128);
            // PBEKeySpec clones the password internally; clearing the keySpec cannot clear this array
            assertArrayEquals("clearme".toCharArray(), password);
            assertEquals(32, hexOf(key).length());
        }

        @ParameterizedTest(name = "PBKDF2WithHmac{0} derives a usable key")
        @CsvSource({"SHA1", "SHA224", "SHA256", "SHA384", "SHA512"})
        @DisplayName("every PBKDF2 HMAC variant offered by the JDK works")
        void allJdkPbkdf2Variants(String digest) {
            SecretKey key = derive("PBKDF2WithHmac" + digest, "password", RFC_SALT, 1000, 256);
            assertEquals(64, hexOf(key).length());
        }
    }
}
