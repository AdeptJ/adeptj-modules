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
import com.adeptj.modules.restclient.core.ClientRequest;
import com.adeptj.modules.restclient.core.HttpMethod;
import com.adeptj.modules.restclient.core.JacksonException;
import org.apache.http.HttpEntity;
import org.apache.http.HttpEntityEnclosingRequest;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.util.EntityUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ApacheRequestFactory}.
 *
 * <p>The factory only builds Apache request objects, so a real request is asserted against - no client,
 * no transport, no socket.</p>
 */
@DisplayName("ApacheRequestFactory")
class ApacheRequestFactoryTest {

    private static final URI URI_HTTP = URI.create("http://localhost:8080/api/users");

    private static Map<String, String> orderedMap(String... keysAndValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }

    @Nested
    @DisplayName("#newRequest(ClientRequest)")
    class NewRequest {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(delimiter = '|', textBlock = """
                'GET'     | 'NonEntityEnclosingRequest'
                'HEAD'    | 'NonEntityEnclosingRequest'
                'OPTIONS' | 'NonEntityEnclosingRequest'
                'POST'    | 'EntityEnclosingRequest'
                'PUT'     | 'EntityEnclosingRequest'
                'PATCH'   | 'EntityEnclosingRequest'
                'DELETE'  | 'EntityEnclosingRequest'
                """)
        @DisplayName("the method decides which Apache request class is used")
        void choosesTheRequestClass(HttpMethod method, String expectedSimpleClassName) {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(method)
                    .build();
            HttpUriRequest apacheRequest = ApacheRequestFactory.newRequest(request);
            assertEquals(expectedSimpleClassName, apacheRequest.getClass().getSimpleName());
        }

        @ParameterizedTest
        @EnumSource(HttpMethod.class)
        @DisplayName("the HTTP verb on the wire is always the requested one")
        void keepsTheVerb(HttpMethod method) {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(method)
                    .build();
            assertEquals(method.name(), ApacheRequestFactory.newRequest(request).getMethod());
        }

        @ParameterizedTest
        @EnumSource(value = HttpMethod.class, names = {"GET", "HEAD", "OPTIONS"})
        @DisplayName("the no-body methods never carry an entity, not even with a body and form params")
        void noBodyMethodsStayEmpty(HttpMethod method) {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(method)
                    .body("ignored")
                    .formParam("ignored", "too")
                    .build();
            HttpUriRequest apacheRequest = ApacheRequestFactory.newRequest(request);
            assertFalse(apacheRequest instanceof HttpEntityEnclosingRequest);
            assertInstanceOf(NonEntityEnclosingRequest.class, apacheRequest);
        }

        @ParameterizedTest
        @EnumSource(value = HttpMethod.class, names = {"POST", "PUT", "PATCH", "DELETE"})
        @DisplayName("the entity enclosing methods carry the body")
        void bodyMethodsCarryTheBody(HttpMethod method) throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(method)
                    .body("payload")
                    .build();
            HttpUriRequest apacheRequest = ApacheRequestFactory.newRequest(request);
            assertInstanceOf(EntityEnclosingRequest.class, apacheRequest);
            HttpEntity entity = ((EntityEnclosingRequest) apacheRequest).getEntity();
            assertNotNull(entity);
            assertEquals("payload", EntityUtils.toString(entity, StandardCharsets.UTF_8));
        }

        @Test
        @DisplayName("SUSPECTED BUG: DELETE is entity enclosing, so a DELETE with no body still gets an empty request")
        void deleteIsEntityEnclosing() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.DELETE)
                    .build();
            HttpUriRequest apacheRequest = ApacheRequestFactory.newRequest(request);
            assertInstanceOf(EntityEnclosingRequest.class, apacheRequest);
            assertNull(((EntityEnclosingRequest) apacheRequest).getEntity());
        }

        @Test
        @DisplayName("a request without any method fails on the switch")
        void nullMethod() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .build();
            assertThrows(NullPointerException.class, () -> ApacheRequestFactory.newRequest(request));
        }

        @Test
        @DisplayName("the URI is carried over untouched when there are no query params")
        void keepsUri() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            assertSame(URI_HTTP, ApacheRequestFactory.newRequest(request).getURI());
        }

        @Test
        @DisplayName("a body that Jackson cannot serialize fails the whole call")
        void unserializableBody() {
            ClientRequest<Object, String> request = ClientRequest.builder(String.class)
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body(new Object())
                    .build();
            assertThrows(JacksonException.class, () -> ApacheRequestFactory.newRequest(request));
        }

        @Test
        @DisplayName("a GET request is a plain Apache request")
        void apacheRequestType() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            assertInstanceOf(HttpUriRequest.class, ApacheRequestFactory.newRequest(request));
        }
    }

    @Nested
    @DisplayName("headers")
    class Headers {

        @Test
        @DisplayName("all request headers end up on the Apache request")
        void copiesHeaders() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .headers(orderedMap("Accept", "application/json", "Authorization", "Bearer x"))
                    .build();
            HttpUriRequest apacheRequest = ApacheRequestFactory.newRequest(request);
            assertEquals("application/json", apacheRequest.getFirstHeader("Accept").getValue());
            assertEquals("Bearer x", apacheRequest.getFirstHeader("Authorization").getValue());
        }

        @Test
        @DisplayName("without headers the Apache request has none")
        void noHeaders() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .build();
            assertEquals(0, ApacheRequestFactory.newRequest(request).getAllHeaders().length);
        }
    }

    @Nested
    @DisplayName("query params")
    class QueryParams {

        @Test
        @DisplayName("query params are appended to the URI")
        void appendsQueryParams() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .queryParams(orderedMap("page", "1", "size", "20"))
                    .build();
            String rawQuery = ApacheRequestFactory.newRequest(request).getURI().getRawQuery();
            assertEquals(2, rawQuery.split("&").length);
            assertTrue(rawQuery.contains("page=1"), rawQuery);
            assertTrue(rawQuery.contains("size=20"), rawQuery);
        }

        @Test
        @DisplayName("an existing query is preserved and extended")
        void preservesExistingQuery() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI.create("http://localhost:8080/s?q=x"))
                    .method(HttpMethod.GET)
                    .queryParam("page", "2")
                    .build();
            assertEquals("q=x&page=2", ApacheRequestFactory.newRequest(request).getURI().getRawQuery());
        }

        @Test
        @DisplayName("an empty query param map leaves the URI alone")
        void emptyQueryParams() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .queryParams(Map.of())
                    .build();
            assertEquals(URI_HTTP, ApacheRequestFactory.newRequest(request).getURI());
        }

        @Test
        @DisplayName("the query params and the body can be combined")
        void queryAndBodyTogether() throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .queryParam("notify", "true")
                    .body("data")
                    .build();
            HttpUriRequest apacheRequest = ApacheRequestFactory.newRequest(request);
            assertEquals("notify=true", apacheRequest.getURI().getRawQuery());
            assertEquals("data", EntityUtils.toString(
                    ((EntityEnclosingRequest) apacheRequest).getEntity(), StandardCharsets.UTF_8));
        }
    }

    @Nested
    @DisplayName("form params")
    class FormParams {

        @Test
        @DisplayName("form params become a url encoded entity")
        void becomesFormEntity() throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .formParams(orderedMap("user", "me", "pw", "s e"))
                    .build();
            HttpEntity entity = ((EntityEnclosingRequest) ApacheRequestFactory.newRequest(request)).getEntity();
            assertEquals("user=me&pw=s+e", EntityUtils.toString(entity, StandardCharsets.UTF_8));
            assertTrue(entity.getContentType().getValue().startsWith("application/x-www-form-urlencoded"));
        }

        @Test
        @DisplayName("an empty form map falls through to the JSON body")
        void emptyFormFallsThrough() throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.PUT)
                    .formParams(Map.of())
                    .body("json-ish")
                    .build();
            assertEquals("json-ish", EntityUtils.toString(
                    ((EntityEnclosingRequest) ApacheRequestFactory.newRequest(request)).getEntity(),
                    StandardCharsets.UTF_8));
        }
    }

    @Nested
    @DisplayName("miscellaneous")
    class Miscellaneous {

        @Test
        @DisplayName("the util has a single private constructor, which reflection still reaches")
        void privateConstructor() throws Exception {
            Constructor<ApacheRequestFactory> ctor = ApacheRequestFactory.class.getDeclaredConstructor();
            assertEquals(1, ApacheRequestFactory.class.getDeclaredConstructors().length);
            assertTrue(Modifier.isPrivate(ctor.getModifiers()));
            ctor.setAccessible(true);
            assertNotNull(ctor.newInstance());
        }

        @Test
        @DisplayName("the same ClientRequest can be turned into a fresh Apache request every time")
        void isRepeatable() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .queryParam("a", "1")
                    .build();
            HttpUriRequest first = ApacheRequestFactory.newRequest(request);
            HttpUriRequest second = ApacheRequestFactory.newRequest(request);
            assertFalse(first == second);
            assertEquals(first.getURI(), second.getURI());
        }

        @Test
        @DisplayName("building a request does not mutate the ClientRequest")
        void doesNotMutateTheRequest() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.GET)
                    .queryParam("a", "1")
                    .header("X", "Y")
                    .build();
            assertDoesNotThrow(() -> ApacheRequestFactory.newRequest(request));
            assertEquals(URI_HTTP, request.getURI());
            assertEquals(Map.of("a", "1"), request.getQueryParams());
            assertEquals(Map.of("X", "Y"), request.getHeaders());
        }
    }
}
