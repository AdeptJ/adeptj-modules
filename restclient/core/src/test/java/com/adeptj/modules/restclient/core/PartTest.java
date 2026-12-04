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

package com.adeptj.modules.restclient.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests for {@link Part}.
 */
@DisplayName("Part")
class PartTest {

    @Nested
    @DisplayName("#setText / #getText")
    class Text {

        @ParameterizedTest
        @ValueSource(strings = {"value", "", " ", "multi\nline"})
        @DisplayName("the text is stored as given")
        void textIsStoredVerbatim(String text) {
            Part part = new Part();
            part.setText(text);
            assertEquals(text, part.getText());
        }

        @Test
        @DisplayName("null clears the text")
        void textMayBeNull() {
            Part part = new Part();
            part.setText("x");
            part.setText(null);
            assertNull(part.getText());
        }
    }

    @Nested
    @DisplayName("#setBytes / #getBytes")
    class Bytes {

        @Test
        @DisplayName("the bytes are stored by reference, no defensive copy")
        void bytesAreStoredByReference() {
            byte[] payload = "payload".getBytes(StandardCharsets.UTF_8);
            Part part = new Part();
            part.setBytes(payload);
            assertSame(payload, part.getBytes());
            assertArrayEquals("payload".getBytes(StandardCharsets.UTF_8), part.getBytes());
        }

        @Test
        @DisplayName("an empty array is kept as an empty array")
        void emptyArrayIsKept() {
            Part part = new Part();
            part.setBytes(new byte[0]);
            assertEquals(0, part.getBytes().length);
        }

        @Test
        @DisplayName("binary content is preserved byte for byte")
        void binaryContentIsPreserved() {
            byte[] binary = new byte[256];
            for (int i = 0; i < 256; i++) {
                binary[i] = (byte) i;
            }
            Part part = new Part();
            part.setBytes(binary);
            assertArrayEquals(binary, part.getBytes());
        }

        @Test
        @DisplayName("null clears the bytes")
        void bytesMayBeNull() {
            Part part = new Part();
            part.setBytes(new byte[]{1, 2});
            part.setBytes(null);
            assertNull(part.getBytes());
        }
    }

    @Nested
    @DisplayName("#setStream / #getStream")
    class Stream {

        @Test
        @DisplayName("the stream is stored by reference")
        void streamIsStoredByReference() {
            InputStream stream = new ByteArrayInputStream(new byte[]{1});
            Part part = new Part();
            part.setStream(stream);
            assertSame(stream, part.getStream());
        }

        @Test
        @DisplayName("null clears the stream")
        void streamMayBeNull() {
            Part part = new Part();
            part.setStream(new ByteArrayInputStream(new byte[0]));
            part.setStream(null);
            assertNull(part.getStream());
        }

        @Test
        @DisplayName("the stream is not read or closed by the part")
        void streamIsNotConsumed() {
            TrackingStream stream = new TrackingStream();
            new Part().setStream(stream);
            assertEquals(0, stream.reads);
            assertFalse(stream.closed);
        }
    }

    @Test
    @DisplayName("a fresh part carries no payload at all")
    void defaultsAreNull() {
        Part part = new Part();
        assertNull(part.getText());
        assertNull(part.getBytes());
        assertNull(part.getStream());
    }

    @Test
    @DisplayName("SUSPECTED BUG: text, bytes and stream may all be set at once, nothing is exclusive")
    void allThreePayloadsCanCoexist() {
        Part part = new Part();
        part.setText("text");
        part.setBytes("bytes".getBytes(StandardCharsets.UTF_8));
        part.setStream(new ByteArrayInputStream(new byte[0]));
        assertEquals("text", part.getText());
        assertEquals(5, part.getBytes().length);
        assertNotNull(part.getStream());
    }

    private static final class TrackingStream extends InputStream {

        private int reads;

        private boolean closed;

        @Override
        public int read() {
            reads++;
            return -1;
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
