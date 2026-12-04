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

import com.adeptj.modules.commons.crypto.CryptoException;
import com.adeptj.modules.commons.crypto.CryptoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.framework.BundleContext;

import javax.crypto.AEADBadTagException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link AesGcmCryptoService}.
 *
 * <p>The OSGi framework properties the service activates with are mocked; no OSGi framework is
 * started. The asserted ciphertext layout is {@code hex(IV[12] || ciphertext || GCM tag[16])}.</p>
 *
 * @author Rakesh Kumar
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AesGcmCryptoService")
class AesGcmCryptoServiceTest {

    private static final String KEY_PROPERTY = "crypto.key";

    private static final String SALT_PROPERTY = "crypto.salt";

    private static final String ITERATIONS_PROPERTY = "crypto.iterations";

    private static final int IV_LENGTH = 12;

    private static final int TAG_LENGTH = 16;

    private static final HexFormat HEX = HexFormat.of();

    private static Map<String, String> properties() {
        Map<String, String> properties = new HashMap<>();
        properties.put(KEY_PROPERTY, "adeptj-secret");
        properties.put(SALT_PROPERTY, "0123456789abcdef");
        properties.put(ITERATIONS_PROPERTY, "1000");
        return properties;
    }

    private static BundleContext framework(Map<String, String> properties) {
        BundleContext context = mock(BundleContext.class);
        when(context.getProperty(anyString()))
                .thenAnswer(invocation -> properties.get(invocation.<String>getArgument(0)));
        return context;
    }

    private static AesGcmCryptoService service(Map<String, String> properties) {
        return new AesGcmCryptoService(framework(properties));
    }

    private static AesGcmCryptoService service() {
        return service(properties());
    }

    private static int utf8Length(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    private static void assertAuthenticationFailure(String cipherText, AesGcmCryptoService cryptoService) {
        CryptoException thrown = assertThrows(CryptoException.class, () -> cryptoService.decrypt(cipherText));
        IllegalStateException paddingFailure = assertInstanceOf(IllegalStateException.class, thrown.getCause());
        assertEquals("Unable to invoke Cipher due to bad padding", paddingFailure.getMessage());
        assertInstanceOf(AEADBadTagException.class, paddingFailure.getCause());
    }

    @Nested
    @DisplayName("activation from OSGi framework properties")
    class Activation {

        @Test
        @DisplayName("reads each framework property exactly once while activating")
        void readsEachPropertyOnce() {
            BundleContext context = framework(properties());
            new AesGcmCryptoService(context);
            verify(context).getProperty(KEY_PROPERTY);
            verify(context).getProperty(SALT_PROPERTY);
            verify(context).getProperty(ITERATIONS_PROPERTY);
        }

        @ParameterizedTest(name = "[{0}] = ''{1}''")
        @CsvSource({
                "crypto.key, ''",
                "crypto.salt, ''",
                "crypto.iterations, ''"
        })
        @DisplayName("an empty framework property fails activation with IllegalStateException, not CryptoException")
        void emptyPropertyFailsActivation(String property, String value) {
            Map<String, String> properties = properties();
            properties.put(property, value);
            IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> service(properties));
            assertEquals("OSGi framework property [" + property + "] can't be null or empty!!", thrown.getMessage());
        }

        @ParameterizedTest(name = "missing {0}")
        @CsvSource({KEY_PROPERTY, SALT_PROPERTY, ITERATIONS_PROPERTY})
        @DisplayName("a missing (null) framework property fails activation with IllegalStateException")
        void missingPropertyFailsActivation(String property) {
            Map<String, String> properties = properties();
            properties.remove(property);
            IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> service(properties));
            assertEquals("OSGi framework property [" + property + "] can't be null or empty!!", thrown.getMessage());
        }

        @ParameterizedTest(name = "salt ''{0}''")
        @CsvSource({"abc", "zz0123456789abcd", "0123456789abcdeg"})
        @DisplayName("a salt that is not hex fails activation with IllegalArgumentException from the hex codec")
        void saltMustBeHex(String salt) {
            Map<String, String> properties = properties();
            properties.put(SALT_PROPERTY, salt);
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, () -> service(properties));
            assertTrue(thrown.getMessage().startsWith("Hex-encoded string must have an even number of characters")
                    || thrown.getMessage().startsWith("Detected a Non-hex character"), thrown.getMessage());
        }

        @ParameterizedTest(name = "iterations ''{0}''")
        @CsvSource({"abc", "' '", "1e3", "10.0"})
        @DisplayName("a non numeric iteration count surfaces the raw NumberFormatException")
        void iterationsMustBeAnInteger(String iterations) {
            Map<String, String> properties = properties();
            properties.put(ITERATIONS_PROPERTY, iterations);
            NumberFormatException thrown = assertThrows(NumberFormatException.class, () -> service(properties));
            assertTrue(thrown.getMessage().startsWith("For input string"), thrown.getMessage());
        }

        @ParameterizedTest(name = "iterations {0}")
        @ValueSource(ints = {-5, 0, 1, 999})
        @DisplayName("fewer than 1000 iterations is rejected")
        void iterationsBelowMinimumRejected(int iterations) {
            Map<String, String> properties = properties();
            properties.put(ITERATIONS_PROPERTY, String.valueOf(iterations));
            IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> service(properties));
            assertEquals("OSGi framework property [crypto.iterations] should be greater than or equal to [1000]!!",
                    thrown.getMessage());
        }

        @ParameterizedTest(name = "iterations ''{0}''")
        @CsvSource({"1000", "001000", "1001", "2000"})
        @DisplayName("the accepted iteration boundaries activate fine")
        void acceptedIterationBoundaries(String iterations) {
            Map<String, String> properties = properties();
            properties.put(ITERATIONS_PROPERTY, iterations);
            AesGcmCryptoService cryptoService = assertDoesNotThrow(() -> service(properties));
            assertEquals("round trip", cryptoService.decrypt(cryptoService.encrypt("round trip")));
        }

        @Test
        @DisplayName("a zero padded iteration count means the same amount of PBKDF2 work")
        void leadingZeroIterationsProduceTheSameKey() {
            Map<String, String> padded = properties();
            padded.put(ITERATIONS_PROPERTY, "001000");
            String cipherText = service().encrypt("same key");
            assertEquals("same key", service(padded).decrypt(cipherText));
        }

        @Test
        @DisplayName("a blank key is accepted, the property is only checked for emptiness")
        void blankKeyIsAccepted() {
            Map<String, String> properties = properties();
            properties.put(KEY_PROPERTY, " ");
            AesGcmCryptoService cryptoService = service(properties);
            assertEquals("value", cryptoService.decrypt(cryptoService.encrypt("value")));
        }

        @Test
        @DisplayName("the salt is hex, so its case is not significant")
        void saltHexIsCaseInsensitive() {
            Map<String, String> upperCase = properties();
            upperCase.put(SALT_PROPERTY, "0123456789ABCDEF");
            assertEquals("interop", service(upperCase).decrypt(service().encrypt("interop")));
        }

        @Test
        @DisplayName("a two byte salt is accepted by the JDK PBKDF2 provider")
        void shortSaltIsAccepted() {
            Map<String, String> properties = properties();
            properties.put(SALT_PROPERTY, "abcd");
            AesGcmCryptoService cryptoService = service(properties);
            assertEquals("short salt", cryptoService.decrypt(cryptoService.encrypt("short salt")));
        }

        @Test
        @DisplayName("a different salt produces an incompatible key")
        void saltChangesTheKey() {
            String cipherText = service().encrypt("secret");
            Map<String, String> other = properties();
            other.put(SALT_PROPERTY, "ffeeddccbbaa9988");
            assertAuthenticationFailure(cipherText, service(other));
        }

        @Test
        @DisplayName("is a CryptoService")
        void implementsCryptoService() {
            assertInstanceOf(CryptoService.class, service());
        }
    }

    @Nested
    @DisplayName("#encrypt(String)")
    class Encrypt {

        @ParameterizedTest(name = "ciphertext of ''{0}'' is {1} hex chars")
        @CsvSource({
                "a, 58",
                "abc, 62",
                "'AdeptJ Crypto', 82",
                "'   ', 62"
        })
        @DisplayName("ciphertext length is hex(12 byte IV + ciphertext + 16 byte tag)")
        void ciphertextLength(String plainText, int expectedHexLength) {
            String cipherText = service().encrypt(plainText);
            assertEquals(expectedHexLength, cipherText.length(), plainText);
            assertEquals(2 * (IV_LENGTH + utf8Length(plainText) + TAG_LENGTH), cipherText.length());
        }

        @Test
        @DisplayName("ciphertext is lower case hex")
        void cipherTextIsLowerCaseHex() {
            assertTrue(service().encrypt("some text").matches("^[0-9a-f]+$"));
        }

        @Test
        @DisplayName("the hex encoded plaintext never appears in the ciphertext")
        void plaintextIsNotInCiphertext() {
            String plainText = "top-secret-value";
            String cipherText = service().encrypt(plainText);
            assertFalse(cipherText.contains(HEX.formatHex(plainText.getBytes(StandardCharsets.UTF_8))));
        }

        @Test
        @DisplayName("encrypting the same text twice yields different ciphertext (fresh IV per call)")
        void usesAFreshIvPerCall() {
            AesGcmCryptoService cryptoService = service();
            assertNotEquals(cryptoService.encrypt("same"), cryptoService.encrypt("same"));
        }

        @Test
        @DisplayName("a fresh IV also changes the whole ciphertext body, GCM is a stream cipher")
        void freshIvChangesCiphertextBodyToo() {
            AesGcmCryptoService cryptoService = service();
            byte[] first = HEX.parseHex(cryptoService.encrypt("identical"));
            byte[] second = HEX.parseHex(cryptoService.encrypt("identical"));
            assertEquals(first.length, second.length);
            assertFalse(Arrays.equals(Arrays.copyOfRange(first, 0, IV_LENGTH),
                    Arrays.copyOfRange(second, 0, IV_LENGTH)));
            assertFalse(Arrays.equals(first, second));
            assertEquals("identical", cryptoService.decrypt(HEX.formatHex(first)));
            assertEquals("identical", cryptoService.decrypt(HEX.formatHex(second)));
        }

        @Test
        @DisplayName("distinct plaintexts of equal length produce distinct ciphertexts")
        void distinctPlainTextsDistinctCiphertexts() {
            AesGcmCryptoService cryptoService = service();
            assertNotEquals(cryptoService.encrypt("aaaaaaaa"), cryptoService.encrypt("bbbbbbbb"));
        }

        @ParameterizedTest(name = "encrypt(''{0}'')")
        @ValueSource(strings = {"a", "abc", "AdeptJ Crypto", " ", "tab\tnewline\nline", "{\"k\":\"v\"}"})
        @DisplayName("every non empty text round trips")
        void roundTrips(String plainText) {
            AesGcmCryptoService cryptoService = service();
            assertEquals(plainText, cryptoService.decrypt(cryptoService.encrypt(plainText)));
        }

        @Test
        @DisplayName("multi byte UTF-8 round trips byte for byte")
        void roundTripsMultiByteUtf8() {
            AesGcmCryptoService cryptoService = service();
            String plainText = "AdeptJ \u00e9\u20ac\u6f22 emoji \u2192";
            byte[] decrypted = cryptoService.decrypt(cryptoService.encrypt(plainText))
                    .getBytes(StandardCharsets.UTF_8);
            assertArrayEquals(plainText.getBytes(StandardCharsets.UTF_8), decrypted);
        }

        @Test
        @DisplayName("a large payload round trips and keeps the expected length")
        void roundTripsLargePayload() {
            String plainText = "x".repeat(50_000);
            AesGcmCryptoService cryptoService = service();
            String cipherText = cryptoService.encrypt(plainText);
            assertEquals(2 * (IV_LENGTH + utf8Length(plainText) + TAG_LENGTH), cipherText.length());
            assertEquals(plainText, cryptoService.decrypt(cipherText));
        }

        @ParameterizedTest(name = "encrypt({0})")
        @NullAndEmptySource
        @DisplayName("null and empty plaintext are rejected with the documented message")
        void rejectsNullOrEmpty(String plainText) {
            CryptoException thrown = assertThrows(CryptoException.class, () -> service().encrypt(plainText));
            IllegalArgumentException cause = assertInstanceOf(IllegalArgumentException.class, thrown.getCause());
            assertEquals("plainText can't be null!!", cause.getMessage());
        }

        @Test
        @DisplayName("the CryptoException message is the wrapped failure's toString")
        void exceptionMessageComesFromTheCause() {
            CryptoException thrown = assertThrows(CryptoException.class, () -> service().encrypt(""));
            assertEquals("java.lang.IllegalArgumentException: plainText can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("whitespace only text is encrypted, emptiness is the only rejection")
        void blankTextIsEncrypted() {
            AesGcmCryptoService cryptoService = service();
            assertEquals("   ", cryptoService.decrypt(cryptoService.encrypt("   ")));
        }
    }

    @Nested
    @DisplayName("#decrypt(String)")
    class Decrypt {

        @Test
        @DisplayName("hex decoding is case insensitive")
        void acceptsUpperCaseHex() {
            AesGcmCryptoService cryptoService = service();
            String cipherText = cryptoService.encrypt("AdeptJ Crypto");
            assertEquals("AdeptJ Crypto", cryptoService.decrypt(cipherText.toUpperCase()));
        }

        @Test
        @DisplayName("a second service built from the same properties decrypts the first one's output")
        void keyDerivationIsDeterministic() {
            assertEquals("shared key", service().decrypt(service().encrypt("shared key")));
        }

        @Test
        @DisplayName("a service with a different key cannot decrypt")
        void wrongKeyFails() {
            String cipherText = service().encrypt("secret");
            Map<String, String> other = properties();
            other.put(KEY_PROPERTY, "adeptj-other-secret");
            assertAuthenticationFailure(cipherText, service(other));
        }

        @Test
        @DisplayName("a service with a different iteration count cannot decrypt")
        void wrongIterationCountFails() {
            String cipherText = service().encrypt("secret");
            Map<String, String> other = properties();
            other.put(ITERATIONS_PROPERTY, "2000");
            assertAuthenticationFailure(cipherText, service(other));
        }

        @ParameterizedTest(name = "flip the byte at offset {0}")
        @CsvSource({"0", "11", "12", "25", "44"})
        @DisplayName("tampering with the IV, the ciphertext or the tag fails authentication")
        void tamperingFails(int byteOffset) {
            AesGcmCryptoService cryptoService = service();
            byte[] cipherBytes = HEX.parseHex(cryptoService.encrypt("integrity matters"));
            cipherBytes[byteOffset] ^= 1;
            assertAuthenticationFailure(HEX.formatHex(cipherBytes), cryptoService);
        }

        @Test
        @DisplayName("a truncated ciphertext fails authentication")
        void truncatedCipherTextFails() {
            AesGcmCryptoService cryptoService = service();
            byte[] cipherBytes = HEX.parseHex(cryptoService.encrypt("truncate me"));
            assertAuthenticationFailure(HEX.formatHex(Arrays.copyOf(cipherBytes, cipherBytes.length - 1)),
                    cryptoService);
        }

        @Test
        @DisplayName("the GCM tag is what carries integrity: dropping it fails authentication")
        void taglessCipherTextFails() {
            AesGcmCryptoService cryptoService = service();
            byte[] cipherBytes = HEX.parseHex(cryptoService.encrypt("no tag"));
            assertAuthenticationFailure(
                    HEX.formatHex(Arrays.copyOfRange(cipherBytes, 0, cipherBytes.length - TAG_LENGTH)), cryptoService);
        }

        @ParameterizedTest(name = "decrypt(''{0}'')")
        @CsvSource({"00", "abcd", "0011223344556677"})
        @DisplayName("valid hex shorter than the IV surfaces an ArrayIndexOutOfBoundsException")
        void hexShorterThanIv(String cipherText) {
            CryptoException thrown = assertThrows(CryptoException.class, () -> service().decrypt(cipherText));
            assertInstanceOf(ArrayIndexOutOfBoundsException.class, thrown.getCause());
        }

        @ParameterizedTest(name = "decrypt({0})")
        @NullAndEmptySource
        @DisplayName("null and empty ciphertext are rejected with the documented message")
        void rejectsNullOrEmpty(String cipherText) {
            CryptoException thrown = assertThrows(CryptoException.class, () -> service().decrypt(cipherText));
            assertEquals("cipherText can't be null!!", thrown.getCause().getMessage());
        }

        @Test
        @DisplayName("an odd number of hex characters is rejected")
        void rejectsOddLengthHex() {
            CryptoException thrown = assertThrows(CryptoException.class, () -> service().decrypt("abc"));
            assertEquals("Hex-encoded string must have an even number of characters", thrown.getCause().getMessage());
        }

        @ParameterizedTest(name = "decrypt(''{0}'')")
        @CsvSource({"zzzz", "'    '", "0x0123"})
        @DisplayName("non hex characters are rejected")
        void rejectsNonHex(String cipherText) {
            CryptoException thrown = assertThrows(CryptoException.class, () -> service().decrypt(cipherText));
            assertTrue(thrown.getCause().getMessage().startsWith("Detected a Non-hex character"),
                    thrown.getCause().getMessage());
        }

        @Test
        @DisplayName("well formed hex of the right length that was not produced by this key fails authentication")
        void foreignCipherTextOfTheRightLengthFails() {
            assertAuthenticationFailure(HEX.formatHex(new byte[IV_LENGTH + 5 + TAG_LENGTH]), service());
        }
    }

    @Nested
    @DisplayName("service contract")
    class Contract {

        @Test
        @DisplayName("encrypt and decrypt are inverses across a mixed workload")
        void inversesAcrossWorkload() {
            AesGcmCryptoService cryptoService = service();
            for (int i = 0; i < 50; i++) {
                String plainText = "payload-" + i + "-é€";
                assertEquals(plainText, cryptoService.decrypt(cryptoService.encrypt(plainText)), "iteration " + i);
            }
        }

        @Test
        @DisplayName("a shared instance round trips every payload from several threads")
        void isUsableFromSeveralThreads() throws InterruptedException {
            AesGcmCryptoService cryptoService = service();
            int threads = 4;
            int iterations = 100;
            Thread[] workers = new Thread[threads];
            Throwable[] failure = new Throwable[1];
            for (int worker = 0; worker < threads; worker++) {
                final int id = worker;
                workers[worker] = new Thread(() -> {
                    for (int i = 0; i < iterations; i++) {
                        String plainText = "thread-" + id + "-payload-" + i;
                        if (!plainText.equals(cryptoService.decrypt(cryptoService.encrypt(plainText)))) {
                            failure[0] = new IllegalStateException("mismatch for " + plainText);
                            return;
                        }
                    }
                });
                workers[worker].start();
            }
            for (Thread worker : workers) {
                worker.join(60_000);
                assertFalse(worker.isAlive(), "worker thread did not finish");
            }
            assertNull(failure[0]);
        }

        @Test
        @DisplayName("the derived key is stable, so a long lived service keeps decrypting old ciphertext")
        void ciphertextRemainsReadable() {
            AesGcmCryptoService cryptoService = service();
            String first = cryptoService.encrypt("stored early");
            cryptoService.encrypt("other");
            cryptoService.encrypt("traffic");
            assertEquals("stored early", cryptoService.decrypt(first));
        }
    }
}
