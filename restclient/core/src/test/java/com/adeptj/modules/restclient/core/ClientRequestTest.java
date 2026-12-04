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
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Modifier;
import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ClientRequest} and its {@link ClientRequest.Builder}.
 */
@DisplayName("ClientRequest")
class ClientRequestTest {

    private static final URI URI_HTTP = URI.create("http://localhost:8080/api/users");

    @Nested
    @DisplayName("#build() defaults")
    class Defaults {

        @Test
        @DisplayName("an unset optional property is null, never an empty collection")
        void optionalPropertiesAreNull() {
            ClientRequest<Void, Void> request = ClientRequest.<Void, Void>builder()
                    .uri(URI_HTTP)
                    .build();
            assertNull(request.getMethod());
            assertNull(request.getHeaders());
            assertNull(request.getQueryParams());
            assertNull(request.getFormParams());
            assertNull(request.getBody());
            assertNull(request.getResponseAs());
            assertNull(request.getResponseDeserializationType());
        }

        @Test
        @DisplayName("the default timeout is zero, meaning no explicit timeout")
        void timeoutDefaultsToZero() {
            assertEquals(0L, ClientRequest.<Void, Void>builder().uri(URI_HTTP).build().getTimeout());
        }

        @Test
        @DisplayName("the URI is the only mandatory property and it is kept as given")
        void uriIsKept() {
            assertSame(URI_HTTP, ClientRequest.<Void, Void>builder().uri(URI_HTTP).build().getURI());
        }
    }

    @Nested
    @DisplayName("#build() validation")
    class Validation {

        @Test
        @DisplayName("building without a URI fails with the Assert message")
        void uriIsRequired() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> ClientRequest.<String, String>builder().build());
            assertEquals("URI can't be null!", thrown.getMessage());
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(delimiter = '|', textBlock = """
                'ftp://localhost/api'  | 'invalid URI scheme ftp'
                'file:///tmp/x'        | 'invalid URI scheme file'
                '/api/users'           | 'URI with undefined scheme'
                'http:///api'          | 'unsupported URI http:///api'
                """)
        @DisplayName("the URI is validated by ClientRequestUtil while building")
        void uriMustBeHttp(String uri, String expectedMessage) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> ClientRequest.<String, String>builder().uri(URI.create(uri)).build());
            assertEquals(expectedMessage, thrown.getMessage());
        }

        @ParameterizedTest
        @ValueSource(strings = {"http://localhost", "https://api.adeptj.com/users"})
        @DisplayName("http and https are accepted")
        void acceptsHttpUris(String uri) {
            assertEquals(URI.create(uri), ClientRequest.<Void, Void>builder().uri(URI.create(uri)).build().getURI());
        }

        @Test
        @DisplayName("every other builder method is lazy, only build() validates")
        void validationHappensAtBuildTime() {
            ClientRequest.Builder<String, String> builder = ClientRequest.<String, String>builder()
                    .method(HttpMethod.GET)
                    .header("k", "v")
                    .timeout(5L)
                    .body("payload");
            assertThrows(IllegalArgumentException.class, builder::build);
        }
    }

    @Nested
    @DisplayName("#build() populated request")
    class Populated {

        @Test
        @DisplayName("every builder method reaches the request")
        void everythingIsCopiedOver() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .timeout(1500L)
                    .header("h1", "v1")
                    .headers(Map.of("h2", "v2"))
                    .queryParam("q1", "1")
                    .queryParams(Map.of("q2", "2"))
                    .formParam("f1", "1")
                    .formParams(Map.of("f2", "2"))
                    .body("payload")
                    .build();

            assertEquals(URI_HTTP, request.getURI());
            assertEquals(HttpMethod.POST, request.getMethod());
            assertEquals(1500L, request.getTimeout());
            assertEquals("payload", request.getBody());
            assertEquals(String.class, request.getResponseAs());
            assertEquals(Map.of("h1", "v1", "h2", "v2"), request.getHeaders());
            assertEquals(Map.of("q1", "1", "q2", "2"), request.getQueryParams());
            assertEquals(Map.of("f1", "1", "f2", "2"), request.getFormParams());
        }

        @ParameterizedTest(name = "responseAs({0})")
        @CsvSource(delimiter = '|', textBlock = """
                'java.lang.String'
                'java.util.Map'
                'java.lang.Void'
                'java.lang.Object'
                """)
        @DisplayName("the builder type argument becomes responseAs")
        @SuppressWarnings("unchecked")
        void responseAsComesFromTheBuilder(String className) throws Exception {
            Class<Object> type = (Class<Object>) Class.forName(className);
            ClientRequest<String, Object> request = ClientRequest.<String, Object>builder(type)
                    .uri(URI_HTTP)
                    .build();
            assertSame(type, request.getResponseAs());
        }

        @Test
        @DisplayName("the no-arg builder means no response deserialization")
        void noArgBuilderHasNoResponseAs() {
            assertNull(ClientRequest.builder().uri(URI_HTTP).build().getResponseAs());
        }

        @Test
        @DisplayName("responseDeserializationType is never populated by the builder")
        void responseDeserializationTypeIsUntouched() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP)
                    .build();
            assertNull(request.getResponseDeserializationType());
        }

        @ParameterizedTest
        @EnumSource(HttpMethod.class)
        @DisplayName("any HttpMethod can be requested")
        void everyMethodIsAccepted(HttpMethod method) {
            assertSame(method, ClientRequest.<Void, Void>builder().uri(URI_HTTP).method(method).build().getMethod());
        }

        @ParameterizedTest(name = "timeout {0}")
        @CsvSource({"0", "1", "30000", "9223372036854775807", "-1"})
        @DisplayName("the timeout is stored verbatim, it is not validated")
        void timeoutIsStoredVerbatim(long timeout) {
            assertEquals(timeout, ClientRequest.<Void, Void>builder().uri(URI_HTTP).timeout(timeout).build().getTimeout());
        }
    }

    @Nested
    @DisplayName("#builder - collection handling")
    class Collections {

        @Test
        @DisplayName("the map properties are created lazily and only on first use")
        void mapsAreLazy() {
            ClientRequest.Builder<String, String> builder = ClientRequest.<String, String>builder().uri(URI_HTTP);
            ClientRequest<String, String> untouched = builder.build();
            assertNull(untouched.getHeaders());

            ClientRequest<String, String> withHeader = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP).header("only", "one").build();
            assertEquals(Map.of("only", "one"), withHeader.getHeaders());
        }

        @Test
        @DisplayName("a repeated key overwrites the earlier value")
        void repeatedKeyOverwrites() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .header("k", "first")
                    .header("k", "second")
                    .build();
            assertEquals(Map.of("k", "second"), request.getHeaders());
        }

        @Test
        @DisplayName("the map overloads merge into the accumulated entries")
        void mapOverloadsMerge() {
            Map<String, String> more = new LinkedHashMap<>();
            more.put("b", "2");
            more.put("c", "3");
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .headers(Map.of("a", "1", "b", "ignored"))
                    .headers(more)
                    .build();
            assertEquals(Map.of("a", "1", "b", "2", "c", "3"), request.getHeaders());
        }

        @Test
        @DisplayName("getters return the live internal map, not a defensive copy")
        void gettersExposeTheInternalMaps() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .header("k", "v")
                    .queryParam("q", "1")
                    .formParam("f", "2")
                    .build();

            assertSame(request.getHeaders(), request.getHeaders());
            assertSame(request.getQueryParams(), request.getQueryParams());
            assertSame(request.getFormParams(), request.getFormParams());

            request.getHeaders().put("late", "mutation");
            assertEquals("mutation", request.getHeaders().get("late"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: two build() calls from one builder share the very same maps")
        void buildDoesNotCopyTheMaps() {
            ClientRequest.Builder<String, String> builder = ClientRequest.<String, String>builder().uri(URI_HTTP);
            builder.header("shared", "value");
            ClientRequest<String, String> first = builder.build();
            builder.header("added-later", "yes");
            ClientRequest<String, String> second = builder.build();

            assertSame(first.getHeaders(), second.getHeaders());
            // the first request silently sees the header added after it was built
            assertEquals("yes", first.getHeaders().get("added-later"));
        }

        @Test
        @DisplayName("null keys and values are accepted by the map builders")
        void nullKeysAndValuesAreAccepted() {
            Map<String, String> withNulls = new LinkedHashMap<>();
            withNulls.put(null, null);
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .header(null, null)
                    .headers(withNulls)
                    .build();
            assertEquals(1, request.getHeaders().size());
            assertNull(request.getHeaders().get(null));
        }
    }

    @Nested
    @DisplayName("#builder - uriVariables")
    class UriVariables {

        @Test
        @DisplayName("SUSPECTED BUG: uriVariables are collected but never applied to the URI")
        void uriVariablesAreIgnored() {
            URI template = URI.create("http://localhost:8080/api/customers/:id");
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(template)
                    .uriVariables("id", 42)
                    .uriVariables(Map.of("other", "x"))
                    .build();
            assertEquals("http://localhost:8080/api/customers/:id", request.getURI().toString());
        }

        @Test
        @DisplayName("an empty uriVariables map changes nothing either")
        void emptyUriVariablesAreNoop() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .uriVariables(Map.of())
                    .build();
            assertEquals(URI_HTTP, request.getURI());
        }

        @Test
        @DisplayName("uriVariables are not exposed on the built request at all")
        void uriVariablesAreNotExposed() {
            ClientRequest.<String, String>builder().uri(URI_HTTP).uriVariables("id", 1).build();
            // the collected variables are simply dropped, there is no getter for them
            assertTrue(Arrays.stream(ClientRequest.class.getDeclaredMethods())
                            .noneMatch(method -> method.getName().toLowerCase().contains("urivariable")),
                    () -> Arrays.toString(ClientRequest.class.getDeclaredMethods()));
        }
    }

    @Nested
    @DisplayName("#setMethod / #setResponseAs")
    class Setters {

        @Test
        @DisplayName("the method can be overridden after the request was built")
        void methodIsMutable() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            request.setMethod(HttpMethod.HEAD);
            assertSame(HttpMethod.HEAD, request.getMethod());
        }

        @ParameterizedTest(name = "responseAs -> {0}")
        @CsvSource(delimiter = '|', textBlock = """
                'java.lang.String'
                'java.util.Map'
                'java.lang.Void'
                """)
        @SuppressWarnings("unchecked")
        void responseAsIsMutable(String className) throws Exception {
            Class<Object> type = (Class<Object>) Class.forName(className);
            ClientRequest<String, Object> request = ClientRequest.<String, Object>builder().uri(URI_HTTP).build();
            request.setResponseAs(type);
            assertSame(type, request.getResponseAs());
        }

        @Test
        @DisplayName("responseAs may be set back to null, meaning no deserialization")
        void responseAsMayBeNull() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder(String.class)
                    .uri(URI_HTTP)
                    .build();
            request.setResponseAs(null);
            assertNull(request.getResponseAs());
        }

        @Test
        @DisplayName("the method may be set to null again")
        void methodMayBeNull() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.PUT)
                    .build();
            request.setMethod(null);
            assertNull(request.getMethod());
        }
    }

    @Nested
    @DisplayName("#body")
    class Body {

        @Test
        @DisplayName("the body keeps its identity and type")
        void bodyIsTheSameInstance() {
            List<String> payload = List.of("a", "b");
            ClientRequest<List<String>, String> request = ClientRequest.<List<String>, String>builder()
                    .uri(URI_HTTP)
                    .body(payload)
                    .build();
            assertSame(payload, request.getBody());
        }

        @Test
        @DisplayName("a null body is allowed")
        void nullBodyIsAllowed() {
            assertNull(ClientRequest.<String, String>builder().uri(URI_HTTP).body(null).build().getBody());
        }

        @Test
        @DisplayName("the body type is independent of the response type")
        void bodyAndResponseTypesAreIndependent() {
            ClientRequest<Map<String, Object>, String> request = ClientRequest.<Map<String, Object>, String>builder(String.class)
                    .uri(URI_HTTP)
                    .body(Map.of("k", 1))
                    .build();
            assertEquals(Map.of("k", 1), request.getBody());
            assertEquals(String.class, request.getResponseAs());
        }
    }

    @Test
    @DisplayName("the Builder has a public constructor taking the response type")
    void builderIsPubliclyConstructible() {
        ClientRequest.Builder<String, String> builder = new ClientRequest.Builder<>(String.class);
        ClientRequest<String, String> request = builder.uri(URI_HTTP).build();
        assertEquals(String.class, request.getResponseAs());
        assertTrue(Modifier.isPublic(ClientRequest.Builder.class.getModifiers()));
    }
}
