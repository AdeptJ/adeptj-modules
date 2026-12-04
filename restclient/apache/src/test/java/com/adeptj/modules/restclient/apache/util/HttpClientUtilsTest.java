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
import com.adeptj.modules.restclient.core.RestClientException;
import com.adeptj.modules.restclient.core.util.ObjectMappers;
import org.apache.http.Header;
import org.apache.http.HttpEntity;
import org.apache.http.NameValuePair;
import org.apache.http.client.utils.URIBuilder;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.util.EntityUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedConstruction;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link HttpClientUtils}.
 *
 * <p>Everything runs on real Apache HttpClient 4 request objects; no transport is involved, so nothing
 * can open a socket.</p>
 */
@DisplayName("HttpClientUtils")
class HttpClientUtilsTest {

    private static final URI URI_HTTP = URI.create("http://localhost:8080/api/users");

    private static final String FORM_CONTENT_TYPE = "application/x-www-form-urlencoded; charset=UTF-8";

    private static Map<String, String> orderedMap(String... keysAndValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }

    private static String bodyOf(HttpEntity entity) throws IOException {
        assertNotNull(entity, "the request must carry an entity");
        return EntityUtils.toString(entity, StandardCharsets.UTF_8);
    }

    private static EntityEnclosingRequest enclosing(ClientRequest<?, ?> request) {
        HttpMethod method = request.getMethod() == null ? HttpMethod.POST : request.getMethod();
        return new EntityEnclosingRequest(request.getURI(), method);
    }

    @Nested
    @DisplayName("#getEntityEnclosingRequest")
    class GetEntityEnclosingRequest {

        @ParameterizedTest
        @EnumSource(value = HttpMethod.class, names = {"POST", "PUT", "PATCH", "DELETE"})
        @DisplayName("the URI and the method are carried over to the Apache request")
        void keepsUriAndMethod(HttpMethod method) {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(method)
                    .build();
            EntityEnclosingRequest apacheRequest = HttpClientUtils.getEntityEnclosingRequest(request);
            assertEquals(URI_HTTP, apacheRequest.getURI());
            assertEquals(method.name(), apacheRequest.getMethod());
        }

        @Test
        @DisplayName("a String body becomes a UTF-8 StringEntity declared as JSON")
        void stringBodyBecomesJsonEntity() throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body("{\"name\":\"AdeptJ\"}")
                    .build();
            HttpEntity entity = HttpClientUtils.getEntityEnclosingRequest(request).getEntity();
            assertInstanceOf(StringEntity.class, entity);
            assertEquals(ContentType.APPLICATION_JSON.getMimeType(), entity.getContentType().getValue());
            assertEquals("{\"name\":\"AdeptJ\"}", bodyOf(entity));
        }

        @Test
        @DisplayName("an Object body is serialized with the shared ObjectMapper")
        void objectBodyIsSerialized() throws IOException {
            ClientRequest<Object, String> request = ClientRequest.builder(String.class)
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body(orderedMap("name", "AdeptJ"))
                    .build();
            String written = bodyOf(HttpClientUtils.getEntityEnclosingRequest(request).getEntity());
            assertEquals(ObjectMappers.serialize(request.getBody()), written);
            assertTrue(written.contains("\"name\""), written);
            assertTrue(written.contains("\"AdeptJ\""), written);
        }

        @Test
        @DisplayName("a byte[] body is written as its UTF-8 text")
        void byteArrayBodyIsWrittenAsText() throws IOException {
            ClientRequest<byte[], String> request = ClientRequest.<byte[], String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.PUT)
                    .body("héllo".getBytes(StandardCharsets.UTF_8))
                    .build();
            assertEquals("héllo", bodyOf(HttpClientUtils.getEntityEnclosingRequest(request).getEntity()));
        }

        @Test
        @DisplayName("no body means no entity at all")
        void noBodyMeansNoEntity() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .build();
            assertNull(HttpClientUtils.getEntityEnclosingRequest(request).getEntity());
        }

        @Test
        @DisplayName("an empty String body still produces an entity, it is not filtered out")
        void emptyStringBodyStillProducesEntity() throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body("")
                    .build();
            assertEquals("", bodyOf(HttpClientUtils.getEntityEnclosingRequest(request).getEntity()));
        }

        @Test
        @DisplayName("form params win over the body and are url encoded")
        void formParamsWinOverBody() throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body("this-must-be-ignored")
                    .formParams(orderedMap("user", "a b", "pass", "x&y"))
                    .build();
            HttpEntity entity = HttpClientUtils.getEntityEnclosingRequest(request).getEntity();
            assertEquals(FORM_CONTENT_TYPE, entity.getContentType().getValue());
            assertEquals("user=a+b&pass=x%26y", bodyOf(entity));
        }

        @Test
        @DisplayName("an empty form param map falls through to the body")
        void emptyFormParamsFallThroughToBody() throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body("kept")
                    .formParams(Map.of())
                    .build();
            assertEquals("kept", bodyOf(HttpClientUtils.getEntityEnclosingRequest(request).getEntity()));
        }

        @Test
        @DisplayName("form params without any body still build a form entity")
        void formParamsAlone() throws IOException {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .formParam("q", "adeptj")
                    .build();
            assertEquals("q=adeptj", bodyOf(HttpClientUtils.getEntityEnclosingRequest(request).getEntity()));
        }

        @Test
        @DisplayName("a body Jackson cannot serialize is reported as JacksonException")
        void unserializableBody() {
            ClientRequest<Object, String> request = ClientRequest.builder(String.class)
                    .uri(URI_HTTP)
                    .method(HttpMethod.POST)
                    .body(new Object())
                    .build();
            JacksonException thrown = assertThrows(JacksonException.class,
                    () -> HttpClientUtils.getEntityEnclosingRequest(request));
            assertNotNull(thrown.getCause());
        }

        @Test
        @DisplayName("a null HttpMethod is rejected while the request is built")
        void nullMethod() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .build();
            assertThrows(NullPointerException.class, () -> HttpClientUtils.getEntityEnclosingRequest(request));
        }
    }

    @Nested
    @DisplayName("#getNameValuePairs")
    class GetNameValuePairs {

        @Test
        @DisplayName("each entry becomes a name value pair in iteration order")
        void keepsOrder() {
            List<NameValuePair> pairs = HttpClientUtils.getNameValuePairs(orderedMap("a", "1", "b", "2"));
            assertEquals(2, pairs.size());
            assertEquals("a", pairs.get(0).getName());
            assertEquals("1", pairs.get(0).getValue());
            assertEquals("b", pairs.get(1).getName());
            assertEquals("2", pairs.get(1).getValue());
        }

        @Test
        @DisplayName("an empty map yields no pairs")
        void emptyMap() {
            assertTrue(HttpClientUtils.getNameValuePairs(Map.of()).isEmpty());
        }

        @ParameterizedTest(name = "[{index}] value ''{0}''")
        @CsvSource(delimiter = '|', textBlock = """
                ''       | ''
                ' '      | ' '
                'a&b'    | 'a&b'
                'ünïcode'| 'ünïcode'
                """)
        @DisplayName("values are kept verbatim, encoding happens later")
        void valuesAreNotEncodedHere(String value, String expected) {
            List<NameValuePair> pairs = HttpClientUtils.getNameValuePairs(Map.of("k", value));
            assertEquals(1, pairs.size());
            assertEquals(expected, pairs.get(0).getValue());
        }

        @Test
        @DisplayName("a null value is carried through")
        void nullValue() {
            Map<String, String> params = new java.util.HashMap<>();
            params.put("k", null);
            List<NameValuePair> pairs = HttpClientUtils.getNameValuePairs(params);
            assertEquals("k", pairs.get(0).getName());
            assertNull(pairs.get(0).getValue());
        }
    }

    @Nested
    @DisplayName("#addHeaders")
    class AddHeaders {

        @Test
        @DisplayName("every header of the request is added to the Apache request")
        void addsAllHeaders() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .headers(orderedMap("Accept", "application/json", "X-Tenant", "acme"))
                    .build();
            EntityEnclosingRequest apacheRequest = enclosing(request);
            HttpClientUtils.addHeaders(request, apacheRequest);
            Header[] headers = apacheRequest.getHeaders("Accept");
            assertEquals(1, headers.length);
            assertEquals("application/json", headers[0].getValue());
            assertEquals("acme", apacheRequest.getFirstHeader("X-Tenant").getValue());
        }

        @Test
        @DisplayName("a request without headers adds nothing")
        void noHeadersAtAll() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder().uri(URI_HTTP).build();
            EntityEnclosingRequest apacheRequest = enclosing(request);
            HttpClientUtils.addHeaders(request, apacheRequest);
            assertEquals(0, apacheRequest.getAllHeaders().length);
        }

        @Test
        @DisplayName("an empty header map adds nothing")
        void emptyHeaderMap() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .headers(Map.of())
                    .build();
            EntityEnclosingRequest apacheRequest = enclosing(request);
            HttpClientUtils.addHeaders(request, apacheRequest);
            assertEquals(0, apacheRequest.getAllHeaders().length);
        }

        @Test
        @DisplayName("the header name is used verbatim, HttpClient folds it case insensitively")
        void headerNameIsVerbatim() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .header("CoNtEnT-TyPe", "text/plain")
                    .build();
            EntityEnclosingRequest apacheRequest = enclosing(request);
            HttpClientUtils.addHeaders(request, apacheRequest);
            assertEquals("CoNtEnT-TyPe", apacheRequest.getAllHeaders()[0].getName());
            assertEquals("text/plain", apacheRequest.getFirstHeader("content-type").getValue());
        }

        @Test
        @DisplayName("adding headers twice duplicates them, it does not replace")
        void addIsAdditive() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .header("X-Trace", "one")
                    .build();
            EntityEnclosingRequest apacheRequest = enclosing(request);
            HttpClientUtils.addHeaders(request, apacheRequest);
            HttpClientUtils.addHeaders(request, apacheRequest);
            assertEquals(2, apacheRequest.getHeaders("X-Trace").length);
        }
    }

    @Nested
    @DisplayName("#addQueryParams")
    class AddQueryParams {

        @Test
        @DisplayName("the URI is untouched when there are no query params")
        void noQueryParamsKeepsUri() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder().uri(URI_HTTP).build();
            EntityEnclosingRequest apacheRequest = enclosing(request);
            HttpClientUtils.addQueryParams(request, apacheRequest);
            assertSame(URI_HTTP, apacheRequest.getURI());
        }

        @Test
        @DisplayName("an empty query param map keeps the URI")
        void emptyQueryParamsKeepsUri() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .queryParams(Map.of())
                    .build();
            EntityEnclosingRequest apacheRequest = enclosing(request);
            HttpClientUtils.addQueryParams(request, apacheRequest);
            assertEquals(URI_HTTP, apacheRequest.getURI());
        }

        @Test
        @DisplayName("query params are appended to a URI that has no query")
        void appendsQuery() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .queryParam("page", "2")
                    .build();
            EntityEnclosingRequest apacheRequest = enclosing(request);
            HttpClientUtils.addQueryParams(request, apacheRequest);
            assertEquals("http://localhost:8080/api/users?page=2", apacheRequest.getURI().toString());
        }

        @Test
        @DisplayName("query params are merged into an existing query")
        void mergesIntoExistingQuery() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI.create("http://localhost:8080/search?q=adeptj"))
                    .method(HttpMethod.GET)
                    .queryParam("page", "1")
                    .build();
            NonEntityEnclosingRequest apacheRequest =
                    new NonEntityEnclosingRequest(request.getURI(), HttpMethod.GET);
            HttpClientUtils.addQueryParams(request, apacheRequest);
            String uri = apacheRequest.getURI().toString();
            assertTrue(uri.startsWith("http://localhost:8080/search?"), uri);
            assertTrue(uri.contains("q=adeptj"), uri);
            assertTrue(uri.contains("page=1"), uri);
        }

        @Test
        @DisplayName("values are percent encoded and a space becomes a plus")
        void encodesValues() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .queryParams(orderedMap("q", "a b&c", "empty", ""))
                    .build();
            EntityEnclosingRequest apacheRequest = enclosing(request);
            HttpClientUtils.addQueryParams(request, apacheRequest);
            assertEquals("q=a+b%26c&empty=", apacheRequest.getURI().getRawQuery());
        }

        @Test
        @DisplayName("calling it twice appends the params a second time")
        void callingTwiceDuplicatesParams() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .queryParam("a", "1")
                    .build();
            EntityEnclosingRequest apacheRequest = enclosing(request);
            HttpClientUtils.addQueryParams(request, apacheRequest);
            HttpClientUtils.addQueryParams(request, apacheRequest);
            assertEquals("a=1", apacheRequest.getURI().getRawQuery(),
                    "params are always taken from the ClientRequest URI, never from the built request");
        }

        @Test
        @DisplayName("a URI that cannot be rebuilt is wrapped in a RestClientException")
        void uriSyntaxFailureIsWrapped() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .queryParam("a", "1")
                    .build();
            EntityEnclosingRequest apacheRequest = enclosing(request);
            URISyntaxException cause = new URISyntaxException("http://broken", "probe failure");
            try (MockedConstruction<URIBuilder> builders = mockConstruction(URIBuilder.class,
                    (mock, context) -> {
                        doReturn(mock).when(mock).addParameters(anyList());
                        when(mock.build()).thenThrow(cause);
                    })) {
                RestClientException thrown = assertThrows(RestClientException.class,
                        () -> HttpClientUtils.addQueryParams(request, apacheRequest));
                assertSame(cause, thrown.getCause());
                assertEquals(1, builders.constructed().size());
            }
        }

        @Test
        @DisplayName("the URI builder is handed the request URI untouched")
        void uriBuilderReceivesTheRequestUri() {
            ClientRequest<String, String> request = ClientRequest.<String, String>builder()
                    .uri(URI_HTTP)
                    .queryParam("a", "1")
                    .build();
            EntityEnclosingRequest apacheRequest = enclosing(request);
            AtomicReference<URI> given = new AtomicReference<>();
            try (MockedConstruction<URIBuilder> ignored = mockConstruction(URIBuilder.class,
                    (mock, context) -> {
                        given.set((URI) context.arguments().get(0));
                        doReturn(mock).when(mock).addParameters(anyList());
                    })) {
                assertDoesNotThrow(() -> HttpClientUtils.addQueryParams(request, apacheRequest));
                assertSame(URI_HTTP, given.get());
            }
        }
    }
}
