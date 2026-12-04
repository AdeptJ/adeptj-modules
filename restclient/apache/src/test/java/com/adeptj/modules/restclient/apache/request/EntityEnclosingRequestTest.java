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
import org.apache.http.HttpEntityEnclosingRequest;
import org.apache.http.client.methods.HttpEntityEnclosingRequestBase;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.net.URI;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link EntityEnclosingRequest}.
 */
@DisplayName("EntityEnclosingRequest")
class EntityEnclosingRequestTest {

    private static final URI URI_HTTP = URI.create("http://localhost:8080/api/users");

    @Nested
    @DisplayName("#EntityEnclosingRequest(URI, HttpMethod)")
    class Construction {

        @ParameterizedTest(name = "{0} -> ''{1}''")
        @CsvSource(delimiter = '|', textBlock = """
                'POST'    | 'POST'
                'PUT'     | 'PUT'
                'PATCH'   | 'PATCH'
                'DELETE'  | 'DELETE'
                'GET'     | 'GET'
                'HEAD'    | 'HEAD'
                'OPTIONS' | 'OPTIONS'
                """)
        @DisplayName("the method name is taken from the HttpMethod, any constant is accepted")
        void methodComesFromTheEnum(HttpMethod method, String expected) {
            assertEquals(expected, new EntityEnclosingRequest(URI_HTTP, method).getMethod());
        }

        @Test
        @DisplayName("the URI is set through the super class")
        void uriIsSet() {
            assertEquals(URI_HTTP, new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST).getURI());
        }

        @Test
        @DisplayName("a null URI is accepted and stays null")
        void nullUriIsAccepted() {
            assertNull(new EntityEnclosingRequest(null, HttpMethod.POST).getURI());
        }

        @Test
        @DisplayName("a null HttpMethod fails while the request is built")
        void nullMethod() {
            assertThrows(NullPointerException.class, () -> new EntityEnclosingRequest(URI_HTTP, null));
        }

        @Test
        @DisplayName("it is an entity enclosing Apache request")
        void apacheTypes() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST);
            assertInstanceOf(HttpEntityEnclosingRequestBase.class, request);
            assertInstanceOf(HttpEntityEnclosingRequest.class, request);
            assertInstanceOf(HttpUriRequest.class, request);
        }

        @Test
        @DisplayName("it starts out with no headers and no entity")
        void startsEmpty() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST);
            assertEquals(0, request.getAllHeaders().length);
            assertNull(request.getEntity());
        }
    }

    @Nested
    @DisplayName("#getMethod")
    class GetMethod {

        @Test
        @DisplayName("the method survives any later change of the URI")
        void survivesUriChange() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.PUT);
            request.setURI(URI.create("http://localhost:8080/api/users/1"));
            assertEquals("PUT", request.getMethod());
        }

        @Test
        @DisplayName("the request line reports the same method and the ASCII form of the URI")
        void requestLineAgrees() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.PATCH);
            assertEquals("PATCH", request.getRequestLine().getMethod());
            assertEquals(URI_HTTP.toASCIIString(), request.getRequestLine().getUri());
        }

        @Test
        @DisplayName("without a URI the request line falls back to a bare slash")
        void requestLineWithoutUri() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(null, HttpMethod.POST);
            assertEquals("/", request.getRequestLine().getUri());
        }

        @Test
        @DisplayName("a custom URI scheme is kept as it was given")
        void unusualUriIsKept() {
            URI uri = URI.create("https://user:pass@localhost:8443/a/b?x=1#frag");
            assertEquals(uri, new EntityEnclosingRequest(uri, HttpMethod.POST).getURI());
        }
    }

    @Nested
    @DisplayName("#setEntity / #getEntity")
    class Entity {

        @Test
        @DisplayName("the entity set is the entity returned")
        void roundTrips() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST);
            StringEntity entity = new StringEntity("{}", StandardCharsets.UTF_8);
            request.setEntity(entity);
            assertSame(entity, request.getEntity());
        }

        @Test
        @DisplayName("the entity content type is not touched by the request itself")
        void contentTypeCarriesTheCharset() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST);
            request.setEntity(new StringEntity("[]", ContentType.APPLICATION_JSON));
            assertEquals("application/json; charset=UTF-8", request.getEntity().getContentType().getValue());
            assertEquals(0, request.getAllHeaders().length);
        }

        @Test
        @DisplayName("the entity can be replaced and cleared")
        void replaceable() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST);
            request.setEntity(new StringEntity("a", StandardCharsets.UTF_8));
            StringEntity second = new StringEntity("bb", StandardCharsets.UTF_8);
            request.setEntity(second);
            assertSame(second, request.getEntity());
            assertEquals(2, request.getEntity().getContentLength());
            request.setEntity(null);
            assertNull(request.getEntity());
        }

        @Test
        @DisplayName("a String body entity is repeatable, so it can be read more than once")
        void stringEntityIsRepeatable() throws Exception {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST);
            request.setEntity(new StringEntity("readable", StandardCharsets.UTF_8));
            assertTrue(request.getEntity().isRepeatable());
            assertEquals("readable", new String(request.getEntity().getContent().readAllBytes(),
                    StandardCharsets.UTF_8));
            assertEquals("readable", new String(request.getEntity().getContent().readAllBytes(),
                    StandardCharsets.UTF_8));
        }

        @Test
        @DisplayName("expectContinue is false unless an Expect header is set")
        void expectContinueIsFalseByDefault() {
            assertFalse(new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST).expectContinue());
        }
    }

    @Nested
    @DisplayName("#abort")
    class Abort {

        @Test
        @DisplayName("aborting without an execution marks the request aborted")
        void marksAborted() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST);
            assertFalse(request.isAborted());
            request.abort();
            assertTrue(request.isAborted());
        }

        @Test
        @DisplayName("SUSPECTED BUG: aborting is advisory only, the request can still be rewritten")
        void abortDoesNotFreezeTheRequest() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST);
            request.abort();
            assertDoesNotThrow(() -> request.setURI(URI.create("http://localhost:8080/elsewhere")));
            assertDoesNotThrow(() -> request.setEntity(new StringEntity("x", StandardCharsets.UTF_8)));
            assertEquals("http://localhost:8080/elsewhere", request.getURI().toString());
        }

        @Test
        @DisplayName("aborting twice is harmless")
        void abortIsIdempotent() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.POST);
            request.abort();
            assertDoesNotThrow(request::abort);
        }

        @Test
        @DisplayName("aborting does not change the method")
        void abortKeepsTheMethod() {
            EntityEnclosingRequest request = new EntityEnclosingRequest(URI_HTTP, HttpMethod.DELETE);
            request.abort();
            assertEquals("DELETE", request.getMethod());
        }
    }
}
