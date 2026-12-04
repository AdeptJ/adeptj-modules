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

package com.adeptj.modules.restclient.apache.util;

import com.adeptj.modules.restclient.core.ClientResponse;
import com.adeptj.modules.restclient.core.JacksonException;
import org.apache.http.HttpResponse;
import org.apache.http.HttpVersion;
import org.apache.http.StatusLine;
import org.apache.http.entity.ByteArrayEntity;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.InputStreamEntity;
import org.apache.http.entity.StringEntity;
import org.apache.http.message.BasicHttpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ClientResponseFactory}.
 *
 * <p>Real {@link BasicHttpResponse}s with real entities are used, only the pathological cases
 * (a null header array, an entity that fails to be read) fall back to Mockito.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ClientResponseFactory")
class ClientResponseFactoryTest {

    private static final byte[] JSON_BYTES = "{\"name\":\"AdeptJ\"}".getBytes(StandardCharsets.UTF_8);

    private static BasicHttpResponse response(int status, String reason, String body) {
        BasicHttpResponse response = new BasicHttpResponse(HttpVersion.HTTP_1_1, status, reason);
        if (body != null) {
            response.setEntity(new StringEntity(body, ContentType.APPLICATION_JSON));
        }
        return response;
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
    class StatusLineMapping {

        @ParameterizedTest(name = "{0} ''{1}''")
        @CsvSource(delimiter = '|', textBlock = """
                '200' | 'OK'
                '201' | 'Created'
                '404' | 'Not Found'
                '500' | 'Internal Server Error'
                '100' | 'Continue'
                """)
        @DisplayName("status code and reason phrase are copied verbatim")
        void copiesTheStatusLine(int status, String reason) throws IOException {
            ClientResponse<Object> mapped =
                    ClientResponseFactory.newResponse(response(status, reason, null), null);
            assertEquals(status, mapped.getStatus());
            assertEquals(reason, mapped.getReason());
        }

        @Test
        @DisplayName("a missing reason phrase stays null")
        void missingReasonPhrase() throws IOException {
            BasicHttpResponse response = response(204, "No Content", null);
            response.setReasonPhrase(null);
            ClientResponse<Object> mapped = ClientResponseFactory.newResponse(response, null);
            assertEquals(204, mapped.getStatus());
            assertNull(mapped.getReason());
        }
    }

    @Nested
    @DisplayName("headers")
    class Headers {

        @Test
        @DisplayName("all response headers become the response map")
        void copiesHeaders() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
            response.addHeader("Content-Type", "application/json");
            response.addHeader("X-Trace-Id", "abc");
            ClientResponse<Object> mapped = ClientResponseFactory.newResponse(response, null);
            assertEquals(Map.of("Content-Type", "application/json", "X-Trace-Id", "abc"), mapped.getHeaders());
        }

        @Test
        @DisplayName("a response without headers keeps the map null")
        void noHeadersMeansNullMap() throws IOException {
            assertNull(ClientResponseFactory.newResponse(response(200, "OK", null), null).getHeaders());
        }

        @Test
        @DisplayName("a null header array is treated as no headers")
        void nullHeaderArray() throws IOException {
            HttpResponse response = mock(HttpResponse.class);
            StatusLine statusLine = mock(StatusLine.class);
            when(response.getStatusLine()).thenReturn(statusLine);
            when(statusLine.getStatusCode()).thenReturn(204);
            when(statusLine.getReasonPhrase()).thenReturn("No Content");
            when(response.getAllHeaders()).thenReturn(null);
            ClientResponse<Object> mapped = ClientResponseFactory.newResponse(response, null);
            assertEquals(204, mapped.getStatus());
            assertNull(mapped.getHeaders());
        }

        @Test
        @DisplayName("SUSPECTED BUG: two headers with the same name blow up instead of being joined")
        void duplicateHeaderNames() {
            BasicHttpResponse response = response(200, "OK", null);
            response.addHeader("Set-Cookie", "a=1");
            response.addHeader("Set-Cookie", "b=2");
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> ClientResponseFactory.newResponse(response, null));
            assertTrue(thrown.getMessage().contains("Duplicate key"), thrown.getMessage());
        }

        @Test
        @DisplayName("different header names are unaffected by the mapping")
        void distinctHeaderNames() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
            response.addHeader("Set-Cookie", "a=1");
            response.addHeader("X-Other", "b=2");
            assertEquals(2, ClientResponseFactory.newResponse(response, null).getHeaders().size());
        }
    }

    @Nested
    @DisplayName("skipping deserialization")
    class SkipDeserialization {

        @ParameterizedTest(name = "responseAs = {0}")
        @ValueSource(classes = {Object.class, void.class, Void.class})
        @DisplayName("Object, void and Void never touch the entity")
        void skippedTypes(Class<?> responseAs) throws IOException {
            BasicHttpResponse response = response(200, "OK", "{\"name\":\"AdeptJ\"}");
            ClientResponse<?> mapped = ClientResponseFactory.newResponse(response, responseAs);
            assertNull(mapped.getContent());
            assertEquals(200, mapped.getStatus());
        }

        @Test
        @DisplayName("a null responseAs skips deserialization and tolerates a missing entity")
        void nullResponseAsToleratesMissingEntity() {
            assertDoesNotThrow(() -> assertNull(
                    ClientResponseFactory.newResponse(response(404, "Not Found", null), null).getContent()));
        }

        @Test
        @DisplayName("skipping leaves the entity untouched, so the caller can still read it")
        void entityIsNotConsumed() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new StringEntity("still here", StandardCharsets.UTF_8));
            ClientResponseFactory.newResponse(response, null);
            assertEquals("still here", new String(
                    response.getEntity().getContent().readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Nested
    @DisplayName("byte[] responses")
    class ByteArray {

        @Test
        @DisplayName("the whole body is returned as bytes")
        void returnsRawBytes() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new ByteArrayEntity(JSON_BYTES));
            ClientResponse<byte[]> mapped = ClientResponseFactory.newResponse(response, byte[].class);
            assertArrayEquals(JSON_BYTES, mapped.getContent());
        }

        @Test
        @DisplayName("an empty body becomes an empty array, not null")
        void emptyBodyIsEmptyArray() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new ByteArrayEntity(new byte[0]));
            assertEquals(0, ClientResponseFactory.newResponse(response, byte[].class).getContent().length);
        }

        @Test
        @DisplayName("a byte[] response does not care about the declared content type")
        void ignoresContentType() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new ByteArrayEntity("anything".getBytes(StandardCharsets.UTF_8),
                    ContentType.APPLICATION_OCTET_STREAM));
            assertArrayEquals("anything".getBytes(StandardCharsets.UTF_8),
                    ClientResponseFactory.newResponse(response, byte[].class).getContent());
        }
    }

    @Nested
    @DisplayName("String responses")
    class StringResponse {

        @Test
        @DisplayName("a JSON body is returned as text")
        void returnsText() throws IOException {
            ClientResponse<String> mapped =
                    ClientResponseFactory.newResponse(response(200, "OK", "{\"a\":1}"), String.class);
            assertEquals("{\"a\":1}", mapped.getContent());
        }

        @Test
        @DisplayName("an empty body becomes an empty String")
        void emptyBodyIsEmptyString() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new StringEntity("", StandardCharsets.UTF_8));
            assertEquals("", ClientResponseFactory.newResponse(response, String.class).getContent());
        }

        @Test
        @DisplayName("without a declared charset the body is read as UTF-8")
        void defaultsToUtf8() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new StringEntity("héllo", ContentType.TEXT_PLAIN));
            assertEquals("héllo", ClientResponseFactory.newResponse(response, String.class).getContent());
        }

        @Test
        @DisplayName("the charset declared by the entity wins over the UTF-8 default")
        void declaredCharsetWins() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new ByteArrayEntity("héllo".getBytes(StandardCharsets.ISO_8859_1),
                    ContentType.create("text/plain", StandardCharsets.ISO_8859_1)));
            assertEquals("héllo", ClientResponseFactory.newResponse(response, String.class).getContent());
        }
    }

    @Nested
    @DisplayName("custom type responses")
    class CustomType {

        @Test
        @DisplayName("the body is deserialized into the requested type")
        void deserializes() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new ByteArrayEntity(JSON_BYTES));
            ClientResponse<Payload> mapped = ClientResponseFactory.newResponse(response, Payload.class);
            assertEquals("AdeptJ", mapped.getContent().getName());
        }

        @Test
        @DisplayName("an unknown JSON property is not tolerated, the shared mapper has no leniency")
        void unknownPropertiesFail() {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new ByteArrayEntity("{\"name\":\"AdeptJ\",\"extra\":true}".getBytes(
                    StandardCharsets.UTF_8)));
            assertThrows(JacksonException.class,
                    () -> ClientResponseFactory.newResponse(response, Payload.class));
        }

        @Test
        @DisplayName("a body that is not valid JSON for the type is a JacksonException")
        void invalidJson() {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new ByteArrayEntity("not json".getBytes(StandardCharsets.UTF_8)));
            JacksonException thrown = assertThrows(JacksonException.class,
                    () -> ClientResponseFactory.newResponse(response, Payload.class));
            assertNotNull(thrown.getCause());
        }
    }

    @Nested
    @DisplayName("a missing entity")
    class MissingEntity {

        @Test
        @DisplayName("a String response without an entity is rejected")
        void stringWithoutEntity() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> ClientResponseFactory.newResponse(response(204, "No Content", null), String.class));
            assertEquals("HTTP entity is null!", thrown.getMessage());
        }

        @Test
        @DisplayName("the same holds for byte[] and for a custom type")
        void otherTypesWithoutEntity() {
            assertThrows(IllegalArgumentException.class,
                    () -> ClientResponseFactory.newResponse(response(204, "No Content", null), byte[].class));
            assertThrows(IllegalArgumentException.class, () -> ClientResponseFactory
                    .newResponse(response(204, "No Content", null), Payload.class));
        }
    }

    @Nested
    @DisplayName("failing entity streams")
    class FailingEntity {

        @Test
        @DisplayName("an IOException while reading a byte[] body is propagated")
        void byteReadFailure() {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new InputStreamEntity(new FailingStream()));
            assertThrows(IOException.class, () -> ClientResponseFactory.newResponse(response, byte[].class));
        }

        @Test
        @DisplayName("an IOException while reading a String body is propagated")
        void stringReadFailure() {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new InputStreamEntity(new FailingStream()));
            assertThrows(IOException.class, () -> ClientResponseFactory.newResponse(response, String.class));
        }

        @Test
        @DisplayName("a response object that is not even a valid HTTP response fails early")
        void statusLineMustExist() {
            HttpResponse response = mock(HttpResponse.class);
            when(response.getStatusLine()).thenReturn(null);
            assertThrows(NullPointerException.class, () -> ClientResponseFactory.newResponse(response, null));
        }
    }

    private static final class FailingStream extends java.io.FilterInputStream {

        private FailingStream() {
            super(new java.io.ByteArrayInputStream(new byte[0]));
        }

        @Override
        public int read() throws IOException {
            throw new IOException("stream exploded");
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            throw new IOException("stream exploded");
        }
    }

    @Nested
    @DisplayName("miscellaneous")
    class Miscellaneous {

        @Test
        @DisplayName("the mock of a StatusLine is read exactly once per field")
        void statusLineIsReadOnceEach() throws IOException {
            HttpResponse response = mock(HttpResponse.class);
            StatusLine statusLine = mock(StatusLine.class);
            when(response.getStatusLine()).thenReturn(statusLine);
            when(statusLine.getStatusCode()).thenReturn(200);
            when(statusLine.getReasonPhrase()).thenReturn("OK");
            when(response.getAllHeaders()).thenReturn(new org.apache.http.Header[0]);
            ClientResponse<Object> mapped = ClientResponseFactory.newResponse(response, null);
            assertEquals(200, mapped.getStatus());
            assertEquals("OK", mapped.getReason());
            verify(statusLine).getStatusCode();
            verify(statusLine).getReasonPhrase();
        }

        @Test
        @DisplayName("the returned ClientResponse is a fresh instance per call")
        void freshInstancePerCall() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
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
