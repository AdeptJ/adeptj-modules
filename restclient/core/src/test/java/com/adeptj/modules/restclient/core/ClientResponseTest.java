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

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests for {@link ClientResponse}.
 */
@DisplayName("ClientResponse")
class ClientResponseTest {

    @Nested
    @DisplayName("defaults")
    class Defaults {

        @Test
        @DisplayName("a fresh response carries no information at all")
        void everythingIsEmpty() {
            ClientResponse<String> response = new ClientResponse<>();
            assertEquals(0, response.getStatus());
            assertNull(response.getReason());
            assertNull(response.getHeaders());
            assertNull(response.getContent());
        }
    }

    @Nested
    @DisplayName("#setStatus / #getStatus")
    class Status {

        @ParameterizedTest(name = "status {0}")
        @CsvSource({"200", "204", "301", "400", "404", "429", "500", "503", "0", "-1", "999"})
        @DisplayName("the status is stored verbatim, no range validation")
        void statusIsStoredVerbatim(int status) {
            ClientResponse<Void> response = new ClientResponse<>();
            response.setStatus(status);
            assertEquals(status, response.getStatus());
        }

        @Test
        @DisplayName("the status can be changed repeatedly")
        void statusIsMutable() {
            ClientResponse<Void> response = new ClientResponse<>();
            response.setStatus(200);
            response.setStatus(500);
            assertEquals(500, response.getStatus());
        }
    }

    @Nested
    @DisplayName("#setReason / #getReason")
    class Reason {

        @ParameterizedTest
        @ValueSource(strings = {"OK", "Internal Server Error", "", " "})
        @DisplayName("the reason phrase is stored as given")
        void reasonIsStoredVerbatim(String reason) {
            ClientResponse<Void> response = new ClientResponse<>();
            response.setReason(reason);
            assertEquals(reason, response.getReason());
        }

        @Test
        @DisplayName("null clears the reason phrase")
        void reasonMayBeNull() {
            ClientResponse<Void> response = new ClientResponse<>();
            response.setReason("Not Found");
            response.setReason(null);
            assertNull(response.getReason());
        }
    }

    @Nested
    @DisplayName("#setHeaders / #getHeaders")
    class Headers {

        @Test
        @DisplayName("the given map is kept by reference, it is not copied")
        void headersAreKeptByReference() {
            Map<String, String> headers = new HashMap<>();
            headers.put("Content-Type", "application/json");
            ClientResponse<Void> response = new ClientResponse<>();
            response.setHeaders(headers);
            assertSame(headers, response.getHeaders());
            assertEquals("application/json", response.getHeaders().get("Content-Type"));
        }

        @Test
        @DisplayName("later mutations of the caller map are visible in the response")
        void headersAreALiveView() {
            Map<String, String> headers = new HashMap<>();
            ClientResponse<Void> response = new ClientResponse<>();
            response.setHeaders(headers);
            headers.put("X-Request-Id", "abc");
            assertEquals("abc", response.getHeaders().get("X-Request-Id"));
        }

        @Test
        @DisplayName("headers may be replaced by another map or by null")
        void headersMayBeReplaced() {
            ClientResponse<Void> response = new ClientResponse<>();
            response.setHeaders(Map.of("a", "1"));
            assertEquals(1, response.getHeaders().size());
            response.setHeaders(null);
            assertNull(response.getHeaders());
        }

        @Test
        @DisplayName("an immutable Map given by the transport stays as it is")
        void immutableHeadersAreKeptAsIs() {
            Map<String, String> immutable = Map.of("a", "1");
            ClientResponse<Void> response = new ClientResponse<>();
            response.setHeaders(immutable);
            assertSame(immutable, response.getHeaders());
            assertEquals(1, response.getHeaders().size());
        }
    }

    @Nested
    @DisplayName("#setContent / #getContent")
    class Content {

        @Test
        @DisplayName("a deserialized body keeps its type and identity")
        void contentIsKeptByReference() {
            Payload payload = new Payload();
            ClientResponse<Payload> response = new ClientResponse<>();
            response.setContent(payload);
            assertSame(payload, response.getContent());
        }

        @Test
        @DisplayName("the content type follows the response type parameter")
        void contentFollowsTheTypeParameter() {
            ClientResponse<String> asText = new ClientResponse<>();
            asText.setContent("raw text");
            assertEquals("raw text", asText.getContent());

            ClientResponse<Map<String, String>> asMap = new ClientResponse<>();
            asMap.setContent(Map.of("k", "v"));
            assertEquals(Map.of("k", "v"), asMap.getContent());
        }

        @Test
        @DisplayName("content may be set back to null, e.g. when deserialization is skipped")
        void contentMayBeNull() {
            ClientResponse<String> response = new ClientResponse<>();
            response.setContent("body");
            response.setContent(null);
            assertNull(response.getContent());
        }
    }

    @Test
    @DisplayName("a fully populated response reports every property")
    void fullyPopulated() {
        ClientResponse<String> response = new ClientResponse<>();
        response.setStatus(201);
        response.setReason("Created");
        response.setHeaders(Map.of("Location", "/api/users/1"));
        response.setContent("{\"id\":1}");

        assertEquals(201, response.getStatus());
        assertEquals("Created", response.getReason());
        assertEquals("/api/users/1", response.getHeaders().get("Location"));
        assertEquals("{\"id\":1}", response.getContent());
    }

    static class Payload {
    }
}
