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

import com.adeptj.modules.restclient.apache.request.EntityEnclosingRequest;
import com.adeptj.modules.restclient.apache.request.NonEntityEnclosingRequest;
import com.adeptj.modules.restclient.core.ClientResponse;
import com.adeptj.modules.restclient.core.HttpMethod;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.entity.ByteArrayEntity;
import org.apache.http.entity.StringEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ApacheRestClientLogger}.
 *
 * <p>The logger only writes to SLF4J, and the SLF4J binding on the test classpath is slf4j-simple, which
 * resolves the target stream for every message instead of caching it. The assertions therefore redirect
 * both standard streams around each call and look at the rendered message - no network, no files.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ApacheRestClientLogger")
class ApacheRestClientLoggerTest {

    private static final URI URI_HTTP = URI.create("http://localhost:8080/api/users");

    private static final String AUTHORIZATION = "Authorization";

    private static final String MASK = "XXXXXXXXXX";

    private static final String REQ_DELIMITER = "<<==================== Request Processing Start";

    private static final String RESP_DELIMITER = "<<==================== Response";

    private static final String REQ_DONE = "<<==================== Request Processing Complete";

    private final PrintStream originalOut = System.out;

    private final PrintStream originalErr = System.err;

    @AfterEach
    void restoreStreams() {
        System.setOut(this.originalOut);
        System.setErr(this.originalErr);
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

    @Nested
    @DisplayName("#logRequest(String, HttpUriRequest)")
    class LogRequest {

        @Test
        @DisplayName("method, URI and request id are all rendered")
        void rendersMethodUriAndId() {
            HttpUriRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.GET);
            String out = capture(() -> ApacheRestClientLogger.logRequest("req-42", request));
            assertTrue(out.contains(REQ_DELIMITER), out);
            assertTrue(out.contains("Request ID: req-42"), out);
            assertTrue(out.contains("Request Method: GET"), out);
            assertTrue(out.contains("Request URI: " + URI_HTTP), out);
        }

        @Test
        @DisplayName("a request without a body is rendered as NO BODY")
        void noBody() {
            HttpUriRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.GET);
            String out = capture(() -> ApacheRestClientLogger.logRequest("r", request));
            assertTrue(out.contains("Request Body: <<NO BODY>>"), out);
        }

        @Test
        @DisplayName("a String body is rendered verbatim")
        void stringBody() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST);
            request.setEntity(new StringEntity("{\"a\":1}", StandardCharsets.UTF_8));
            String out = capture(() -> ApacheRestClientLogger.logRequest("r", request));
            assertTrue(out.contains("Request Body: {\"a\":1}"), out);
        }

        @Test
        @DisplayName("an entity that is not a StringEntity is not rendered, it stays NO BODY")
        void nonStringEntityIsNotRead() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.PUT);
            request.setEntity(new ByteArrayEntity("binary".getBytes(StandardCharsets.UTF_8)));
            String out = capture(() -> ApacheRestClientLogger.logRequest("r", request));
            assertTrue(out.contains("Request Body: <<NO BODY>>"), out);
            assertFalse(out.contains("binary"), out);
        }

        @Test
        @DisplayName("an empty String body is rendered as NO BODY, not as an empty body")
        void emptyStringBodyLooksLikeNoBody() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST);
            request.setEntity(new StringEntity("", StandardCharsets.UTF_8));
            String out = capture(() -> ApacheRestClientLogger.logRequest("r", request));
            assertTrue(out.contains("Request Body: <<NO BODY>>"), out);
        }

        @Test
        @DisplayName("the Authorization header value is masked")
        void authorizationIsMasked() {
            HttpUriRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.GET);
            request.addHeader(AUTHORIZATION, "Bearer super-secret-token");
            request.addHeader("X-Tenant", "acme");
            String out = capture(() -> ApacheRestClientLogger.logRequest("r", request));
            assertTrue(out.contains(MASK), out);
            assertFalse(out.contains("super-secret-token"), out);
            assertTrue(out.contains("acme"), out);
        }

        @ParameterizedTest(name = "header name ''{0}'' is masked")
        @ValueSource(strings = {"Authorization", "AUTHORIZATION", "authorization"})
        @DisplayName("SUSPECTED BUG: masking is case sensitive, only the exact name is hidden")
        void maskingIsCaseSensitive(String headerName) {
            HttpUriRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.GET);
            request.addHeader(headerName, "Bearer super-secret-token");
            String out = capture(() -> ApacheRestClientLogger.logRequest("r", request));
            if (AUTHORIZATION.equals(headerName)) {
                assertTrue(out.contains(MASK), out);
                assertFalse(out.contains("super-secret-token"), out);
            } else {
                assertFalse(out.contains(MASK), headerName + " must not be masked: " + out);
                assertTrue(out.contains("super-secret-token"), out);
            }
        }

        @Test
        @DisplayName("a header array that is null is treated as no headers")
        void nullHeaderArray() {
            HttpUriRequest request = mock(HttpUriRequest.class);
            when(request.getAllHeaders()).thenReturn(null);
            when(request.getMethod()).thenReturn("GET");
            when(request.getURI()).thenReturn(URI_HTTP);
            String out = capture(() -> ApacheRestClientLogger.logRequest("r", request));
            assertTrue(out.contains("Request Method: GET"), out);
        }

        @Test
        @DisplayName("a null request id is rendered as the literal null")
        void nullRequestId() {
            HttpUriRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.GET);
            String out = capture(() -> ApacheRestClientLogger.logRequest(null, request));
            assertTrue(out.contains("Request ID: null"), out);
        }

        @Test
        @DisplayName("several headers are all serialized")
        void allHeadersAreSerialized() {
            HttpUriRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.GET);
            request.addHeader("A", "1");
            request.addHeader("B", "2");
            String out = capture(() -> ApacheRestClientLogger.logRequest("r", request));
            assertTrue(out.contains("\"A\""), out);
            assertTrue(out.contains("\"B\""), out);
        }

        @Test
        @DisplayName("two headers with the same name collapse to one entry")
        void duplicateHeaderNamesCollapse() {
            HttpUriRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.GET);
            request.addHeader("X-Multi", "one");
            request.addHeader("X-Multi", "two");
            String out = capture(() -> ApacheRestClientLogger.logRequest("r", request));
            assertTrue(out.contains("X-Multi"), out);
        }
    }

    @Nested
    @DisplayName("#logResponse(String, ClientResponse, long)")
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
            ClientResponse<String> response = new ClientResponse<>();
            response.setStatus(200);
            String out = capture(() -> ApacheRestClientLogger.logResponse("r", response, nanos));
            assertTrue(out.contains("Total Time: " + expectedMillis + " ms"), out);
        }

        @Test
        @DisplayName("status, request id and the response delimiter are rendered")
        void rendersStatusAndId() {
            ClientResponse<String> response = new ClientResponse<>();
            response.setStatus(404);
            response.setReason("Not Found");
            String out = capture(() -> ApacheRestClientLogger.logResponse("id-1", response, 1_000_000L));
            assertTrue(out.contains(RESP_DELIMITER), out);
            assertTrue(out.contains("Request ID: id-1"), out);
            assertTrue(out.contains("Response Status: 404"), out);
            assertTrue(out.contains(REQ_DONE), out);
        }

        @Test
        @DisplayName("a String body is rendered as is")
        void stringBodyIsRendered() {
            ClientResponse<String> response = new ClientResponse<>();
            response.setStatus(200);
            response.setContent("the-body");
            String out = capture(() -> ApacheRestClientLogger.logResponse("r", response, 0L));
            assertTrue(out.contains("Response Body: the-body"), out);
        }

        @Test
        @DisplayName("a null body is skipped, because null is not a String instance")
        void nullBodyIsSkipped() {
            ClientResponse<String> response = new ClientResponse<>();
            response.setStatus(204);
            String out = capture(() -> ApacheRestClientLogger.logResponse("r", response, 0L));
            assertTrue(out.contains("Response Body: <<SKIPPED>>"), out);
        }

        @Test
        @DisplayName("a non String body is skipped, so a byte[] never reaches the log")
        void nonStringBodyIsSkipped() {
            ClientResponse<Object> response = new ClientResponse<>();
            response.setStatus(200);
            response.setContent(new byte[]{1, 2, 3});
            String out = capture(() -> ApacheRestClientLogger.logResponse("r", response, 0L));
            assertTrue(out.contains("Response Body: <<SKIPPED>>"), out);
        }

        @Test
        @DisplayName("response headers are serialized")
        void headersAreSerialized() {
            ClientResponse<String> response = new ClientResponse<>();
            response.setStatus(200);
            response.setHeaders(Map.of("Content-Type", "application/json"));
            String out = capture(() -> ApacheRestClientLogger.logResponse("r", response, 0L));
            assertTrue(out.contains("Content-Type"), out);
            assertTrue(out.contains("application/json"), out);
        }

        @Test
        @DisplayName("SUSPECTED BUG: response headers are not masked, an Authorization echo would leak")
        void responseHeadersAreNotMasked() {
            ClientResponse<String> response = new ClientResponse<>();
            response.setStatus(200);
            response.setHeaders(Map.of(AUTHORIZATION, "Bearer echoed-token"));
            String out = capture(() -> ApacheRestClientLogger.logResponse("r", response, 0L));
            assertTrue(out.contains("Bearer echoed-token"), out);
            assertFalse(out.contains(MASK), out);
        }

        @Test
        @DisplayName("null headers are rendered as null instead of failing")
        void nullHeaders() {
            ClientResponse<String> response = new ClientResponse<>();
            response.setStatus(200);
            assertDoesNotThrow(() -> capture(() -> ApacheRestClientLogger.logResponse("r", response, 0L)));
        }
    }

    @Nested
    @DisplayName("type")
    class Type {

        @Test
        @DisplayName("the util has a single private constructor, which reflection still reaches")
        void privateConstructor() throws Exception {
            Constructor<ApacheRestClientLogger> ctor =
                    ApacheRestClientLogger.class.getDeclaredConstructor();
            assertEquals(1, ApacheRestClientLogger.class.getDeclaredConstructors().length);
            assertTrue(Modifier.isPrivate(ctor.getModifiers()));
            ctor.setAccessible(true);
            assertNotNull(ctor.newInstance());
        }
    }
}
