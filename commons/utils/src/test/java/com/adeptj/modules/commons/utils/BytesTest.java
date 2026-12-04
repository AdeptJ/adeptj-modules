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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Tests for {@link Bytes}.
 *
 * <p>The SHA-256 values used here are the NIST published test vectors.</p>
 */
@DisplayName("Bytes")
class BytesTest {

    private static final HexFormat HEX = HexFormat.of();

    private static final String SHA_256_OF_EMPTY =
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    private static final String SHA_256_OF_ABC =
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    @Nested
    @DisplayName("#toByteArray(char[])")
    class ToByteArray {

        @Test
        void encodesAsciiCharsAsUtf8() {
            assertArrayEquals("abc".getBytes(StandardCharsets.UTF_8), Bytes.toByteArray("abc".toCharArray()));
        }

        @Test
        void encodesMultiByteCharsAsUtf8() {
            String text = "é€漢";
            assertArrayEquals(text.getBytes(StandardCharsets.UTF_8), Bytes.toByteArray(text.toCharArray()));
        }

        @Test
        void emptyCharArrayYieldsEmptyArray() {
            assertEquals(0, Bytes.toByteArray(new char[0]).length);
        }

        @Test
        void doesNotLeakBufferBackingArrayPadding() {
            // the returned array must be trimmed to the encoded length, not the buffer capacity
            byte[] result = Bytes.toByteArray("abcdefghij".toCharArray());
            assertEquals(10, result.length);
        }
    }

    @Nested
    @DisplayName("#sha256Digest(byte[])")
    class Sha256Digest {

        @ParameterizedTest(name = "SHA-256 of \"{1}\" is {2}")
        @CsvSource({
                "'', " + "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                "abc, " + "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq, "
                        + "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1"
        })
        void matchesPublishedTestVectors(String input, String expectedHex) {
            assertEquals(expectedHex, HEX.formatHex(Bytes.sha256Digest(input.getBytes(StandardCharsets.UTF_8))));
        }

        @Test
        @DisplayName("digest is always 32 bytes")
        void digestIs256Bits() {
            assertEquals(32, Bytes.sha256Digest("anything".getBytes(StandardCharsets.UTF_8)).length);
        }

        @Test
        @DisplayName("same input always produces the same digest")
        void isDeterministic() {
            byte[] input = "stable input".getBytes(StandardCharsets.UTF_8);
            assertArrayEquals(Bytes.sha256Digest(input), Bytes.sha256Digest(input));
        }

        @Test
        @DisplayName("different inputs produce different digests")
        void isCollisionFreeForDistinctInputs() {
            byte[] first = Bytes.sha256Digest("first".getBytes(StandardCharsets.UTF_8));
            byte[] second = Bytes.sha256Digest("second".getBytes(StandardCharsets.UTF_8));
            assertFalse(java.util.Arrays.equals(first, second));
        }
    }

    @Nested
    @DisplayName("#sha256DigestAsBase64(String)")
    class Sha256DigestAsBase64 {

        @Test
        @DisplayName("is the base64 form of the raw digest")
        void isBase64OfRawDigest() {
            byte[] raw = Bytes.sha256Digest("abc".getBytes(StandardCharsets.UTF_8));
            assertArrayEquals(raw, Base64.getDecoder().decode(Bytes.sha256DigestAsBase64("abc")));
        }

        @Test
        @DisplayName("encodes the published ABC vector")
        void matchesPublishedVector() {
            String expected = Base64.getEncoder()
                    .encodeToString(HEX.parseHex(SHA_256_OF_ABC));
            assertArrayEquals(expected.getBytes(StandardCharsets.US_ASCII), Bytes.sha256DigestAsBase64("abc"));
        }

        @Test
        @DisplayName("empty text digests to the empty-input vector")
        void handlesEmptyText() {
            String encoded = new String(Bytes.sha256DigestAsBase64(""), StandardCharsets.US_ASCII);
            assertEquals(SHA_256_OF_EMPTY, HEX.formatHex(Base64.getDecoder().decode(encoded)));
        }

        @Test
        @DisplayName("result is valid base64 with no line separators")
        void isSingleLineBase64() {
            String encoded = new String(Bytes.sha256DigestAsBase64("a longer value to encode"),
                    StandardCharsets.US_ASCII);
            assertFalse(encoded.contains("\n") || encoded.contains("\r"));
        }
    }

    @Test
    @DisplayName("SHA_256 constant used by the implementation is the JCA name")
    void sha256AlgorithmConstant() {
        assertEquals("SHA-256", Constants.SHA_256);
    }
}
