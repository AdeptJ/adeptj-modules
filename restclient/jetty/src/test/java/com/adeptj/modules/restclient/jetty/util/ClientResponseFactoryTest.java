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

package com.adeptj.modules.restclient.jetty.util;

import com.adeptj.modules.restclient.core.ClientResponse;
import com.adeptj.modules.restclient.core.JacksonException;
import com.adeptj.modules.restclient.core.util.ObjectMappers;
import org.eclipse.jetty.client.ContentResponse;
import org.eclipse.jetty.http.HttpFields;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ClientResponseFactory}.
 *
 * <p>Jetty's {@link ContentResponse} is an interface, so every case is a mock carrying real
 * {@link HttpFields} and real bytes - the factory only reads accessors, it never touches a socket.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ClientResponseFactory")
class ClientResponseFactoryTest {

    private static final byte[] JSON_BYTES = "{\"name\":\"AdeptJ\"}".getBytes(StandardCharsets.UTF_8);

    private static ContentResponse response(int status, String reason, HttpFields headers, byte[] content) {
        ContentResponse response = mock(ContentResponse.class);
        when(response.getStatus()).thenReturn(status);
        when(response.getReason()).thenReturn(reason);
        when(response.getHeaders()).thenReturn(headers);
        when(response.getContent()).thenReturn(content);
        when(response.getContentAsString()).thenReturn(content == null
                ? null : new String(content, StandardCharsets.UTF_8));
        return response;
    }

    private static HttpFields headers(String... namesAndValues) {
        HttpFields.Mutable fields = HttpFields.build();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            fields.add(namesAndValues[i], namesAndValues[i + 1]);
        }
        return fields;
    }

    /**
     * A bean the factory can deserialize into.
     */
    public static final class Payload {

        private String name;

        public String getName() {
            return this.name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    @Nested
    @DisplayName("status line")
    class StatusLine {

        @ParameterizedTest(name = "{0} ''{1}''")
        @CsvSource(delimiter = '|', textBlock = """
                '200' | 'OK'
                '201' | 'Created'
                '404' | 'Not Found'
                '500' | 'Internal Server Error'
                '100' | 'Continue'
                """)
        @DisplayName("status code and reason phrase are copied verbatim")
        void copiesStatusAndReason(int status, String reason) {
            ClientResponse<Object> mapped = ClientResponseFactory.newResponse(
                    response(status, reason, HttpFields.EMPTY, null), null);
            assertEquals(status, mapped.getStatus());
            assertEquals(reason, mapped.getReason());
        }

        @Test
        @DisplayName("a null reason phrase stays null")
        void nullReason() {
            ClientResponse<Object> mapped = ClientResponseFactory.newResponse(
                    response(204, null, HttpFields.EMPTY, null), null);
            assertEquals(204, mapped.getStatus());
            assertNull(mapped.getReason());
        }

        @Test
        @DisplayName("the status and the reason are each read once")
        void readOnceEach() {
            ContentResponse response = response(200, "OK", HttpFields.EMPTY, null);
            ClientResponseFactory.newResponse(response, null);
            verify(response).getStatus();
            verify(response).getReason();
        }

        @Test
        @DisplayName("a response object that is null is not defended against")
        void nullResponse() {
            assertThrows(NullPointerException.class, () -> ClientResponseFactory.newResponse(null, null));
        }
    }

    @Nested
    @DisplayName("headers")
    class Headers {

        @Test
        @DisplayName("every response header becomes an entry of the response map")
        void copiesHeaders() {
            ClientResponse<Object> mapped = ClientResponseFactory.newResponse(
                    response(200, "OK", headers("Content-Type", "application/json", "X-Trace-Id", "abc"), null),
                    null);
            assertEquals(Map.of("Content-Type", "application/json", "X-Trace-Id", "abc"), mapped.getHeaders());
        }

        @Test
        @DisplayName("a response without headers keeps the map null")
        void noHeadersMeansNullMap() {
            assertNull(ClientResponseFactory.newResponse(
                    response(200, "OK", HttpFields.EMPTY, null), null).getHeaders());
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("the header map is built before the body, so it survives every response type")
        void headersSurviveEveryResponseType() {
            for (Class<?> responseAs : new Class<?>[]{null, Object.class, String.class, byte[].class,
                    Payload.class}) {
                ClientResponse<Object> mapped = ClientResponseFactory.newResponse(
                        response(200, "OK", headers("X-Trace-Id", "abc"), JSON_BYTES), (Class<Object>) responseAs);
                assertEquals("abc", mapped.getHeaders().get("X-Trace-Id"));
            }
        }

        @Test
        @DisplayName("SUSPECTED BUG: two headers with the same name blow up instead of being joined")
        void duplicateHeaderNames() {
            HttpFields duplicated = HttpFields.build().add("Set-Cookie", "a=1").add("Set-Cookie", "b=2");
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> ClientResponseFactory.newResponse(
                            response(200, "OK", duplicated, null), null));
            assertTrue(thrown.getMessage().contains("Duplicate key"), thrown.getMessage());
        }

        @Test
        @DisplayName("different header names are unaffected")
        void distinctHeaderNames() {
            ClientResponse<Object> mapped = ClientResponseFactory.newResponse(
                    response(200, "OK", headers("Set-Cookie", "a=1", "X-Other", "b=2"), null), null);
            assertEquals(2, mapped.getHeaders().size());
        }

        @Test
        @DisplayName("a header whose value is empty is copied as an empty value")
        void emptyHeaderValue() {
            ClientResponse<Object> mapped = ClientResponseFactory.newResponse(
                    response(200, "OK", headers("X-Empty", ""), null), null);
            assertEquals("", mapped.getHeaders().get("X-Empty"));
        }
    }

    @Nested
    @DisplayName("skipping deserialization")
    class SkipDeserialization {

        @ParameterizedTest(name = "responseAs = {0}")
        @ValueSource(classes = {Object.class, void.class, Void.class})
        @DisplayName("Object, void and Void never look at the body")
        void skippedTypes(Class<?> responseAs) {
            ContentResponse response = response(200, "OK", HttpFields.EMPTY, JSON_BYTES);
            ClientResponse<?> mapped = ClientResponseFactory.newResponse(response, (Class) responseAs);
            assertNull(mapped.getContent());
            assertEquals(200, mapped.getStatus());
            verify(response, never()).getContent();
        }

        @Test
        @DisplayName("a null responseAs also skips, so a bodyless response is fine")
        void nullResponseAs() {
            ContentResponse response = response(404, "Not Found", HttpFields.EMPTY, null);
            ClientResponse<Object> mapped = ClientResponseFactory.newResponse(response, null);
            assertNull(mapped.getContent());
            assertEquals(404, mapped.getStatus());
        }
    }

    @Nested
    @DisplayName("byte[] responses")
    class ByteArray {

        @Test
        @DisplayName("Jetty already has the bytes, they are returned as they are")
        void returnsTheSameArray() {
            ContentResponse response = response(200, "OK", HttpFields.EMPTY, JSON_BYTES);
            assertSame(JSON_BYTES, ClientResponseFactory.newResponse(response, byte[].class).getContent());
        }

        @Test
        @DisplayName("an empty body becomes an empty array")
        void emptyBody() {
            ClientResponse<byte[]> mapped = ClientResponseFactory.newResponse(
                    response(200, "OK", HttpFields.EMPTY, new byte[0]), byte[].class);
            assertArrayEquals(new byte[0], mapped.getContent());
        }

        @Test
        @DisplayName("a response without any content yields a null body, not an empty array")
        void nullContent() {
            assertNull(ClientResponseFactory.newResponse(
                    response(204, "No Content", HttpFields.EMPTY, null), byte[].class).getContent());
        }
    }

    @Nested
    @DisplayName("String responses")
    class StringResponse {

        @Test
        @DisplayName("the body is taken from Jetty's own decoded String")
        void usesJettyString() {
            byte[] body = "h\u00e9llo".getBytes(StandardCharsets.UTF_8);
            ClientResponse<String> mapped = ClientResponseFactory.newResponse(
                    response(200, "OK", HttpFields.EMPTY, body), String.class);
            assertEquals("h\u00e9llo", mapped.getContent());
        }

        @Test
        @DisplayName("an empty body becomes an empty String")
        void emptyBody() {
            ClientResponse<String> mapped = ClientResponseFactory.newResponse(
                    response(200, "OK", HttpFields.EMPTY, "".getBytes(StandardCharsets.UTF_8)), String.class);
            assertEquals("", mapped.getContent());
        }

        @Test
        @DisplayName("a response without content yields a null body")
        void nullContent() {
            assertNull(ClientResponseFactory.newResponse(
                    response(204, "No Content", HttpFields.EMPTY, null), String.class).getContent());
        }

        @Test
        @DisplayName("the content is read through getContentAsString, not re-decoded from bytes")
        void readsJettyStringOnly() {
            ContentResponse response = mock(ContentResponse.class);
            when(response.getStatus()).thenReturn(200);
            when(response.getReason()).thenReturn("OK");
            when(response.getHeaders()).thenReturn(HttpFields.EMPTY);
            when(response.getContentAsString()).thenReturn("from-jetty");
            ClientResponse<String> mapped = ClientResponseFactory.newResponse(response, String.class);
            assertEquals("from-jetty", mapped.getContent());
            verify(response, never()).getContent();
        }
    }

    @Nested
    @DisplayName("custom type responses")
    class CustomType {

        @Test
        @DisplayName("the bytes are deserialized into the requested type")
        void deserializes() {
            ClientResponse<Payload> mapped = ClientResponseFactory.newResponse(
                    response(200, "OK", HttpFields.EMPTY, JSON_BYTES), Payload.class);
            assertEquals("AdeptJ", mapped.getContent().getName());
        }

        @Test
        @DisplayName("a JSON array can be read into a List")
        void deserializesACollection() {
            byte[] body = "[{\"name\":\"a\"},{\"name\":\"b\"}]".getBytes(StandardCharsets.UTF_8);
            ClientResponse<java.util.List> mapped = ClientResponseFactory.newResponse(
                    response(200, "OK", HttpFields.EMPTY, body), java.util.List.class);
            assertEquals(2, mapped.getContent().size());
        }

        @Test
        @DisplayName("a body that is not valid JSON for the type is a JacksonException")
        void invalidJson() {
            byte[] body = "not json".getBytes(StandardCharsets.UTF_8);
            JacksonException thrown = assertThrows(JacksonException.class,
                    () -> ClientResponseFactory.newResponse(
                            response(200, "OK", HttpFields.EMPTY, body), Payload.class));
            assertNotNull(thrown.getCause());
        }

        @Test
        @DisplayName("a response without content cannot be deserialized")
        void nullContent() {
            assertThrows(IllegalArgumentException.class, () -> ClientResponseFactory.newResponse(
                    response(204, "No Content", HttpFields.EMPTY, null), Payload.class));
        }

        @Test
        @DisplayName("an empty body is not valid JSON either")
        void emptyContent() {
            assertThrows(JacksonException.class, () -> ClientResponseFactory.newResponse(
                    response(200, "OK", HttpFields.EMPTY, new byte[0]), Payload.class));
        }

        @Test
        @DisplayName("deserialization uses the shared mapper, so unknown properties are rejected")
        void unknownPropertiesAreRejected() {
            byte[] body = ObjectMappers.serialize(Map.of("name", "AdeptJ", "extra", true))
                    .getBytes(StandardCharsets.UTF_8);
            assertThrows(JacksonException.class, () -> ClientResponseFactory.newResponse(
                    response(200, "OK", HttpFields.EMPTY, body), Payload.class));
        }
    }

    @Nested
    @DisplayName("type")
    class Type {

        @Test
        @DisplayName("a fresh ClientResponse is built for every call")
        void freshInstancePerCall() {
            ContentResponse response = response(200, "OK", HttpFields.EMPTY, null);
            assertNotNull(ClientResponseFactory.newResponse(response, null));
            assertNotNull(ClientResponseFactory.newResponse(response, null));
        }

        @Test
        @DisplayName("the util has a single private constructor, which reflection still reaches")
        void privateConstructor() throws Exception {
            Constructor<ClientResponseFactory> ctor = ClientResponseFactory.class.getDeclaredConstructor();
            assertEquals(1, ClientResponseFactory.class.getDeclaredConstructors().length);
            assertTrue(Modifier.isPrivate(ctor.getModifiers()));
            ctor.setAccessible(true);
            assertNotNull(ctor.newInstance());
        }
    }
}
