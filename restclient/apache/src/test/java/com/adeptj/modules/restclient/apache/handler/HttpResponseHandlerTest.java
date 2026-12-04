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

package com.adeptj.modules.restclient.apache.handler;

import com.adeptj.modules.restclient.core.ClientResponse;
import org.apache.http.HttpResponse;
import org.apache.http.client.ResponseHandler;
import org.apache.http.entity.InputStreamEntity;
import org.apache.http.HttpVersion;
import org.apache.http.entity.ByteArrayEntity;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.message.BasicHttpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link HttpResponseHandler}.
 *
 * <p>The handler is the bridge between the Apache response and {@code ClientResponse}; it is exercised
 * with real {@link BasicHttpResponse}s carrying real entities.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("HttpResponseHandler")
class HttpResponseHandlerTest {

    private static BasicHttpResponse response(int status, String reason, String body) {
        BasicHttpResponse response = new BasicHttpResponse(HttpVersion.HTTP_1_1, status, reason);
        if (body != null) {
            response.setEntity(new StringEntity(body, ContentType.APPLICATION_JSON));
        }
        return response;
    }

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
    @DisplayName("#HttpResponseHandler(Class)")
    class Construction {

        @ParameterizedTest
        @ValueSource(classes = {String.class, byte[].class, Object.class, void.class, Void.class, Payload.class})
        @DisplayName("any response type, null included, can be handed to the handler")
        void acceptsAnyType(Class<?> type) {
            assertDoesNotThrow(() -> new HttpResponseHandler<>(type));
        }

        @Test
        @DisplayName("a null response type is accepted")
        void acceptsNullType() {
            assertDoesNotThrow(() -> new HttpResponseHandler<>(null));
        }

        @Test
        @DisplayName("it is an Apache ResponseHandler")
        void implementsResponseHandler() {
            assertInstanceOf(ResponseHandler.class,
                    new HttpResponseHandler<>(String.class));
        }
    }

    @Nested
    @DisplayName("#handleResponse(HttpResponse)")
    class HandleResponse {

        @Test
        @DisplayName("a String response type yields the body as text")
        void stringResponse() throws IOException {
            HttpResponseHandler<String> handler = new HttpResponseHandler<>(String.class);
            ClientResponse<String> mapped = handler.handleResponse(response(200, "OK", "{\"a\":1}"));
            assertEquals("{\"a\":1}", mapped.getContent());
            assertEquals(200, mapped.getStatus());
            assertEquals("OK", mapped.getReason());
        }

        @Test
        @DisplayName("a byte[] response type yields the raw body")
        void byteResponse() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new ByteArrayEntity("raw".getBytes(StandardCharsets.UTF_8)));
            assertArrayEquals("raw".getBytes(StandardCharsets.UTF_8),
                    new HttpResponseHandler<>(byte[].class).handleResponse(response).getContent());
        }

        @Test
        @DisplayName("a custom response type is deserialized")
        void customResponse() throws IOException {
            ClientResponse<Payload> mapped = new HttpResponseHandler<>(Payload.class)
                    .handleResponse(response(200, "OK", "{\"name\":\"AdeptJ\"}"));
            assertEquals("AdeptJ", mapped.getContent().getName());
        }

        @ParameterizedTest
        @ValueSource(classes = {Object.class, void.class, Void.class})
        @DisplayName("the deserialization-free types keep the content null")
        void skippedTypes(Class<?> responseAs) throws IOException {
            ClientResponse<?> mapped = new HttpResponseHandler<>(responseAs)
                    .handleResponse(response(200, "OK", "{\"name\":\"AdeptJ\"}"));
            assertNull(mapped.getContent());
        }

        @Test
        @DisplayName("response headers are copied into the ClientResponse")
        void headersAreCopied() throws IOException {
            BasicHttpResponse response = response(200, "OK", null);
            response.addHeader("X-Trace-Id", "abc");
            ClientResponse<?> mapped = new HttpResponseHandler<>(null).handleResponse(response);
            assertEquals(Map.of("X-Trace-Id", "abc"), mapped.getHeaders());
        }

        @Test
        @DisplayName("an error response without an entity is rejected by the factory, not mapped")
        void errorStatus() {
            BasicHttpResponse response = response(500, "Server Error", null);
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new HttpResponseHandler<>(String.class).handleResponse(response));
            assertEquals("HTTP entity is null!", thrown.getMessage());
        }

        @Test
        @DisplayName("an IOException raised by the entity is handed to the caller, not wrapped")
        void ioFailurePropagates() {
            BasicHttpResponse response = response(200, "OK", null);
            response.setEntity(new InputStreamEntity(new FailingStream()));
            assertThrows(IOException.class,
                    () -> new HttpResponseHandler<>(String.class).handleResponse(response));
        }

        @Test
        @DisplayName("each call produces its own ClientResponse")
        void isStateless() throws IOException {
            HttpResponseHandler<String> handler = new HttpResponseHandler<>(String.class);
            ClientResponse<String> first = handler.handleResponse(response(200, "OK", "one"));
            ClientResponse<String> second = handler.handleResponse(response(201, "Created", "two"));
            assertEquals("one", first.getContent());
            assertEquals("two", second.getContent());
            assertEquals(201, second.getStatus());
        }

        @Test
        @DisplayName("a response the factory cannot read at all fails with NullPointerException")
        void nullStatusLine() {
            HttpResponse response = mock(HttpResponse.class);
            when(response.getStatusLine()).thenReturn(null);
            assertThrows(NullPointerException.class,
                    () -> new HttpResponseHandler<>(String.class).handleResponse(response));
        }

        @Test
        @DisplayName("the handler can be reused across calls, it holds no per-call state")
        void isReusableForOtherTypes() throws IOException {
            HttpResponseHandler<Payload> handler = new HttpResponseHandler<>(Payload.class);
            assertNotNull(handler.handleResponse(response(200, "OK", "{\"name\":\"x\"}")));
            assertNotNull(handler.handleResponse(response(200, "OK", "{\"name\":\"y\"}")));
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
}
