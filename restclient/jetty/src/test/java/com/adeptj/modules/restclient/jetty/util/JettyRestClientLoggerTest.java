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

import com.adeptj.modules.restclient.core.ClientRequest;
import com.adeptj.modules.restclient.core.HttpMethod;
import org.eclipse.jetty.client.ContentResponse;
import org.eclipse.jetty.client.Request;
import org.eclipse.jetty.http.HttpFields;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link JettyRestClientLogger}.
 *
 * <p>The logger only hands formatted messages to SLF4J, and the binding on the test classpath is
 * slf4j-simple, which resolves the target stream for every message. Both standard streams are therefore
 * redirected around each call and the rendered message is inspected - no network, no files.</p>
 */
@DisplayName("JettyRestClientLogger")
class JettyRestClientLoggerTest {

    private static final URI URI_HTTP = URI.create("http://localhost:8080/api/users");

    private static final String AUTHORIZATION = "Authorization";

    private static final String MASK = "XXXXXXXXXX";

    private static final String REQ_DELIMITER = "<<==================== Request Processing Start";

    private static final String RESP_DELIMITER = "<<==================== Response";

    private static final String REQ_DONE = "<<==================== Request Processing Complete";

    private final PrintStream originalOut = System.out;

    private final PrintStream originalErr = System.err;

    private final Request jettyRequest = mock(Request.class);

    JettyRestClientLoggerTest() {
        when(this.jettyRequest.getHeaders()).thenReturn(HttpFields.EMPTY);
    }

    @AfterEach
    void restoreStreams() {
        System.setOut(this.originalOut);
        System.setErr(this.originalErr);
    }

    private Request requestWithHeaders(HttpFields fields) {
        Request request = mock(Request.class);
        when(request.getHeaders()).thenReturn(fields);
        return request;
    }

    private static HttpFields headers(String... namesAndValues) {
        HttpFields.Mutable fields = HttpFields.build();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            fields.add(namesAndValues[i], namesAndValues[i + 1]);
        }
        return fields;
    }

    /**
     * Runs the given action with both standard streams redirected into one buffer and returns what was
     * written, which is how the messages handed to SLF4J are observed.
     */
    private String capture(Runnable action) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        PrintStream captured = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        System.setOut(captured);
        System.setErr(captured);
        try {
            action.run();
        } finally {
            System.setOut(this.originalOut);
            System.setErr(this.originalErr);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    private ClientRequest<Object, String> requestWithBody(Object body) {
        return ClientRequest.builder(String.class)
                .uri(URI_HTTP)
                .method(HttpMethod.POST)
                .body(body)
                .build();
    }

    private static ContentResponse response(int status, HttpFields headers, byte[] content) {
        ContentResponse response = mock(ContentResponse.class);
        when(response.getStatus()).thenReturn(status);
        when(response.getHeaders()).thenReturn(headers);
        when(response.getContent()).thenReturn(content);
        return response;
    }

    @Nested
    @DisplayName("#logRequest(String, ClientRequest, Request)")
    class LogRequest {

        @Test
        @DisplayName("method, URI and request id are all rendered")
        void rendersMethodUriAndId() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            String out = capture(() -> JettyRestClientLogger.logRequest("req-42", request,
                    JettyRestClientLoggerTest.this.jettyRequest));
            assertTrue(out.contains(REQ_DELIMITER), out);
            assertTrue(out.contains("Request ID: req-42"), out);
            assertTrue(out.contains("Request Method: GET"), out);
            assertTrue(out.contains("Request URI: " + URI_HTTP), out);
        }

        @Test
        @DisplayName("the request headers Jetty holds are serialized")
        void rendersHeaders() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            String out = capture(() -> JettyRestClientLogger.logRequest("r", request,
                    requestWithHeaders(headers("Accept", "application/json", "X-Tenant", "acme"))));
            assertTrue(out.contains("\"Accept\""), out);
            assertTrue(out.contains("application/json"), out);
            assertTrue(out.contains("acme"), out);
        }

        @ParameterizedTest(name = "header ''{0}''")
        @CsvSource(delimiter = '|', textBlock = """
                'Authorization' | 'masked'
                'X-Tenant'      | 'plain'
                """)
        @DisplayName("only the Authorization value is masked")
        void masksAuthorizationOnly(String name, String expectation) {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            String out = capture(() -> JettyRestClientLogger.logRequest("r", request,
                    requestWithHeaders(headers(name, "Bearer super-secret-token"))));
            if ("masked".equals(expectation)) {
                assertTrue(out.contains(MASK), out);
                assertFalse(out.contains("super-secret-token"), out);
            } else {
                assertTrue(out.contains("super-secret-token"), out);
                assertFalse(out.contains(MASK), out);
            }
        }

        @ParameterizedTest(name = "''{0}'' is not masked")
        @ValueSource(strings = {"AUTHORIZATION", "authorization", "Proxy-Authorization"})
        @DisplayName("SUSPECTED BUG: masking is exact-name only, so other spellings leak")
        void maskingIsCaseSensitive(String name) {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            String out = capture(() -> JettyRestClientLogger.logRequest("r", request,
                    requestWithHeaders(headers(name, "Bearer super-secret-token"))));
            assertFalse(out.contains(MASK), name + " must not be masked: " + out);
            assertTrue(out.contains("super-secret-token"), out);
        }

        @Test
        @DisplayName("a Jetty request without headers is rendered as an empty JSON object")
        void noHeaders() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            String out = capture(() -> JettyRestClientLogger.logRequest("r", request,
                    requestWithHeaders(HttpFields.EMPTY)));
            // Jackson's pretty printer renders an empty map with a space between the braces.
            assertTrue(out.contains("Request Headers: { }"), out);
        }

        @Test
        @DisplayName("a request without a body is rendered as NO BODY")
        void noBody() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            String out = capture(() -> JettyRestClientLogger.logRequest("r", request,
                    JettyRestClientLoggerTest.this.jettyRequest));
            assertTrue(out.contains("Request Body: <<NO BODY>>"), out);
        }

        @Test
        @DisplayName("a String body is rendered verbatim")
        void stringBody() {
            ClientRequest<Object, String> request = requestWithBody("{\"a\":1}");
            String out = capture(() -> JettyRestClientLogger.logRequest("r", request,
                    JettyRestClientLoggerTest.this.jettyRequest));
            assertTrue(out.contains("Request Body: {\"a\":1}"), out);
        }

        @ParameterizedTest(name = "body ''{0}''")
        @CsvSource(delimiter = '|', textBlock = """
                ''   | 'empty'
                ' '  | 'blank'
                """)
        @DisplayName("an empty or blank body is rendered as NO BODY")
        void blankBody(String body, String label) {
            ClientRequest<Object, String> request = requestWithBody(body);
            String out = capture(() -> JettyRestClientLogger.logRequest("r", request,
                    JettyRestClientLoggerTest.this.jettyRequest));
            assertTrue(out.contains("Request Body: <<NO BODY>>"), out);
        }

        @Test
        @DisplayName("an Object body is rendered as the JSON the shared mapper produces")
        void objectBody() {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("name", "AdeptJ");
            ClientRequest<Object, String> request = ClientRequest.builder(String.class)
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body(body)
                    .build();
            String out = capture(() -> JettyRestClientLogger.logRequest("r", request,
                    JettyRestClientLoggerTest.this.jettyRequest));
            String rendered = out.substring(out.indexOf("Request Body: ") + "Request Body: ".length());
            assertTrue(rendered.startsWith("{"), out);
            assertTrue(rendered.contains("\"name\""), out);
            assertTrue(rendered.contains("AdeptJ"), out);
        }

        @Test
        @DisplayName("a null request id is rendered as the literal null")
        void nullRequestId() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            String out = capture(() -> JettyRestClientLogger.logRequest(null, request,
                    JettyRestClientLoggerTest.this.jettyRequest));
            assertTrue(out.contains("Request ID: null"), out);
        }
    }

    @Nested
    @DisplayName("#logResponse(String, ContentResponse, long)")
    class LogResponse {

        @ParameterizedTest(name = "{0} ns -> {1} ms")
        @CsvSource(delimiter = '|', textBlock = """
                '0'          | '0'
                '999999'     | '0'
                '1000000'    | '1'
                '5000000'    | '5'
                '1500000000' | '1500'
                """)
        @DisplayName("the execution time is reported in whole milliseconds")
        void executionTimeIsInMilliseconds(long nanos, long expectedMillis) {
            String out = capture(() -> JettyRestClientLogger.logResponse("r",
                    response(200, HttpFields.EMPTY, new byte[0]), nanos));
            assertTrue(out.contains("Total Time: " + expectedMillis + " ms"), out);
        }

        @Test
        @DisplayName("status, request id and both delimiters are rendered")
        void rendersStatusAndId() {
            String out = capture(() -> JettyRestClientLogger.logResponse("id-1",
                    response(404, HttpFields.EMPTY, new byte[0]), 1_000_000L));
            assertTrue(out.contains(RESP_DELIMITER), out);
            assertTrue(out.contains("Request ID: id-1"), out);
            assertTrue(out.contains("Response Status: 404"), out);
            assertTrue(out.contains(REQ_DONE), out);
        }

        @Test
        @DisplayName("the body is decoded as UTF-8")
        void bodyIsUtf8() {
            String out = capture(() -> JettyRestClientLogger.logResponse("r",
                    response(200, HttpFields.EMPTY, "h\u00e9llo".getBytes(StandardCharsets.UTF_8)), 0L));
            assertTrue(out.contains("Response Body: h\u00e9llo"), out);
        }

        @Test
        @DisplayName("a bodyless response is rendered as an empty body, there is no NO BODY marker here")
        void emptyBody() {
            String out = capture(() -> JettyRestClientLogger.logResponse("r",
                    response(204, HttpFields.EMPTY, new byte[0]), 0L));
            assertTrue(out.contains("Response Body: "), out);
            assertFalse(out.contains("<<NO BODY>>"), out);
        }

        @Test
        @DisplayName("SUSPECTED BUG: a response whose content is null makes debug logging throw")
        void nullContentThrows() {
            ContentResponse response = response(204, HttpFields.EMPTY, null);
            assertThrows(NullPointerException.class,
                    () -> JettyRestClientLogger.logResponse("r", response, 0L));
        }

        @Test
        @DisplayName("response headers are serialized")
        void headersAreSerialized() {
            String out = capture(() -> JettyRestClientLogger.logResponse("r",
                    response(200, headers("Content-Type", "application/json"), new byte[0]), 0L));
            assertTrue(out.contains("Content-Type"), out);
            assertTrue(out.contains("application/json"), out);
        }

        @Test
        @DisplayName("response headers go through the same masking, unlike the Apache client logger")
        void responseAuthorizationIsMaskedToo() {
            String out = capture(() -> JettyRestClientLogger.logResponse("r",
                    response(200, headers(AUTHORIZATION, "Bearer echoed-token"), new byte[0]), 0L));
            assertTrue(out.contains(MASK), out);
            assertFalse(out.contains("Bearer echoed-token"), out);
        }

        @Test
        @DisplayName("a response without headers is rendered as an empty JSON object")
        void noHeaders() {
            String out = capture(() -> JettyRestClientLogger.logResponse("r",
                    response(200, HttpFields.EMPTY, new byte[0]), 0L));
            assertTrue(out.contains("Response Headers: { }"), out);
        }

        @Test
        @DisplayName("a binary body is rendered as mojibake rather than skipped")
        void binaryBodyIsRenderedAnyway() {
            byte[] binary = new byte[]{(byte) 0xC3, (byte) 0xA9, 0x00, (byte) 0xFF};
            String out = capture(() -> JettyRestClientLogger.logResponse("r",
                    response(200, HttpFields.EMPTY, binary), 0L));
            assertFalse(out.contains("<<SKIPPED>>"), out);
        }
    }

    @Nested
    @DisplayName("type")
    class Type {

        @Test
        @DisplayName("logging a request never throws, whatever the request looks like")
        void logRequestIsSafe() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            assertDoesNotThrow(() -> capture(() -> JettyRestClientLogger.logRequest("r", request,
                    requestWithHeaders(HttpFields.EMPTY))));
        }

        @Test
        @DisplayName("the util has a single private constructor, which reflection still reaches")
        void privateConstructor() throws Exception {
            Constructor<JettyRestClientLogger> ctor = JettyRestClientLogger.class.getDeclaredConstructor();
            assertEquals(1, JettyRestClientLogger.class.getDeclaredConstructors().length);
            assertTrue(Modifier.isPrivate(ctor.getModifiers()));
            ctor.setAccessible(true);
            assertNotNull(ctor.newInstance());
        }
    }
}
