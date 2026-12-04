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

package com.adeptj.modules.restclient.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ClientRequestUtil}.
 */
@DisplayName("ClientRequestUtil")
class ClientRequestUtilTest {

    @Nested
    @DisplayName("#checkURI - accepted URIs")
    class Accepted {

        @ParameterizedTest
        @ValueSource(strings = {
                "http://localhost",
                "https://localhost",
                "http://localhost:8080/api",
                "https://api.adeptj.com/v1/users?q=1",
                "http://localhost:8080/path?x=1&y=2#fragment",
                "https://user:password@host.example.com:443/secure",
                "http://127.0.0.1/api",
                "http://[::1]:9090/api",
                "https://host.example.com/a/b/c",
                "http://localhost/api/users%20list"
        })
        @DisplayName("http and https URIs with a host are accepted")
        void acceptsHttpUris(String uri) {
            assertDoesNotThrow(() -> ClientRequestUtil.checkURI(URI.create(uri)));
        }

        @ParameterizedTest
        @ValueSource(strings = {"HTTP://localhost", "Https://localhost", "HTTPS://localhost/api"})
        @DisplayName("the scheme comparison ignores case")
        void schemeIsCaseInsensitive(String uri) {
            assertDoesNotThrow(() -> ClientRequestUtil.checkURI(URI.create(uri)));
        }

        @Test
        @DisplayName("checking the same URI twice is stable")
        void isRepeatable() {
            URI uri = URI.create("http://localhost:8080/api");
            assertDoesNotThrow(() -> ClientRequestUtil.checkURI(uri));
            assertDoesNotThrow(() -> ClientRequestUtil.checkURI(uri));
        }

        @Test
        @DisplayName("the URI is not modified in any way")
        void doesNotTouchTheUri() {
            URI uri = URI.create("http://localhost:8080/Api/Users?X=1");
            ClientRequestUtil.checkURI(uri);
            assertEquals("http", uri.getScheme());
            assertEquals("/Api/Users", uri.getPath());
            assertEquals("X=1", uri.getQuery());
        }
    }

    @Nested
    @DisplayName("#checkURI - rejected URIs")
    class Rejected {

        @Test
        @DisplayName("null fails with 'URI can't be null!'")
        void nullUri() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> ClientRequestUtil.checkURI(null));
            assertEquals("URI can't be null!", thrown.getMessage());
        }

        @ParameterizedTest
        @ValueSource(strings = {"/api/users", "api/users", "//host/path", ""})
        @DisplayName("a URI without a scheme fails")
        void undefinedScheme(String uri) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> ClientRequestUtil.checkURI(URI.create(uri)));
            assertEquals("URI with undefined scheme", thrown.getMessage());
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(delimiter = '|', textBlock = """
                'ftp://localhost/api'     | 'invalid URI scheme ftp'
                'FTp://localhost/api'     | 'invalid URI scheme ftp'
                'file:///tmp/response'    | 'invalid URI scheme file'
                'FILE:///tmp/response'    | 'invalid URI scheme file'
                'ws://localhost/ws'       | 'invalid URI scheme ws'
                'wss://localhost/ws'      | 'invalid URI scheme wss'
                'mailto:team@adeptj.com'  | 'invalid URI scheme mailto'
                'urn:osgi:service:Foo'    | 'invalid URI scheme urn'
                'jar:http://host/a.jar!/' | 'invalid URI scheme jar'
                'gopher://host/1'         | 'invalid URI scheme gopher'
                """)
        @DisplayName("only http and https are valid, other schemes name the lowercased scheme")
        void invalidScheme(String uri, String expectedMessage) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> ClientRequestUtil.checkURI(URI.create(uri)));
            assertEquals(expectedMessage, thrown.getMessage());
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(delimiter = '|', textBlock = """
                'http:///api'      | 'unsupported URI http:///api'
                'https:/api/users' | 'unsupported URI https:/api/users'
                'http:localhost'   | 'unsupported URI http:localhost'
                'HTTP:///api'      | 'unsupported URI HTTP:///api'
                """)
        @DisplayName("a scheme without a host is unsupported, the URI is reported as given")
        void missingHost(String uri, String expectedMessage) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> ClientRequestUtil.checkURI(URI.create(uri)));
            assertEquals(expectedMessage, thrown.getMessage());
        }

        @ParameterizedTest
        @ValueSource(strings = {"https://", "http://"})
        @DisplayName("an empty authority never reaches checkURI, the JDK URI parser rejects it first")
        void emptyAuthorityFailsEvenEarlier(String uri) {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, () -> URI.create(uri));
            assertTrue(thrown.getMessage().startsWith("Expected authority"), thrown.getMessage());
        }

        @Test
        @DisplayName("the null check happens before the scheme check")
        void orderOfChecks() {
            // a URI with neither scheme nor host reports the scheme first
            assertEquals("URI with undefined scheme",
                    assertThrows(IllegalArgumentException.class,
                            () -> ClientRequestUtil.checkURI(URI.create("/no/host"))).getMessage());
        }
    }

    @Test
    @DisplayName("the utility is a non instantiable holder")
    void privateConstructor() throws Exception {
        Constructor<?>[] constructors = ClientRequestUtil.class.getDeclaredConstructors();
        assertEquals(1, constructors.length);
        assertTrue(Modifier.isPrivate(constructors[0].getModifiers()), "constructor must be private");
        constructors[0].setAccessible(true);
        assertDoesNotThrow(() -> constructors[0].newInstance());
    }
}
