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
import com.adeptj.modules.restclient.core.JacksonException;
import com.adeptj.modules.restclient.core.util.ObjectMappers;
import org.eclipse.jetty.client.BytesRequestContent;
import org.eclipse.jetty.client.FormRequestContent;
import org.eclipse.jetty.client.HttpClient;
import org.eclipse.jetty.client.Request;
import org.eclipse.jetty.client.StringRequestContent;
import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.io.Content;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link JettyRequestFactory}.
 *
 * <p>The Jetty {@link HttpClient} and {@link Request} are mocks, so nothing is ever sent: the factory's
 * job is to hand the right method, timeout, headers, params and body to the Jetty request, and that is
 * exactly what is verified. Header consumers are replayed against a real {@link HttpFields.Mutable}.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("JettyRequestFactory")
class JettyRequestFactoryTest {

    private static final URI URI_HTTP = URI.create("http://localhost:8080/api/users");

    private final HttpClient httpClient = mock(HttpClient.class);

    private final Request jettyRequest = mock(Request.class);

    JettyRequestFactoryTest() {
        // The Jetty request fluent API returns the same instance, which is what the factory chains on.
        when(this.httpClient.newRequest(any(URI.class))).thenReturn(this.jettyRequest);
        when(this.jettyRequest.method(anyString())).thenReturn(this.jettyRequest);
        when(this.jettyRequest.timeout(anyLong(), any())).thenReturn(this.jettyRequest);
        when(this.jettyRequest.headers(any())).thenReturn(this.jettyRequest);
        when(this.jettyRequest.param(anyString(), anyString())).thenReturn(this.jettyRequest);
        when(this.jettyRequest.body(any())).thenReturn(this.jettyRequest);
    }

    private static Map<String, String> orderedMap(String... keysAndValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }

    /**
     * Replays the header consumer the factory registered on a real {@link HttpFields.Mutable}.
     */
    @SuppressWarnings("unchecked")
    private HttpFields appliedHeaders() {
        ArgumentCaptor<Consumer<HttpFields.Mutable>> captor = ArgumentCaptor.forClass(Consumer.class);
        verify(this.jettyRequest).headers(captor.capture());
        HttpFields.Mutable fields = HttpFields.build();
        captor.getValue().accept(fields);
        return fields;
    }

    private Request.Content appliedBody() {
        ArgumentCaptor<Request.Content> captor = ArgumentCaptor.forClass(Request.Content.class);
        verify(this.jettyRequest).body(captor.capture());
        return captor.getValue();
    }

    private static String bodyOf(Request.Content content) throws IOException {
        return Content.Source.asString(content, StandardCharsets.UTF_8);
    }

    @Nested
    @DisplayName("#newRequest(HttpClient, ClientRequest)")
    class NewRequest {

        @Test
        @DisplayName("a request without a method is rejected before Jetty is even asked for one")
        void nullMethod() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .build();
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request));
            assertEquals("HttpMethod can't be null", thrown.getMessage());
            verifyNoInteractions(JettyRequestFactoryTest.this.httpClient);
        }

        @Test
        @DisplayName("the URI is handed to the client and the method to the request")
        void uriAndMethod() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            Request built = JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            assertSame(JettyRequestFactoryTest.this.jettyRequest, built);
            verify(JettyRequestFactoryTest.this.httpClient).newRequest(URI_HTTP);
            verify(JettyRequestFactoryTest.this.jettyRequest).method("GET");
        }

        @ParameterizedTest
        @EnumSource(HttpMethod.class)
        @DisplayName("every HttpMethod reaches Jetty under its own name")
        void everyMethodIsPassedThrough(HttpMethod method) {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(method)
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest).method(method.toString());
        }

        @ParameterizedTest
        @EnumSource(HttpMethod.class)
        @DisplayName("whatever the method, the Jetty request the client created is what gets returned")
        void returnsTheJettyRequest(HttpMethod method) {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(method)
                    .build();
            assertSame(JettyRequestFactoryTest.this.jettyRequest,
                    JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request));
        }

        @Test
        @DisplayName("the client is asked for exactly one Jetty request per call")
        void oneJettyRequestPerCall() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .header("Accept", "application/json")
                    .queryParam("a", "1")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.httpClient,
                    times(1)).newRequest(URI_HTTP);
        }

        @Test
        @DisplayName("an https URI is passed on untouched")
        void httpsUri() {
            URI https = URI.create("https://example.invalid:8443/api/x");
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(https)
                    .method(HttpMethod.GET)
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.httpClient).newRequest(https);
        }
    }

    @Nested
    @DisplayName("timeout")
    class Timeout {

        @Test
        @DisplayName("a positive timeout is handed over in milliseconds")
        void positiveTimeout() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .timeout(2_500L)
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest)
                    .timeout(2_500L, java.util.concurrent.TimeUnit.MILLISECONDS);
        }

        @ParameterizedTest(name = "timeout = {0}")
        @CsvSource({"0", "-1", "-86400000"})
        @DisplayName("a zero or negative timeout means Jetty keeps its own default")
        void nonPositiveTimeout(long timeout) {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .timeout(timeout)
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest, never()).timeout(anyLong(), any());
        }

        @Test
        @DisplayName("the timeout is set even for the methods that never carry a body")
        void timeoutForGet() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.HEAD)
                    .timeout(10L)
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest)
                    .timeout(10L, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    @Nested
    @DisplayName("headers")
    class Headers {

        @Test
        @DisplayName("every header of the ClientRequest ends up in the Jetty header field")
        void allHeadersAreApplied() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .headers(orderedMap("Accept", "application/json", "X-Tenant", "acme"))
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            HttpFields fields = appliedHeaders();
            assertEquals("application/json", fields.get("Accept"));
            assertEquals("acme", fields.get("X-Tenant"));
        }

        @Test
        @DisplayName("the header names are not rewritten")
        void namesAreKeptAsIs() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .header("X-Mixed-Case", "v")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            assertNotNull(appliedHeaders().get("x-mixed-case"));
            assertTrue(appliedHeaders().getField("X-Mixed-Case").getName().contains("X-Mixed-Case"));
        }

        @Test
        @DisplayName("without headers the header customizer is never registered")
        void noHeaders() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest, never()).headers(any());
        }

        @Test
        @DisplayName("an empty header map is the same as no headers")
        void emptyHeaderMap() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .headers(Map.of())
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest, never()).headers(any());
        }

        @Test
        @DisplayName("the Authorization header is copied like any other header")
        void authorizationIsNotSpecialHere() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .header("Authorization", "Bearer abc")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            assertEquals("Bearer abc", appliedHeaders().get("Authorization"));
        }

        @Test
        @DisplayName("a header with an empty value is still registered")
        void emptyValue() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .header("X-Empty", "")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            assertEquals("", appliedHeaders().get("X-Empty"));
        }
    }

    @Nested
    @DisplayName("query params")
    class QueryParams {

        @Test
        @DisplayName("every query param is handed to Request.param")
        void everyParamIsHandedOver() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .queryParams(orderedMap("page", "1", "size", "20"))
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest).param("page", "1");
            verify(JettyRequestFactoryTest.this.jettyRequest).param("size", "20");
        }

        @Test
        @DisplayName("values are not encoded by the factory, Jetty does that when it builds the URI")
        void valuesAreNotEncoded() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .queryParam("q", "a b&c")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest).param("q", "a b&c");
        }

        @Test
        @DisplayName("an empty param map means no param call at all")
        void emptyParams() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .queryParams(Map.of())
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest, never()).param(anyString(), anyString());
        }

        @Test
        @DisplayName("query params and headers are independent of each other")
        void paramsAndHeadersTogether() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .header("X-Tenant", "acme")
                    .queryParam("notify", "true")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest).param("notify", "true");
            assertEquals("acme", appliedHeaders().get("X-Tenant"));
        }
    }

    @Nested
    @DisplayName("request body")
    class Body {

        @ParameterizedTest
        @EnumSource(value = HttpMethod.class, names = {"GET", "HEAD", "OPTIONS"})
        @DisplayName("GET, HEAD and OPTIONS return before the body, so a body is silently dropped")
        void bodylessMethodsDropTheBody(HttpMethod method) {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(method)
                    .body("ignored")
                    .formParam("ignored", "too")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest, never()).body(any());
        }

        @ParameterizedTest
        @EnumSource(value = HttpMethod.class, names = {"POST", "PUT", "PATCH", "DELETE"})
        @DisplayName("POST, PUT, PATCH and DELETE all carry the body")
        void bodyIsCarried(HttpMethod method) throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(method)
                    .body("payload")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            Request.Content content = appliedBody();
            assertInstanceOf(StringRequestContent.class, content);
            assertEquals("payload", bodyOf(content));
        }

        @Test
        @DisplayName("a String body is sent as JSON")
        void stringBodyIsJson() throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body("{\"a\":1}")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            Request.Content content = appliedBody();
            assertEquals("application/json", content.getContentType());
            assertEquals("{\"a\":1}", bodyOf(content));
        }

        @Test
        @DisplayName("an Object body is serialized by the shared Jackson mapper")
        void objectBodyIsSerialized() throws IOException {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("name", "AdeptJ");
            ClientRequest<Object, String> request = ClientRequest.builder(String.class)
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body(body)
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            assertEquals(ObjectMappers.serialize(body), bodyOf(appliedBody()));
        }

        @Test
        @DisplayName("a byte[] body is sent as its UTF-8 text")
        void byteArrayBody() throws IOException {
            ClientRequest<Object, String> request = ClientRequest.builder(String.class)
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body("raw".getBytes(StandardCharsets.UTF_8))
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            assertEquals("raw", bodyOf(appliedBody()));
        }

        @ParameterizedTest(name = "body ''{0}''")
        @CsvSource(delimiter = '|', textBlock = """
                ''      | 'empty'
                ' '     | 'blank'
                """)
        @DisplayName("an empty or blank body means no request content at all")
        void blankBody(String body, String label) {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body(body)
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest, never()).body(any());
        }

        @Test
        @DisplayName("a null body means no request content")
        void nullBody() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest, never()).body(any());
        }

        @Test
        @DisplayName("a body Jackson cannot serialize fails the whole call")
        void unserializableBody() {
            ClientRequest<Object, String> request = ClientRequest.builder(String.class)
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body(new Object())
                    .build();
            assertThrows(JacksonException.class,
                    () -> JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request));
        }

        @Test
        @DisplayName("a body is serialized once, the call is not retried on the same request")
        void bodyIsSetOnce() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.PUT)
                    .body("x")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            verify(JettyRequestFactoryTest.this.jettyRequest, times(1)).body(any());
        }
    }

    @Nested
    @DisplayName("form params")
    class FormParams {

        @Test
        @DisplayName("form params become url encoded content and win over the body")
        void formParamsWin() throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .formParams(orderedMap("user", "me", "pw", "s e"))
                    .body("ignored")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            Request.Content content = appliedBody();
            assertInstanceOf(FormRequestContent.class, content);
            String form = bodyOf(content);
            assertEquals(2, form.split("&").length, form);
            assertTrue(form.contains("user=me"), form);
            assertTrue(form.contains("pw=s+e"), form);
        }

        @Test
        @DisplayName("form content is announced as x-www-form-urlencoded")
        void formContentType() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .formParam("a", "1")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            assertTrue(appliedBody().getContentType().startsWith("application/x-www-form-urlencoded"),
                    appliedBody().getContentType());
        }

        @Test
        @DisplayName("an empty form map falls back to the JSON body")
        void emptyFormFallsBackToBody() throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .formParams(Map.of())
                    .body("json-ish")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            assertInstanceOf(StringRequestContent.class, appliedBody());
            assertEquals("json-ish", bodyOf(appliedBody()));
        }

        @Test
        @DisplayName("a single form param is enough to take the form branch")
        void singleFormParam() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.DELETE)
                    .formParam("only", "one")
                    .build();
            JettyRequestFactory.newRequest(JettyRequestFactoryTest.this.httpClient, request);
            assertInstanceOf(BytesRequestContent.class, appliedBody());
        }
    }

    @Nested
    @DisplayName("type")
    class Type {

        @Test
        @DisplayName("the util has a single private constructor, which reflection still reaches")
        void privateConstructor() throws Exception {
            Constructor<JettyRequestFactory> ctor = JettyRequestFactory.class.getDeclaredConstructor();
            assertEquals(1, JettyRequestFactory.class.getDeclaredConstructors().length);
            assertTrue(Modifier.isPrivate(ctor.getModifiers()));
            ctor.setAccessible(true);
            assertNotNull(ctor.newInstance());
        }
    }
}
