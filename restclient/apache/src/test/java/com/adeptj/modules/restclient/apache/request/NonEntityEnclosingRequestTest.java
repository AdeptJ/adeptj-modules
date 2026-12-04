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

package com.adeptj.modules.restclient.apache.request;

import com.adeptj.modules.restclient.core.HttpMethod;
import org.apache.http.Header;
import org.apache.http.HttpEntity;
import org.apache.http.HttpEntityEnclosingRequest;
import org.apache.http.client.methods.HttpRequestBase;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.net.URI;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link NonEntityEnclosingRequest}.
 */
@DisplayName("NonEntityEnclosingRequest")
class NonEntityEnclosingRequestTest {

    private static final URI URI_HTTP = URI.create("http://localhost:8080/api/users");

    @Nested
    @DisplayName("#NonEntityEnclosingRequest(URI, HttpMethod)")
    class Construction {

        @ParameterizedTest
        @EnumSource(HttpMethod.class)
        @DisplayName("every HttpMethod constant is rendered with its own name")
        void methodComesFromTheEnum(HttpMethod method) {
            assertEquals(method.name(), new NonEntityEnclosingRequest(URI_HTTP, method).getMethod());
        }

        @ParameterizedTest(name = "{0} -> ''{1}''")
        @CsvSource(delimiter = '|', textBlock = """
                'GET'     | 'GET'
                'HEAD'    | 'HEAD'
                'OPTIONS' | 'OPTIONS'
                """)
        @DisplayName("the three methods the factory routes here keep their name")
        void routedMethods(HttpMethod method, String expected) {
            assertEquals(expected, new NonEntityEnclosingRequest(URI_HTTP, method).getMethod());
        }

        @Test
        @DisplayName("the URI is set through the super class")
        void uriIsSet() {
            assertEquals(URI_HTTP, new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.GET).getURI());
        }

        @Test
        @DisplayName("a null URI is accepted and stays null")
        void nullUriIsAccepted() {
            assertNull(new NonEntityEnclosingRequest(null, HttpMethod.GET).getURI());
        }

        @Test
        @DisplayName("a null HttpMethod fails while the request is built")
        void nullMethod() {
            assertThrows(NullPointerException.class, () -> new NonEntityEnclosingRequest(URI_HTTP, null));
        }

        @Test
        @DisplayName("it is a plain Apache request, never an entity enclosing one")
        void apacheTypes() {
            NonEntityEnclosingRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.GET);
            assertInstanceOf(HttpRequestBase.class, request);
            assertInstanceOf(HttpUriRequest.class, request);
            assertFalse(request instanceof HttpEntityEnclosingRequest);
        }

        @Test
        @DisplayName("it starts out without headers")
        void startsEmpty() {
            assertArrayEquals(new Header[0], new NonEntityEnclosingRequest(URI_HTTP,
                    HttpMethod.GET).getAllHeaders());
        }
    }

    @Nested
    @DisplayName("#getRequestLine")
    class RequestLine {

        @Test
        @DisplayName("the request line uses the method and the ASCII URI")
        void usesMethodAndUri() {
            NonEntityEnclosingRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.HEAD);
            assertEquals("HEAD", request.getRequestLine().getMethod());
            assertEquals(URI_HTTP.toASCIIString(), request.getRequestLine().getUri());
        }

        @Test
        @DisplayName("the method survives changing the URI")
        void survivesUriChange() {
            NonEntityEnclosingRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.OPTIONS);
            request.setURI(URI.create("http://localhost:8080/api/users/1"));
            assertEquals("OPTIONS", request.getMethod());
            assertEquals("/api/users/1", request.getURI().getPath());
        }
    }

    @Nested
    @DisplayName("#abort")
    class Abort {

        @Test
        @DisplayName("abort flips the flag and is idempotent")
        void abortIsIdempotent() {
            NonEntityEnclosingRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.GET);
            assertFalse(request.isAborted());
            request.abort();
            request.abort();
            assertTrue(request.isAborted());
        }

        @Test
        @DisplayName("a request built without a URI can still be aborted")
        void abortWithoutUri() {
            NonEntityEnclosingRequest request = new NonEntityEnclosingRequest(null, HttpMethod.GET);
            assertDoesNotThrow(request::abort);
            assertTrue(request.isAborted());
        }
    }

    @Nested
    @DisplayName("headers")
    class Headers {

        @Test
        @DisplayName("headers are added, looked up case insensitively and can be reset")
        void addLookupReset() {
            NonEntityEnclosingRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.GET);
            request.addHeader("Accept", "application/json");
            request.addHeader("X-Trace-Id", "abc");
            assertEquals(2, request.getAllHeaders().length);
            assertEquals("abc", request.getFirstHeader("x-trace-id").getValue());
            request.removeHeaders("X-Trace-Id");
            assertEquals(1, request.getAllHeaders().length);
            request.removeHeaders("Accept");
            assertEquals(0, request.getAllHeaders().length);
        }

        @Test
        @DisplayName("a header with no value is legal")
        void emptyValue() {
            NonEntityEnclosingRequest request = new NonEntityEnclosingRequest(URI_HTTP, HttpMethod.GET);
            request.addHeader("X-Empty", "");
            assertEquals("", request.getFirstHeader("X-Empty").getValue());
        }
    }

    @Nested
    @DisplayName("inherited entity support")
    class NoEntity {

        @Test
        @DisplayName("the class itself exposes no entity accessor")
        void exposesNoEntityAccessor() {
            assertThrows(NoSuchMethodException.class,
                    () -> NonEntityEnclosingRequest.class.getMethod("setEntity", HttpEntity.class));
        }

        @Test
        @DisplayName("the entity enclosing sibling does expose one, which is why the factory picks it")
        void siblingHasTheAccessor() throws NoSuchMethodException {
            assertEquals(HttpEntity.class,
                    EntityEnclosingRequest.class.getMethod("getEntity").getReturnType());
        }

        @Test
        @DisplayName("a String entity built for the sibling is still readable as text")
        void stringEntityIsReadable() throws Exception {
            StringEntity entity = new StringEntity("payload", ContentType.TEXT_PLAIN);
            assertEquals("payload", new String(entity.getContent().readAllBytes(), StandardCharsets.UTF_8));
        }
    }
}
