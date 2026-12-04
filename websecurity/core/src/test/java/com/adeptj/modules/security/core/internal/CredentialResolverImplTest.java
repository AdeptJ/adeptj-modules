/*
###############################################################################
#                                                                             #
#    Copyright 2016, AdeptJ (http://www.adeptj.com)                           #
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

package com.adeptj.modules.security.core.internal;

import com.adeptj.modules.security.core.credential.BearerTokenCredential;
import com.adeptj.modules.security.core.credential.Credential;
import com.adeptj.modules.security.core.credential.UsernamePasswordCredential;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static com.adeptj.modules.security.core.SecurityConstants.HEADER_AUTHORIZATION;
import static com.adeptj.modules.security.core.SecurityConstants.PARAM_J_PASSWORD;
import static com.adeptj.modules.security.core.SecurityConstants.PARAM_J_USERNAME;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link CredentialResolverImpl}.
 *
 * <p>The resolver is a two step lookup: try the form login credential first, fall back to the bearer
 * token. The precedence between the two is the interesting part, a request that carries both must
 * not silently pick the wrong one.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CredentialResolverImpl")
class CredentialResolverImplTest {

    private static final String LOGIN_URI = "/admin/osgi_j_security_check";

    private final CredentialResolverImpl resolver = new CredentialResolverImpl();

    @Mock
    private HttpServletRequest request;

    private void request(String method, String uri, String username, String password, String authorization) {
        lenient().when(request.getParameter(PARAM_J_USERNAME)).thenReturn(username);
        lenient().when(request.getParameter(PARAM_J_PASSWORD)).thenReturn(password);
        lenient().when(request.getMethod()).thenReturn(method);
        lenient().when(request.getRequestURI()).thenReturn(uri);
        lenient().when(request.getHeader(HEADER_AUTHORIZATION)).thenReturn(authorization);
    }

    @Nested
    @DisplayName("#resolve(HttpServletRequest)")
    class Resolve {

        @ParameterizedTest(name = "{0} {1} user=\"{2}\" pass=\"{3}\" Authorization=\"{4}\" -> {5}")
        @CsvSource(delimiter = '|', value = {
                // method | uri | j_username | j_password | Authorization | expected
                "POST|/admin/osgi_j_security_check|admin|Adm1n!|none|USERNAME_PASSWORD",
                "POST|/admin/osgi_j_security_check|admin|Adm1n!|Bearer eyJ.abc.sig|USERNAME_PASSWORD",
                "GET|/api/data|||Bearer eyJ.abc.sig|BEARER",
                "POST|/admin/osgi_j_security_check|admin||Bearer eyJ.abc.sig|BEARER",
                "POST|/admin/osgi_j_security_check||Adm1n!|Bearer eyJ.abc.sig|BEARER",
                "POST|/admin/login|admin|Adm1n!|Bearer eyJ.abc.sig|BEARER",
                "GET|/api/data|||Basic dXNlcjpwYXNz|NONE",
                "GET|/api/data||||NONE",
                "POST|/admin/osgi_j_security_check||||NONE",
                "POST|/admin/osgi_j_security_check|admin|Adm1n!||USERNAME_PASSWORD",
                "PUT|/api/data|||Bearer eyJ.abc.sig|BEARER"
        })
        void resolvesOneCredentialPerRequest(String method, String uri, String username, String password,
                                             String authorization, String expected) {
            request(method, uri, username, password, authorization);
            Credential credential = resolver.resolve(request);
            switch (expected) {
                case "USERNAME_PASSWORD":
                    assertInstanceOf(UsernamePasswordCredential.class, credential);
                    assertEquals(username, ((UsernamePasswordCredential) credential).getUsername());
                    assertArrayEquals(password.toCharArray(),
                            ((UsernamePasswordCredential) credential).getPassword());
                    break;
                case "BEARER":
                    assertInstanceOf(BearerTokenCredential.class, credential);
                    assertEquals("eyJ.abc.sig", ((BearerTokenCredential) credential).getToken());
                    break;
                default:
                    assertNull(credential, method + " " + uri + " Authorization=" + authorization);
            }
        }

        @Test
        @DisplayName("the form credential wins even when a perfectly good bearer token is present")
        void formCredentialHasPrecedenceOverBearerToken() {
            request("POST", LOGIN_URI, "admin", "secret", "Bearer eyJ.abc.sig");
            Credential credential = resolver.resolve(request);
            assertInstanceOf(UsernamePasswordCredential.class, credential);
            // the Authorization header is never even read in that case
            verify(request).getParameter(PARAM_J_USERNAME);
            verify(request).getParameter(PARAM_J_PASSWORD);
        }

        @Test
        @DisplayName("a bearer token is still honoured on the login POST when the form is incomplete")
        void bearerIsTheFallback() {
            request("POST", LOGIN_URI, "admin", null, "Bearer fallback-token");
            Credential credential = resolver.resolve(request);
            assertInstanceOf(BearerTokenCredential.class, credential);
            assertEquals("fallback-token", ((BearerTokenCredential) credential).getToken());
        }

        @Test
        @DisplayName("nothing at all resolves to null rather than an empty credential")
        void nothingResolvesToNull() {
            request("GET", "/index.html", null, null, null);
            assertNull(resolver.resolve(request));
        }

        @Test
        @DisplayName("an empty Authorization header is not a bearer credential")
        void emptyHeaderIsNotBearer() {
            request("GET", "/index.html", null, null, "");
            assertNull(resolver.resolve(request));
        }

        @Test
        @DisplayName("the same request instance is handed to both credential factories")
        void passesTheRequestThroughUnchanged() {
            request("GET", "/api/data", null, null, "Bearer xyz");
            assertInstanceOf(BearerTokenCredential.class, resolver.resolve(request));
            verify(request).getHeader(HEADER_AUTHORIZATION);
        }

        @Test
        @DisplayName("a request whose parameters cannot be read (null everything) is not fatal")
        void unreadableRequestIsNotFatal() {
            when(request.getMethod()).thenReturn(null);
            assertNull(resolver.resolve(request));
        }
    }

    @Nested
    @DisplayName("component shape")
    class ComponentShape {

        @Test
        @DisplayName("is a stateless no-arg component")
        void stateless() {
            assertEquals(1, CredentialResolverImpl.class.getDeclaredConstructors().length);
            assertEquals(0, CredentialResolverImpl.class.getDeclaredFields().length);
            assertEquals(1, CredentialResolverImpl.class.getDeclaredMethods().length);
        }

        @Test
        @DisplayName("resolving twice for the same request yields equivalent, independent credentials")
        void repeatedResolutionIsIndependent() {
            request("GET", "/api/data", null, null, "Bearer abc.def");
            Credential first = resolver.resolve(request);
            Credential second = resolver.resolve(request);
            assertEquals(((BearerTokenCredential) first).getToken(), ((BearerTokenCredential) second).getToken());
            assertNotSame(first, second);
        }
    }
}
