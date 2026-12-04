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

package com.adeptj.modules.jaxrs.core.jwt.filter;

import com.adeptj.modules.jaxrs.api.JaxRSProvider;
import com.adeptj.modules.jaxrs.core.MockJaxRsRuntime;
import com.adeptj.modules.jaxrs.core.jwt.JwtCookieService;
import com.adeptj.modules.jaxrs.core.jwt.JwtSecurityContext;
import com.adeptj.modules.security.jwt.JwtClaims;
import com.adeptj.modules.security.jwt.JwtService;
import jakarta.annotation.Priority;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Cookie;
import jakarta.ws.rs.core.SecurityContext;
import jakarta.ws.rs.ext.Provider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.HashMap;
import java.util.Map;

import static jakarta.ws.rs.core.HttpHeaders.AUTHORIZATION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link JwtFilter}.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("JwtFilter")
class JwtFilterTest {

    private static final String COOKIE_NAME = "ADEPTJ-JWT";

    @Mock
    private JwtCookieService jwtCookieService;

    @Mock
    private JwtService jwtService;

    @Mock
    private ContainerRequestContext requestContext;

    @Mock
    private SecurityContext securityContext;

    private JwtFilter filter;

    @BeforeEach
    void setUp() {
        MockJaxRsRuntime.install();
        filter = new JwtFilter(jwtCookieService);
    }

    @AfterEach
    void tearDown() {
        MockJaxRsRuntime.uninstall();
    }

    @Nested
    @DisplayName("#filter(ContainerRequestContext)")
    class Filtering {

        @Test
        @DisplayName("does absolutely nothing while no JwtService is bound")
        void noJwtServiceIsANoOp() {
            filter.filter(requestContext);

            verifyNoInteractions(requestContext, jwtCookieService);
        }

        @Test
        @DisplayName("with no Jwt at all the SecurityContext is left untouched")
        void noJwtLeavesSecurityContextAlone() {
            filter.bindJwtService(jwtService);
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn(null);

            filter.filter(requestContext);

            verify(requestContext, never()).setSecurityContext(any());
            verify(requestContext, never()).getSecurityContext();
            verifyNoInteractions(jwtService);
        }

        @Test
        @DisplayName("cookie mode never looks at the Authorization header when the cookie is present")
        void cookieWinsOverHeader() {
            givenCookieModeWith(COOKIE_NAME, "cookie-jwt");
            filter.bindJwtService(jwtService);
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(jwtService.verifyJwt("cookie-jwt")).thenReturn(claims("alice"));

            filter.filter(requestContext);

            verify(jwtService).verifyJwt("cookie-jwt");
            verify(requestContext, never()).getHeaderString(anyString());
        }

        @ParameterizedTest(name = "cookie value [{0}] is trimmed to [{1}]")
        @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
                "jwt|jwt",
                "'  jwt  '|jwt",
                "'a.b.c'|a.b.c"
        })
        @DisplayName("the cookie value is trimmed before verification")
        void cookieValueIsTrimmed(String rawValue, String expectedJwt) {
            givenCookieModeWith(COOKIE_NAME, rawValue);
            filter.bindJwtService(jwtService);
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(jwtService.verifyJwt(expectedJwt)).thenReturn(claims("alice"));

            filter.filter(requestContext);

            verify(jwtService).verifyJwt(expectedJwt);
        }

        @Test
        @DisplayName("falls back to the Authorization header when the configured cookie is absent")
        void fallsBackToHeaderWhenCookieMissing() {
            givenCookieModeWith("some-other-cookie", "irrelevant");
            filter.bindJwtService(jwtService);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn("Bearer header-jwt");
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(jwtService.verifyJwt("header-jwt")).thenReturn(claims("alice"));

            filter.filter(requestContext);

            verify(jwtService).verifyJwt("header-jwt");
        }

        @ParameterizedTest(name = "cookie value [{0}] is treated as absent")
        @ValueSource(strings = {"", "   ", "\t"})
        @DisplayName("a blank cookie value falls through to the Authorization header")
        void blankCookieFallsBackToHeader(String cookieValue) {
            givenCookieModeWith(COOKIE_NAME, cookieValue);
            filter.bindJwtService(jwtService);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn("Bearer header-jwt");
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(jwtService.verifyJwt("header-jwt")).thenReturn(claims("alice"));

            filter.filter(requestContext);

            verify(jwtService).verifyJwt("header-jwt");
        }

        @ParameterizedTest(name = "Authorization [{0}] -> jwt [{1}]")
        @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
                "Bearer abc|abc",
                "'Bearer   abc   '|abc",
                "Bearer a.b.c|a.b.c"
        })
        @DisplayName("the Bearer prefix is stripped and the token trimmed")
        void bearerTokenIsExtracted(String header, String expectedJwt) {
            filter.bindJwtService(jwtService);
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn(header);
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(jwtService.verifyJwt(expectedJwt)).thenReturn(claims("alice"));

            filter.filter(requestContext);

            verify(jwtService).verifyJwt(expectedJwt);
        }

        @ParameterizedTest(name = "Authorization [{0}] is not a bearer token")
        @ValueSource(strings = {"bearer abc", "Basic dXNlcjpwdzM=", "Bearer", "BearerToken abc", "abc", " "})
        @DisplayName("anything not starting with the exact 'Bearer ' prefix is ignored")
        void nonBearerHeadersAreIgnored(String header) {
            filter.bindJwtService(jwtService);
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn(header);

            filter.filter(requestContext);

            verifyNoInteractions(jwtService);
            verify(requestContext, never()).setSecurityContext(any());
        }

        @Test
        @DisplayName("'Bearer ' with an empty token yields no Jwt")
        void emptyBearerTokenIsIgnored() {
            filter.bindJwtService(jwtService);
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn("Bearer ");

            filter.filter(requestContext);

            verifyNoInteractions(jwtService);
        }

        @Test
        @DisplayName("cookie mode with an empty cookie map still tries the header")
        void emptyCookieMapFallsBackToHeader() {
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(true);
            when(jwtCookieService.getJwtCookieName()).thenReturn(COOKIE_NAME);
            when(requestContext.getCookies()).thenReturn(Map.of());
            filter.bindJwtService(jwtService);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn("Bearer header-jwt");
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(jwtService.verifyJwt("header-jwt")).thenReturn(claims("alice"));

            filter.filter(requestContext);

            verify(jwtService).verifyJwt("header-jwt");
        }

        @Test
        @DisplayName("a null JwtClaims from the JwtService leaves the SecurityContext untouched")
        void unverifiableJwtIsIgnored() {
            filter.bindJwtService(jwtService);
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn("Bearer bad-jwt");
            when(jwtService.verifyJwt("bad-jwt")).thenReturn(null);

            filter.filter(requestContext);

            verify(requestContext, never()).setSecurityContext(any());
            verify(requestContext, never()).getSecurityContext();
        }

        @Test
        @DisplayName("a verified Jwt replaces the SecurityContext with a JwtSecurityContext")
        void installsJwtSecurityContext() {
            filter.bindJwtService(jwtService);
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn("Bearer good-jwt");
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(securityContext.isSecure()).thenReturn(false);
            when(jwtService.verifyJwt("good-jwt")).thenReturn(claims("alice"));

            filter.filter(requestContext);

            ArgumentCaptor<SecurityContext> captor = ArgumentCaptor.forClass(SecurityContext.class);
            verify(requestContext).setSecurityContext(captor.capture());
            SecurityContext installed = captor.getValue();
            assertInstanceOf(JwtSecurityContext.class, installed);
            assertEquals("alice", installed.getUserPrincipal().getName());
            assertFalse(installed.isSecure());
            assertEquals("TOKEN", installed.getAuthenticationScheme());
        }

        @ParameterizedTest(name = "previous context isSecure={0}")
        @CsvSource({"true, true", "false, false"})
        @DisplayName("the https flag of the previous SecurityContext is carried over")
        void httpsFlagIsCarriedOver(boolean previousSecure, boolean expected) {
            filter.bindJwtService(jwtService);
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn("Bearer jwt");
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(securityContext.isSecure()).thenReturn(previousSecure);
            when(jwtService.verifyJwt("jwt")).thenReturn(claims("alice"));

            filter.filter(requestContext);

            ArgumentCaptor<SecurityContext> captor = ArgumentCaptor.forClass(SecurityContext.class);
            verify(requestContext).setSecurityContext(captor.capture());
            assertEquals(expected, captor.getValue().isSecure());
        }

        @Test
        @DisplayName("an already installed JwtSecurityContext is replaced, its principal is not kept")
        void replacesAnExistingJwtSecurityContext() {
            JwtSecurityContext previous = new JwtSecurityContext(claims("charlie"), true);
            filter.bindJwtService(jwtService);
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn("Bearer jwt");
            when(requestContext.getSecurityContext()).thenReturn(previous);
            when(jwtService.verifyJwt("jwt")).thenReturn(claims("alice"));

            filter.filter(requestContext);

            ArgumentCaptor<SecurityContext> captor = ArgumentCaptor.forClass(SecurityContext.class);
            verify(requestContext).setSecurityContext(captor.capture());
            SecurityContext installed = captor.getValue();
            assertInstanceOf(JwtSecurityContext.class, installed);
            assertNotSame(previous, installed);
            assertEquals("alice", installed.getUserPrincipal().getName());
            assertTrue(installed.isSecure(), "taken from the previous https request");
        }

        @Test
        @DisplayName("every request re-reads the bound JwtService reference")
        void readsTheBoundJwtServiceEveryCall() {
            filter.bindJwtService(jwtService);
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn("Bearer jwt");
            when(requestContext.getSecurityContext()).thenReturn(securityContext);
            when(jwtService.verifyJwt("jwt")).thenReturn(claims("alice"));

            filter.filter(requestContext);
            filter.filter(requestContext);

            verify(jwtService, times(2)).verifyJwt("jwt");
        }
    }

    @Nested
    @DisplayName("#bindJwtService / #unbindJwtService")
    class ReferenceBinding {

        @Test
        @DisplayName("unbind of the bound service turns the filter into a no-op again")
        void unbindTurnsFilterOff() {
            filter.bindJwtService(jwtService);
            filter.unbindJwtService(jwtService);

            filter.filter(requestContext);

            verifyNoInteractions(requestContext, jwtCookieService);
        }

        @Test
        @DisplayName("unbind of a stale service reference keeps the current one")
        void unbindOfStaleServiceIsIgnored() {
            JwtService stale = mock(JwtService.class);
            filter.bindJwtService(jwtService);

            filter.unbindJwtService(stale);

            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn("Bearer jwt");
            filter.filter(requestContext);

            verify(jwtService).verifyJwt("jwt");
            verifyNoInteractions(stale);
        }

        @Test
        @DisplayName("unbinding with null does not clear the bound service")
        void unbindWithNullIsIgnored() {
            filter.bindJwtService(jwtService);

            filter.unbindJwtService(null);

            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn("Bearer jwt");
            filter.filter(requestContext);

            verify(jwtService).verifyJwt("jwt");
        }

        @Test
        @DisplayName("rebinding after unbind switches to the new JwtService")
        void rebindSwapsTheService() {
            JwtService replacement = mock(JwtService.class);
            filter.bindJwtService(jwtService);
            filter.unbindJwtService(jwtService);
            filter.bindJwtService(replacement);
            when(jwtCookieService.isJwtCookieEnabled()).thenReturn(false);
            when(requestContext.getHeaderString(AUTHORIZATION)).thenReturn("Bearer jwt");

            filter.filter(requestContext);

            verify(replacement).verifyJwt("jwt");
            verify(jwtService, never()).verifyJwt(anyString());
        }
    }

    @Nested
    @DisplayName("provider metadata")
    class ProviderMetadata {

        @Test
        @DisplayName("is a global @Provider running at the AUTHENTICATION priority")
        void isAnAuthenticationPriorityProvider() {
            assertNotNull(JwtFilter.class.getAnnotation(Provider.class));
            assertEquals(Priorities.AUTHENTICATION, JwtFilter.class.getAnnotation(Priority.class).value());
        }

        @Test
        @DisplayName("the JaxRS provider name is JaxRS.Security.JwtFilter")
        void filterName() {
            assertEquals("JaxRS.Security.JwtFilter", JwtFilter.FILTER_NAME);
        }

        @Test
        @DisplayName("@JaxRSProvider is CLASS retained, so the whiteboard name is not readable at runtime")
        void jaxRsProviderAnnotationIsNotRuntimeVisible() {
            assertEquals(RetentionPolicy.CLASS, JaxRSProvider.class.getAnnotation(Retention.class).value());
            assertNull(JwtFilter.class.getAnnotation(JaxRSProvider.class));
        }
    }

    @Nested
    @DisplayName("constructor contract")
    class Construction {

        @Test
        @DisplayName("a null JwtCookieService is accepted at activation but breaks filtering at runtime")
        void nullCookieServiceIsNotChecked() {
            JwtFilter own = new JwtFilter(null);
            own.bindJwtService(jwtService);

            assertThrows(NullPointerException.class, () -> own.filter(requestContext));
            verify(requestContext, never()).setSecurityContext(any());
        }

        @Test
        @DisplayName("the filter is a JAX-RS ContainerRequestFilter")
        void implementsContainerRequestFilter() {
            assertInstanceOf(ContainerRequestFilter.class, filter);
        }
    }

    private void givenCookieModeWith(String cookieNameInRequest, String cookieValue) {
        when(jwtCookieService.isJwtCookieEnabled()).thenReturn(true);
        when(jwtCookieService.getJwtCookieName()).thenReturn(COOKIE_NAME);
        when(requestContext.getCookies()).thenReturn(Map.of(cookieNameInRequest, new Cookie(cookieNameInRequest,
                cookieValue)));
    }

    private static JwtClaims claims(String subject) {
        Map<String, Object> raw = new HashMap<>();
        raw.put("sub", subject);
        return new JwtClaims(raw);
    }
}
