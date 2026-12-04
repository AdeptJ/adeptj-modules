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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link MultipartRequest}.
 */
@DisplayName("MultipartRequest")
class MultipartRequestTest {

    @Nested
    @DisplayName("#getParts()")
    class GetParts {

        @Test
        @DisplayName("no part means a null map, not an empty one")
        void noPartsMeansNull() {
            assertNull(new MultipartRequest().getParts());
        }

        @Test
        @DisplayName("the same map instance is returned on every call")
        void mapInstanceIsStable() {
            MultipartRequest request = new MultipartRequest();
            request.addPart("a", new Part());
            assertSame(request.getParts(), request.getParts());
        }

        @Test
        @DisplayName("getParts exposes the live map")
        void mapIsLive() {
            MultipartRequest request = new MultipartRequest();
            request.addPart("a", new Part());
            Map<String, Part> parts = request.getParts();
            Part extra = new Part();
            extra.setText("extra");
            parts.put("b", extra);
            assertEquals(2, request.getParts().size());
        }
    }

    @Nested
    @DisplayName("#addPart(String, Part)")
    class AddPart {

        @Test
        @DisplayName("the first add creates the map")
        void firstAddCreatesTheMap() {
            MultipartRequest request = new MultipartRequest();
            assertNull(request.getParts());
            request.addPart("field", new Part());
            assertNotNull(request.getParts());
            assertEquals(1, request.getParts().size());
        }

        @Test
        @DisplayName("parts are stored under the given key")
        void partsAreStoredUnderTheKey() {
            MultipartRequest request = new MultipartRequest();
            Part text = new Part();
            text.setText("hello");
            Part binary = new Part();
            binary.setBytes(new byte[]{1, 2, 3});

            request.addPart("text", text);
            request.addPart("binary", binary);

            assertSame(text, request.getParts().get("text"));
            assertSame(binary, request.getParts().get("binary"));
            assertEquals("hello", request.getParts().get("text").getText());
        }

        @Test
        @DisplayName("the same key replaces the earlier part")
        void sameKeyReplaces() {
            MultipartRequest request = new MultipartRequest();
            Part first = new Part();
            first.setText("first");
            Part second = new Part();
            second.setText("second");

            request.addPart("file", first);
            request.addPart("file", second);

            assertEquals(1, request.getParts().size());
            assertSame(second, request.getParts().get("file"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"f", "", " ", "a/b", "file-name.pdf", "with space"})
        @DisplayName("any string is accepted as a part name")
        void acceptsAnyKey(String key) {
            MultipartRequest request = new MultipartRequest();
            request.addPart(key, new Part());
            assertSame(request.getParts().get(key), request.getParts().values().iterator().next());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null part is accepted and stored")
        void nullPartIsAccepted() {
            MultipartRequest request = new MultipartRequest();
            request.addPart("empty", null);
            assertEquals(1, request.getParts().size());
            assertNull(request.getParts().get("empty"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null key is accepted and stored")
        void nullKeyIsAccepted() {
            MultipartRequest request = new MultipartRequest();
            Part part = new Part();
            part.setText("value");
            request.addPart(null, part);
            assertSame(part, request.getParts().get(null));
        }

        @ParameterizedTest(name = "{0} parts")
        @CsvSource({"1", "2", "10", "100"})
        @DisplayName("any number of parts is kept")
        void keepsEveryPart(int count) {
            MultipartRequest request = new MultipartRequest();
            for (int i = 0; i < count; i++) {
                Part part = new Part();
                part.setText("value-" + i);
                request.addPart("field-" + i, part);
            }
            assertEquals(count, request.getParts().size());
            for (int i = 0; i < count; i++) {
                assertEquals("value-" + i, request.getParts().get("field-" + i).getText());
            }
            assertTrue(request.getParts().containsKey("field-0"));
        }
    }
}
